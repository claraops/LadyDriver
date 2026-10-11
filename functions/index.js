// Stripe backend pour Ladydriver.
//
// Deux fonctions :
//  1. createPaymentIntent : cree (ou reutilise) un PaymentIntent Stripe (montant
//     en centimes) et renvoie { clientSecret } a l'application Android.
//  2. stripeWebhook : reçoit l'evenement payment_intent.succeeded et marque le
//     paiement + la course comme reussis dans Firestore.
//
// Configuration requise apres deploiement :
//  - firebase functions:secrets:set STRIPE_SECRET_KEY      (sk_test_...)
//  - firebase functions:secrets:set STRIPE_WEBHOOK_SECRET  (whsec_...)
//  - dans Constants.kt :
//      STRIPE_PUBLISHABLE_KEY = "pk_test_..."
//      STRIPE_BACKEND_URL     = "https://<REGION>-<PROJECT>.cloudfunctions.net/createPaymentIntent"
//  - le webhook doit etre ajoute dans le dashboard Stripe Dev > Webhooks
//    vers https://<REGION>-<PROJECT>.cloudfunctions.net/stripeWebhook,
//    evenement payment_intent.succeeded.
//
// Convention Firestore : un seul document de paiement par course, a la clé
// "payments/{rideId}", ecrit cote client (PaymentActivity) et mis a jour cote
// serveur par le webhook (merge). La course porte "paiementId"/"paiementStatut".

const functions = require("firebase-functions");
const admin = require("firebase-admin");
const Stripe = require("stripe");

admin.initializeApp();
const db = admin.firestore();

// CORS : l'app Android n'en a pas besoin, mais reste confortable pour les
// tests depuis un navigateur.
const applyCors = (res) => {
  res.set("Access-Control-Allow-Origin", "*");
  res.set("Access-Control-Allow-Methods", "POST, OPTIONS");
  res.set("Access-Control-Allow-Headers", "Content-Type, Authorization");
};

const isPreflight = (req, res) => {
  applyCors(res);
  if (req.method === "OPTIONS") {
    res.status(204).end();
    return true;
  }
  return false;
};

const getStripe = () => {
  const secretKey = process.env.STRIPE_SECRET_KEY;
  if (!secretKey) {
    throw new functions.https.HttpsError("failed-precondition", "STRIPE_SECRET_KEY non configure");
  }
  return new Stripe(secretKey);
};

const readBodyObject = (req) => {
  if (req.body && typeof req.body === "object") return req.body;
  if (typeof req.body === "string" && req.body.trim()) {
    try {
      return JSON.parse(req.body);
    } catch (e) {
      return null;
    }
  }
  return {};
};

exports.createPaymentIntent = functions.https.onRequest(async (req, res) => {
  if (isPreflight(req, res)) return;
  if (req.method !== "POST") return res.status(405).json({ error: "POST only" });

  try {
    const stripe = getStripe();
    const body = readBodyObject(req);
    const amount = Number(body.amount);
    const currency = String(body.currency || "eur");
    const rideId = String(body.rideId || "");

    if (!Number.isInteger(amount) || amount <= 0 || amount > 10000000) {
      return res.status(400).json({ error: "montant invalide (1 a 100000 EUR max)" });
    }
    if (!rideId) {
      return res.status(400).json({ error: "rideId manquant" });
    }

    const paymentRef = db.collection("payments").doc(rideId);
    const existing = await paymentRef.get();
    if (existing.exists) {
      const data = existing.data();
      if (data && data.paymentIntentId) {
        const prior = await stripe.paymentIntents.retrieve(data.paymentIntentId);
        if (!["succeeded", "canceled"].includes(prior.status)) {
          // Paiement deja en cours : on renvoie le meme secret plutot que
          // d'en creer un nouveau.
          return res.json({ clientSecret: prior.client_secret });
        }
      }
    }

    const intent = await stripe.paymentIntents.create({
      amount,
      currency,
      automatic_payment_methods: { enabled: true },
      metadata: { rideId },
    });
    await paymentRef.set(
      {
        rideId,
        paymentIntentId: intent.id,
        clientSecret: intent.client_secret,
        statut: intent.status,
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    return res.json({ clientSecret: intent.client_secret });
  } catch (e) {
    functions.logger.error("createPaymentIntent error", e);
    return res.status(500).json({ error: e.message });
  }
});

// Envoi push : chaque doc ajoute dans la collection "notifications" declenche
// l'envoi FCM vers le token du destinataire. Les tokens invalides sont nettoyes.
exports.sendFcmNotification = functions.firestore
  .document("notifications/{notificationId}")
  .onCreate(async (snap, context) => {
    const data = snap.data();
    const token = data.token;
    if (!token) return;

    const message = {
      token,
      data: {
        title: data.title || "LadyDriver",
        body: data.body || "",
        type: data.type || "",
        rideId: data.rideId || "",
      },
    };

    try {
      await admin.messaging().send(message);
    } catch (e) {
      functions.logger.warn("FCM send failed", e.message);
      const userId = data.userId;
      if (userId) {
        await db
          .collection("users")
          .doc(userId)
          .update({ fcmToken: "" })
          .catch(() => {});
      }
    }
  });

// Rappels de courses programmées : toutes les 10 min, on notifie le client
// d'une course "programmee" qui part dans moins d'une heure, une seule fois
// (champ "rappelEnvoye"). Le declencheur FCM envoie ensuite la notification.
exports.scheduledRideReminders = functions.pubsub
  .schedule("every 10 minutes")
  .onRun(async () => {
    const now = Date.now();
    const windowEnd = now + 60 * 60 * 1000;

    const snapshot = await db
      .collection("rides")
      .where("estPlanifiee", "==", true)
      .where("statut", "==", "programmee")
      .get();

    let count = 0;
    for (const doc of snapshot.docs) {
      const ride = doc.data();
      const heureDepart = ride.heureDepart || ride.dateDemande?.toMillis();
      if (!heureDepart || heureDepart <= now || heureDepart > windowEnd) continue;
      if (ride.rappelEnvoye === true) continue;

      const user = await db.collection("users").doc(ride.passagerId).get();
      const userData = user.exists ? user.data() : null;
      if (!userData || !userData.fcmToken || userData.notificationsActivees === false) {
        continue;
      }

      await db.collection("notifications").add({
        token: userData.fcmToken,
        userId: ride.passagerId,
        title: "Rappel de course",
        body: "Votre course programmée part bientôt. Votre chauffeur peut se préparer.",
        type: "ride_scheduled_reminder",
        rideId: doc.id,
        timestamp: admin.firestore.FieldValue.serverTimestamp(),
      });

      await doc.ref.update({ rappelEnvoye: true });
      count += 1;
    }
    functions.logger.info("scheduledRideReminders sent", { count });
  });

exports.stripeWebhook = functions.https.onRequest(async (req, res) => {
  let event;
  try {
    const stripe = getStripe();
    const signature = req.headers["stripe-signature"];
    const endpointSecret = process.env.STRIPE_WEBHOOK_SECRET;
    if (!endpointSecret) {
      throw new Error("STRIPE_WEBHOOK_SECRET non configure");
    }
    event = stripe.webhooks.constructEvent(req.rawBody, signature, endpointSecret);
  } catch (e) {
    functions.logger.error("Webhook signature verification failed", e.message);
    return res.status(400).send(`Webhook Error: ${e.message}`);
  }

  if (event.type === "payment_intent.succeeded") {
    const intent = event.data.object;
    const rideId = intent.metadata && intent.metadata.rideId;
    if (rideId) {
      try {
        await db.collection("rides").doc(rideId).set(
          {
            paiementId: rideId,
            paiementStatut: "reussi",
          },
          { merge: true }
        );
        await db.collection("payments").doc(rideId).set(
          {
            rideId,
            statut: "reussi",
            transactionId: intent.id,
            datePaiement: admin.firestore.FieldValue.serverTimestamp(),
          },
          { merge: true }
        );
      } catch (e) {
        functions.logger.error("stripeWebhook update failed rideId=" + rideId, e.message);
        return res.status(500).json({ received: false, error: e.message });
      }
    }
  }

  return res.json({ received: true });
});