// Backend LadyDriver / SafeRide — paiements Mobile Money.
//
// Principes :
//  - L'application n'ecrit jamais le statut d'un paiement : seul ce backend
//    (Admin SDK) le fait, apres confirmation de l'operateur.
//  - Les montants sont recalcules ici depuis la course, jamais acceptes du client.
//  - Encaissement et reversement sont deux operations separees, tracees dans un
//    grand livre immuable (`ledgerEntries`) avec des cles d'idempotence.
//  - Mode "mock" par defaut : tout le parcours est testable sans contrat
//    Orange / MTN. Passer MOBILE_MONEY_MODE=real pour brancher les vrais appels.
//
// Endpoints HTTPS (region us-central1) :
//   createMobileMoneyPayment, checkPaymentStatus, confirmCashPayment,
//   authorizeRidePayment, captureRidePayment, releaseRidePayment,
//   requestDriverPayout, checkPayoutStatus, orangeWebhook, mtnWebhook.
//
// Parcours digital : le passager AUTHORISE avant la course (statut "autorise",
// aucun debit), la chauffeuse CAPTURE apres avoir termine la course (statut
// "reussi" + ecritures comptables), et une annulation LIBERE l'autorisation
// (statut "libere"). En mode mock, aucun appel operateur reel n'est effectue.

const functions = require("firebase-functions");
const admin = require("firebase-admin");
const crypto = require("crypto");
const nodemailer = require("nodemailer");

const {
  CURRENCY,
  COMMISSION_RATE,
  MIN_PAYOUT_XAF,
  PAYMENT_TTL_MS,
} = require("./mobilemoney/config");
const { getProvider } = require("./mobilemoney");

admin.initializeApp();
const db = admin.firestore();
const FieldValue = admin.firestore.FieldValue;

// ---------------------------------------------------------------------------
// Secrets operateurs
// ---------------------------------------------------------------------------
// En mode "mock" (defaut), aucun secret n'est requis : le deploiement ne doit
// donc pas echouer sur des secrets absents. En mode reel, il faut declarer les
// secrets pour que Firebase les injecte dans process.env a l'execution :
//
//   $env:MOBILE_MONEY_MODE="real"; firebase deploy --only functions
//
// (les secrets doivent avoir ete crees au prealable avec
//  `firebase functions:secrets:set <NOM>`).
const REAL_MODE = String(process.env.MOBILE_MONEY_MODE || "").toLowerCase() === "real";

const OPERATOR_SECRETS = [
  "MOBILE_MONEY_MODE",
  "MOBILE_MONEY_WEBHOOK_SECRET",
  "ORANGE_MONEY_CLIENT_ID",
  "ORANGE_MONEY_CLIENT_SECRET",
  "ORANGE_MONEY_MERCHANT_KEY",
  "ORANGE_MONEY_TOKEN_URL",
  "ORANGE_MONEY_BASE_URL",
  "ORANGE_MONEY_PAYOUT_URL",
  "ORANGE_MONEY_NOTIF_URL",
  "ORANGE_MONEY_RETURN_URL",
  "MTN_BASE_URL",
  "MTN_TARGET_ENVIRONMENT",
  "MTN_COLLECTION_SUBSCRIPTION_KEY",
  "MTN_DISBURSEMENT_SUBSCRIPTION_KEY",
  "MTN_API_USER",
  "MTN_API_KEY",
];

const paymentEndpoint = (handler) =>
  functions.runWith(REAL_MODE ? { secrets: OPERATOR_SECRETS } : {}).https.onRequest(handler);

// ---------------------------------------------------------------------------
// Helpers HTTP
// ---------------------------------------------------------------------------

const applyCors = (res) => {
  res.set("Access-Control-Allow-Origin", "*");
  res.set("Access-Control-Allow-Methods", "POST, OPTIONS");
  res.set("Access-Control-Allow-Headers", "Content-Type, Authorization, X-Webhook-Secret");
};

const isPreflight = (req, res) => {
  applyCors(res);
  if (req.method === "OPTIONS") {
    res.status(204).end();
    return true;
  }
  return false;
};

const readBodyObject = (req) => {
  if (req.body && typeof req.body === "object") return req.body;
  if (typeof req.body === "string" && req.body.trim()) {
    try {
      return JSON.parse(req.body);
    } catch (e) {
      return {};
    }
  }
  return {};
};

async function requireAuth(req) {
  const header = req.headers["authorization"] || "";
  const token = header.startsWith("Bearer ") ? header.slice(7).trim() : "";
  if (!token) {
    const error = new Error("Authentification requise");
    error.status = 401;
    throw error;
  }
  try {
    const decoded = await admin.auth().verifyIdToken(token);
    return decoded.uid;
  } catch (e) {
    const error = new Error("Jeton invalide ou expire");
    error.status = 401;
    throw error;
  }
}

function sendError(res, error) {
  functions.logger.error("mobilemoney error", error);
  return res.status(error.status || 500).json({ error: error.message });
}

function normalizePhone(value) {
  let digits = String(value || "").replace(/\D/g, "");
  if (digits.startsWith("00237")) digits = digits.slice(5);
  if (digits.startsWith("237")) digits = digits.slice(3);
  return digits.length === 9 && digits.startsWith("6") ? digits : "";
}

function mapProviderStatus(raw) {
  switch (String(raw || "").toUpperCase()) {
    case "SUCCESS":
    case "SUCCESSFUL":
    case "COMPLETED":
      return "SUCCESS";
    case "FAILED":
    case "REJECTED":
    case "CANCELLED":
    case "EXPIRED":
    case "TIMEOUT":
      return "FAILED";
    default:
      return "PENDING";
  }
}

async function isAdmin(uid) {
  const snap = await db.collection("users").doc(uid).get();
  return snap.exists && snap.data().role === "admin";
}

// ---------------------------------------------------------------------------
// Grand livre / confirmation (idempotent)
// ---------------------------------------------------------------------------

/**
 * Marque un paiement comme reussi et ecrit les mouvements comptables.
 * Idempotent : un second appel (webhook + polling) ne credite pas deux fois.
 */
async function confirmPayment(paymentId, providerReference) {
  const paymentRef = db.collection("payments").doc(paymentId);

  await db.runTransaction(async (tx) => {
    const paymentSnap = await tx.get(paymentRef);
    if (!paymentSnap.exists) throw new Error("Paiement introuvable");

    const payment = paymentSnap.data();
    if (payment.statut === "reussi") return;

    const rideId = payment.rideId || paymentId;
    const driverId = payment.chauffeuseId || "";
    const amount = Number(payment.montant) || 0;
    const commission = Number(payment.commissionPlateforme) || Math.ceil(amount * COMMISSION_RATE);
    const driverAmount = Number(payment.montantChauffeur) || Math.max(0, amount - commission);

    const balanceRef = driverId ? db.collection("driverBalances").doc(driverId) : null;
    const balanceSnap = balanceRef ? await tx.get(balanceRef) : null;

    const now = FieldValue.serverTimestamp();

    tx.update(paymentRef, {
      statut: "reussi",
      datePaiement: now,
      confirmedAt: now,
      providerReference: providerReference || payment.providerReference || "",
      currency: CURRENCY,
    });

    tx.set(
      db.collection("rides").doc(rideId),
      { paiementId: paymentId, paiementStatut: "reussi", prixFinal: amount },
      { merge: true }
    );

    tx.set(
      db.collection("ledgerEntries").doc(`${paymentId}_sale`),
      {
        paymentId,
        rideId,
        driverId,
        type: "SALE",
        amount,
        currency: CURRENCY,
        createdAt: now,
        idempotencyKey: `${paymentId}_sale`,
      },
      { merge: true }
    );

    tx.set(
      db.collection("ledgerEntries").doc(`${paymentId}_commission`),
      {
        paymentId,
        rideId,
        driverId,
        type: "COMMISSION",
        amount: commission,
        currency: CURRENCY,
        createdAt: now,
        idempotencyKey: `${paymentId}_commission`,
      },
      { merge: true }
    );

    if (driverId) {
      tx.set(
        db.collection("ledgerEntries").doc(`${paymentId}_driver`),
        {
          paymentId,
          rideId,
          driverId,
          type: "DRIVER_EARNING",
          amount: driverAmount,
          currency: CURRENCY,
          createdAt: now,
          idempotencyKey: `${paymentId}_driver`,
        },
        { merge: true }
      );

      const current = balanceSnap && balanceSnap.exists ? balanceSnap.data() : {};
      tx.set(
        balanceRef,
        {
          driverId,
          availableBalance: (Number(current.availableBalance) || 0) + driverAmount,
          totalEarned: (Number(current.totalEarned) || 0) + driverAmount,
          currency: CURRENCY,
          updatedAt: now,
        },
        { merge: true }
      );

      tx.set(
        db.collection("drivers").doc(driverId),
        {
          argentDisponible: FieldValue.increment(driverAmount),
          argentGagne: FieldValue.increment(driverAmount),
        },
        { merge: true }
      );
    }
  });
}

async function failPayment(paymentId, reason) {
  const paymentRef = db.collection("payments").doc(paymentId);
  const snap = await paymentRef.get();
  if (!snap.exists) return;
  const payment = snap.data();
  if (["reussi", "libere"].includes(payment.statut)) return;

  const now = FieldValue.serverTimestamp();
  await paymentRef.set(
    { statut: "echec", messageErreur: reason || "", updatedAt: now },
    { merge: true }
  );
  await db
    .collection("rides")
    .doc(payment.rideId || paymentId)
    .set({ paiementStatut: "echec" }, { merge: true });
}

async function restorePayoutFunds(payoutId) {
  const payoutRef = db.collection("payouts").doc(payoutId);

  await db.runTransaction(async (tx) => {
    const payoutSnap = await tx.get(payoutRef);
    if (!payoutSnap.exists) return;

    const payout = payoutSnap.data();
    if (payout.refunded === true) return;

    const driverId = payout.driverId;
    if (!driverId) return;

    const balanceRef = db.collection("driverBalances").doc(driverId);
    const balanceSnap = await tx.get(balanceRef);
    const current = balanceSnap.exists ? balanceSnap.data() : {};
    const amount = Number(payout.amount) || 0;

    tx.set(
      balanceRef,
      {
        driverId,
        availableBalance: (Number(current.availableBalance) || 0) + amount,
        currency: CURRENCY,
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    tx.set(payoutRef, { refunded: true, status: "echoue" }, { merge: true });
  });
}

// ---------------------------------------------------------------------------
// Creation / verification d'un paiement
// ---------------------------------------------------------------------------

exports.createMobileMoneyPayment = paymentEndpoint(async (req, res) => {
  if (isPreflight(req, res)) return;
  if (req.method !== "POST") return res.status(405).json({ error: "POST only" });

  try {
    const uid = await requireAuth(req);
    const body = readBodyObject(req);
    const rideId = String(body.rideId || "").trim();
    const providerName = String(body.provider || "orange").toLowerCase();
    const phoneNumber = normalizePhone(body.phoneNumber);

    if (!rideId) return res.status(400).json({ error: "rideId manquant" });
    if (!["orange", "mtn", "especes"].includes(providerName)) {
      return res.status(400).json({ error: "moyen de paiement invalide" });
    }
    if (providerName !== "especes" && !phoneNumber) {
      return res.status(400).json({ error: "numero Mobile Money invalide" });
    }

    const rideSnap = await db.collection("rides").doc(rideId).get();
    if (!rideSnap.exists) return res.status(404).json({ error: "course introuvable" });
    const ride = rideSnap.data();

    if (ride.passagerId !== uid && !(await isAdmin(uid))) {
      return res.status(403).json({ error: "non autorise pour cette course" });
    }

    const amount = Math.round(Number(ride.prixFinal) || Number(ride.prixEstime) || 0);
    if (!Number.isFinite(amount) || amount <= 0) {
      return res.status(400).json({ error: "prix de la course indisponible" });
    }

    const paymentRef = db.collection("payments").doc(rideId);
    const existingSnap = await paymentRef.get();
    if (existingSnap.exists) {
      const existing = existingSnap.data();
      if (existing.statut === "reussi") {
        return res.json({ paymentId: rideId, status: "reussi", alreadyPaid: true });
      }
      const createdAt = existing.dateCreation?.toMillis?.() || 0;
      const stillFresh = Date.now() - createdAt < PAYMENT_TTL_MS;
      if (["en_attente", "en_cours"].includes(existing.statut) && stillFresh) {
        if (existing.methode === providerName) {
          return res.json({
            paymentId: rideId,
            status: existing.statut,
            message: "Paiement deja en cours",
          });
        }
        // Ne pas remplacer un paiement en cours par un autre moyen : cela
        // pourrait debiter deux fois le passager.
        return res.status(409).json({
          error:
            "Un paiement est deja en cours avec un autre moyen. " +
            "Attendez son expiration avant de reessayer.",
        });
      }
    }

    const commission = Math.ceil(amount * COMMISSION_RATE);
    const driverAmount = Math.max(0, amount - commission);
    const now = FieldValue.serverTimestamp();

    const basePayment = {
      rideId,
      passagerId: ride.passagerId,
      chauffeuseId: ride.chauffeuseId || "",
      montant: amount,
      montantChauffeur: driverAmount,
      commissionPlateforme: commission,
      methode: providerName,
      provider: providerName,
      phoneNumber: phoneNumber || "",
      currency: CURRENCY,
      statut: providerName === "especes" ? "en_attente" : "en_cours",
      dateCreation: now,
      updatedAt: now,
    };

    if (providerName === "especes") {
      await paymentRef.set(basePayment, { merge: true });
      await db
        .collection("rides")
        .doc(rideId)
        .set(
          { paiementId: rideId, paiementStatut: "en_attente", prixFinal: amount },
          { merge: true }
        );
      return res.json({
        paymentId: rideId,
        status: "en_attente",
        message: "Paiement en especes a regler a la chauffeuse",
      });
    }

    const provider = getProvider(providerName);
    const result = await provider.collectPayment({
      paymentId: rideId,
      amount,
      phoneNumber,
      currency: CURRENCY,
    });

    const providerReference = result.providerReference || "";
    await paymentRef.set(
      {
        ...basePayment,
        providerReference,
        providerSecondaryReference:
          (result.raw && (result.raw.pay_token || result.raw.txnid)) || "",
        idempotencyKey: `${rideId}_${providerName}_${providerReference}`,
        statut: "en_cours",
      },
      { merge: true }
    );
    await db
      .collection("rides")
      .doc(rideId)
      .set({ paiementId: rideId, paiementStatut: "en_cours" }, { merge: true });

    return res.json({
      paymentId: rideId,
      status: "en_cours",
      providerReference,
      message: "Demande envoyee. Validez sur votre telephone.",
    });
  } catch (error) {
    return sendError(res, error);
  }
});

exports.checkPaymentStatus = paymentEndpoint(async (req, res) => {
  if (isPreflight(req, res)) return;
  if (req.method !== "POST") return res.status(405).json({ error: "POST only" });

  try {
    const uid = await requireAuth(req);
    const body = readBodyObject(req);
    const paymentId = String(body.paymentId || "").trim();
    if (!paymentId) return res.status(400).json({ error: "paymentId manquant" });

    const paymentRef = db.collection("payments").doc(paymentId);
    const paymentSnap = await paymentRef.get();
    if (!paymentSnap.exists) return res.status(404).json({ error: "paiement introuvable" });

    const payment = paymentSnap.data();
    const isOwner =
      payment.passagerId === uid ||
      payment.chauffeuseId === uid ||
      (await isAdmin(uid));
    if (!isOwner) return res.status(403).json({ error: "non autorise" });

    if (
      ["reussi", "echec", "autorise", "libere"].includes(payment.statut)
    ) {
      // Une autorisation n'est pas encore un debit : la capture est faite par
      // la chauffeuse apres la course, jamais par ce polling.
      return res.json({ status: payment.statut });
    }
    if (payment.methode === "especes") {
      return res.json({ status: payment.statut });
    }
    if (!payment.providerReference) {
      return res.json({ status: payment.statut || "en_attente" });
    }

    const provider = getProvider(payment.methode || payment.provider);
    const result = await provider.checkPayment(payment.providerReference);
    const status = mapProviderStatus(result.status);

    if (status === "SUCCESS") {
      await confirmPayment(paymentId, payment.providerReference);
      return res.json({ status: "reussi" });
    }
    if (status === "FAILED") {
      await failPayment(paymentId, "Refus ou echec confirme par l'operateur");
      return res.json({ status: "echec" });
    }
    return res.json({ status: "en_cours" });
  } catch (error) {
    return sendError(res, error);
  }
});

/**
 * Confirmation d'un paiement en especes par la chauffeuse elle-meme.
 * Le passager ne peut jamais confirmer un paiement.
 */
exports.confirmCashPayment = paymentEndpoint(async (req, res) => {
  if (isPreflight(req, res)) return;
  if (req.method !== "POST") return res.status(405).json({ error: "POST only" });

  try {
    const uid = await requireAuth(req);
    const body = readBodyObject(req);
    const paymentId = String(body.paymentId || body.rideId || "").trim();
    if (!paymentId) return res.status(400).json({ error: "paymentId manquant" });

    const paymentSnap = await db.collection("payments").doc(paymentId).get();
    if (!paymentSnap.exists) return res.status(404).json({ error: "paiement introuvable" });
    const payment = paymentSnap.data();

    if (payment.methode !== "especes") {
      return res.status(400).json({ error: "ce paiement n'est pas en especes" });
    }
    if (payment.chauffeuseId !== uid && !(await isAdmin(uid))) {
      return res.status(403).json({ error: "seule la chauffeuse peut confirmer" });
    }

    await confirmPayment(paymentId, "cash");
    return res.json({ status: "reussi" });
  } catch (error) {
    return sendError(res, error);
  }
});

// ---------------------------------------------------------------------------
// Pre-autorisation / capture / liberation
// ---------------------------------------------------------------------------
// Le passager choisit le moyen de paiement avant que la chauffeuse accepte.
// Pour le digital, on pose une autorisation (aucun debit, aucun credit chauffeur)
// qui ne sera capturee qu'apres la fin de la course. En mode mock, l'operateur
// n'est pas appele : l'autorisation est immediate et reproductible.

const PREAUTH_TTL_MS = 24 * 60 * 60 * 1000;

function rideAmount(ride) {
  return Math.round(Number(ride.prixFinal) || Number(ride.prixEstime) || 0);
}

function paymentLabel(providerName) {
  return { orange: "Orange Money", mtn: "MTN MoMo", especes: "Especes" }[providerName] || providerName;
}

exports.authorizeRidePayment = paymentEndpoint(async (req, res) => {
  if (isPreflight(req, res)) return;
  if (req.method !== "POST") return res.status(405).json({ error: "POST only" });

  try {
    const uid = await requireAuth(req);
    const body = readBodyObject(req);
    const rideId = String(body.rideId || "").trim();
    const providerName = String(body.provider || "orange").toLowerCase();
    const phoneNumber = normalizePhone(body.phoneNumber);

    if (!rideId) return res.status(400).json({ error: "rideId manquant" });
    if (!["orange", "mtn", "especes"].includes(providerName)) {
      return res.status(400).json({ error: "moyen de paiement invalide" });
    }
    if (providerName !== "especes" && !phoneNumber) {
      return res.status(400).json({ error: "numero Mobile Money invalide" });
    }
    if (REAL_MODE && providerName !== "especes") {
      // Les API Orange/MTN ne disposent pas d'une veritable pre-autorisation
      // dans cette integration : on refuse plutot que de debiter avant la course.
      return res.status(501).json({
        error: "Pre-autorisation indisponible en mode reel. MOBILE_MONEY_MODE=mock est requis.",
      });
    }

    const rideSnap = await db.collection("rides").doc(rideId).get();
    if (!rideSnap.exists) return res.status(404).json({ error: "course introuvable" });
    const ride = rideSnap.data();
    if (ride.passagerId !== uid && !(await isAdmin(uid))) {
      return res.status(403).json({ error: "non autorise pour cette course" });
    }
    if (["terminee", "annulee"].includes(ride.statut)) {
      return res.status(409).json({ error: "cette course est deja close" });
    }

    const amount = rideAmount(ride);
    if (amount <= 0) return res.status(400).json({ error: "prix de la course indisponible" });

    const paymentRef = db.collection("payments").doc(rideId);
    const existingSnap = await paymentRef.get();
    if (existingSnap.exists) {
      const existing = existingSnap.data();
      if (existing.statut === "reussi") {
        return res.json({ paymentId: rideId, status: "reussi", alreadyCaptured: true });
      }
      if (["autorise", "en_attente", "en_cours"].includes(existing.statut)) {
        if (existing.methode === providerName) {
          return res.json({
            paymentId: rideId,
            status: existing.statut,
            alreadyAuthorized: true,
            message: "Moyen de paiement deja enregistre pour cette course",
          });
        }
        return res.status(409).json({
          error: "Un autre moyen de paiement est deja autorise pour cette course.",
        });
      }
    }

    const commission = Math.ceil(amount * COMMISSION_RATE);
    const driverAmount = Math.max(0, amount - commission);
    const now = FieldValue.serverTimestamp();
    const isCash = providerName === "especes";
    const authorizationReference = isCash
      ? ""
      : `AUTH-${providerName.toUpperCase()}-${rideId}-${Date.now()}`;

    await paymentRef.set(
      {
        rideId,
        passagerId: ride.passagerId,
        chauffeuseId: ride.chauffeuseId || "",
        montant: amount,
        montantChauffeur: driverAmount,
        commissionPlateforme: commission,
        methode: providerName,
        provider: providerName,
        phoneNumber: phoneNumber || "",
        currency: CURRENCY,
        statut: isCash ? "en_attente" : "autorise",
        captureStatut: isCash ? "en_attente" : "autorise_non_capture",
        authorizationReference,
        dateAutorisation: now,
        dateExpiration: isCash ? null : new Date(Date.now() + PREAUTH_TTL_MS),
        dateCapture: null,
        releasedAt: null,
        dateCreation: now,
        updatedAt: now,
      },
      { merge: false }
    );

    await db
      .collection("rides")
      .doc(rideId)
      .set(
        {
          paiementId: rideId,
          paiementStatut: isCash ? "en_attente" : "autorise",
          moyenPaiement: providerName,
          prixFinal: amount,
        },
        { merge: true }
      );

    return res.json({
      paymentId: rideId,
      status: isCash ? "en_attente" : "autorise",
      authorizationReference,
      message: isCash
        ? "Paiement a regler en especes a l'arrivee"
        : `Paiement ${paymentLabel(providerName)} autorise. Debit a la fin de la course.`,
    });
  } catch (error) {
    return sendError(res, error);
  }
});

/**
 * Capture effectuee par la chauffeuse apres la fin de la course.
 * Seul ce backend ecrit les montants et les mouvements comptables.
 */
exports.captureRidePayment = paymentEndpoint(async (req, res) => {
  if (isPreflight(req, res)) return;
  if (req.method !== "POST") return res.status(405).json({ error: "POST only" });

  try {
    const uid = await requireAuth(req);
    const body = readBodyObject(req);
    const rideId = String(body.rideId || body.paymentId || "").trim();
    if (!rideId) return res.status(400).json({ error: "rideId manquant" });

    const paymentRef = db.collection("payments").doc(rideId);
    const paymentSnap = await paymentRef.get();
    if (!paymentSnap.exists) return res.status(404).json({ error: "paiement introuvable" });
    const payment = paymentSnap.data();

    const rideSnap = await db.collection("rides").doc(payment.rideId || rideId).get();
    if (!rideSnap.exists) return res.status(404).json({ error: "course introuvable" });
    const ride = rideSnap.data();

    if (ride.chauffeuseId !== uid && !(await isAdmin(uid))) {
      return res.status(403).json({ error: "seule la chauffeuse peut capturer le paiement" });
    }
    if (ride.statut !== "terminee") {
      return res.status(409).json({ error: "la course doit d'abord etre terminee" });
    }
    if (payment.statut === "reussi") {
      return res.json({ status: "reussi", alreadyCaptured: true });
    }
    if (!["autorise", "en_attente"].includes(payment.statut)) {
      return res.status(409).json({
        error: `paiement ${payment.statut || "inconnu"} non capturable`,
      });
    }

    const reference = payment.authorizationReference || payment.providerReference || "mock";
    await confirmPayment(rideId, reference);
    await paymentRef.set(
      {
        captureStatut: "capture",
        dateCapture: FieldValue.serverTimestamp(),
        captureReference: reference,
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );

    return res.json({ status: "reussi", paymentId: rideId });
  } catch (error) {
    return sendError(res, error);
  }
});

/** Libere une autorisation non capturee (course annulee). */
exports.releaseRidePayment = paymentEndpoint(async (req, res) => {
  if (isPreflight(req, res)) return;
  if (req.method !== "POST") return res.status(405).json({ error: "POST only" });

  try {
    const uid = await requireAuth(req);
    const body = readBodyObject(req);
    const rideId = String(body.rideId || body.paymentId || "").trim();
    if (!rideId) return res.status(400).json({ error: "rideId manquant" });

    const paymentRef = db.collection("payments").doc(rideId);
    const paymentSnap = await paymentRef.get();
    if (!paymentSnap.exists) return res.status(404).json({ error: "paiement introuvable" });
    const payment = paymentSnap.data();

    if (
      payment.passagerId !== uid &&
      payment.chauffeuseId !== uid &&
      !(await isAdmin(uid))
    ) {
      return res.status(403).json({ error: "non autorise pour ce paiement" });
    }
    if (payment.statut === "reussi") {
      return res.status(409).json({ error: "paiement deja capture, liberation impossible" });
    }
    if (payment.statut === "libere") {
      return res.json({ status: "libere", alreadyReleased: true });
    }
    if (!["autorise", "en_attente", "en_cours"].includes(payment.statut)) {
      return res.status(409).json({ error: "aucune autorisation a liberer" });
    }

    const now = FieldValue.serverTimestamp();
    await paymentRef.set(
      {
        statut: "libere",
        captureStatut: "annule",
        releasedAt: now,
        updatedAt: now,
        messageErreur: "Autorisation levee apres annulation de la course",
      },
      { merge: true }
    );
    await db
      .collection("rides")
      .doc(payment.rideId || rideId)
      .set({ paiementStatut: "libere" }, { merge: true });

    return res.json({ status: "libere", paymentId: rideId });
  } catch (error) {
    return sendError(res, error);
  }
});

// ---------------------------------------------------------------------------
// Reversements (payouts)
// ---------------------------------------------------------------------------

exports.requestDriverPayout = paymentEndpoint(async (req, res) => {
  if (isPreflight(req, res)) return;
  if (req.method !== "POST") return res.status(405).json({ error: "POST only" });

  try {
    const uid = await requireAuth(req);
    const body = readBodyObject(req);
    const amount = Math.round(Number(body.amount) || 0);
    const providerName = String(body.provider || "").toLowerCase();
    const phoneNumber = normalizePhone(body.phoneNumber);

    if (!["orange", "mtn"].includes(providerName)) {
      return res.status(400).json({ error: "operateur invalide" });
    }
    if (!phoneNumber) {
      return res.status(400).json({ error: "numero Mobile Money invalide" });
    }
    if (!Number.isFinite(amount) || amount < MIN_PAYOUT_XAF) {
      return res.status(400).json({
        error: `montant minimum de retrait : ${MIN_PAYOUT_XAF} FCFA`,
      });
    }

    const payoutRef = db.collection("payouts").doc();
    const balanceRef = db.collection("driverBalances").doc(uid);

    await db.runTransaction(async (tx) => {
      const balanceSnap = await tx.get(balanceRef);
      const available = balanceSnap.exists
        ? Number(balanceSnap.data().availableBalance) || 0
        : 0;

      if (available < amount) {
        const error = new Error("solde insuffisant");
        error.status = 400;
        throw error;
      }

      const now = FieldValue.serverTimestamp();
      tx.set(
        balanceRef,
        {
          driverId: uid,
          availableBalance: available - amount,
          currency: CURRENCY,
          updatedAt: now,
        },
        { merge: true }
      );

      tx.set(payoutRef, {
        driverId: uid,
        amount,
        provider: providerName,
        destinationNumber: phoneNumber,
        status: "en_cours",
        currency: CURRENCY,
        idempotencyKey: payoutRef.id,
        dateCreation: now,
        refunded: false,
      });
    });

    try {
      const provider = getProvider(providerName);
      const result = await provider.payout({
        payoutId: payoutRef.id,
        amount,
        phoneNumber,
        currency: CURRENCY,
      });
      const status = mapProviderStatus(result.status);

      await payoutRef.set(
        {
          providerReference: result.providerReference || "",
          status: status === "FAILED" ? "echoue" : status === "SUCCESS" ? "reussi" : "en_cours",
          dateTraitement: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );

      if (status === "FAILED") {
        await restorePayoutFunds(payoutRef.id);
      }

      return res.json({
        payoutId: payoutRef.id,
        status: status === "FAILED" ? "echoue" : status === "SUCCESS" ? "reussi" : "en_cours",
      });
    } catch (providerError) {
      await payoutRef.set(
        {
          status: "echoue",
          erreur: providerError.message,
          dateTraitement: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );
      await restorePayoutFunds(payoutRef.id);
      throw providerError;
    }
  } catch (error) {
    return sendError(res, error);
  }
});

exports.checkPayoutStatus = paymentEndpoint(async (req, res) => {
  if (isPreflight(req, res)) return;
  if (req.method !== "POST") return res.status(405).json({ error: "POST only" });

  try {
    const uid = await requireAuth(req);
    const body = readBodyObject(req);
    const payoutId = String(body.payoutId || "").trim();
    if (!payoutId) return res.status(400).json({ error: "payoutId manquant" });

    const payoutRef = db.collection("payouts").doc(payoutId);
    const payoutSnap = await payoutRef.get();
    if (!payoutSnap.exists) return res.status(404).json({ error: "reversement introuvable" });

    const payout = payoutSnap.data();
    if (payout.driverId !== uid && !(await isAdmin(uid))) {
      return res.status(403).json({ error: "non autorise" });
    }
    if (["reussi", "echoue"].includes(payout.status)) {
      return res.json({ status: payout.status });
    }
    if (!payout.providerReference) {
      return res.json({ status: payout.status || "en_cours" });
    }

    const provider = getProvider(payout.provider);
    const result = await provider.checkPayout(payout.providerReference);
    const status = mapProviderStatus(result.status);

    if (status === "SUCCESS") {
      await payoutRef.set(
        { status: "reussi", dateTraitement: FieldValue.serverTimestamp() },
        { merge: true }
      );
      return res.json({ status: "reussi" });
    }
    if (status === "FAILED") {
      await restorePayoutFunds(payoutId);
      return res.json({ status: "echoue" });
    }
    return res.json({ status: "en_cours" });
  } catch (error) {
    return sendError(res, error);
  }
});

// ---------------------------------------------------------------------------
// Webhooks operateurs
// ---------------------------------------------------------------------------

async function findPaymentByReference(reference) {
  const direct = await db.collection("payments").doc(reference).get();
  if (direct.exists) return { id: direct.id, data: direct.data() };

  for (const field of ["providerReference", "providerSecondaryReference"]) {
    const snap = await db
      .collection("payments")
      .where(field, "==", reference)
      .limit(1)
      .get();
    if (!snap.empty) {
      return { id: snap.docs[0].id, data: snap.docs[0].data() };
    }
  }
  return null;
}

async function handleWebhook(providerName, req, res) {
  const expectedSecret = process.env.MOBILE_MONEY_WEBHOOK_SECRET;
  if (expectedSecret && req.headers["x-webhook-secret"] !== expectedSecret) {
    return res.status(401).json({ error: "signature invalide" });
  }

  const payload = readBodyObject(req);
  const status = mapProviderStatus(
    payload.status || payload.transactionStatus || payload.state
  );
  const reference =
    providerName === "mtn"
      ? payload.externalId || payload.referenceId || payload.financialTransactionId
      : payload.order_id || payload.reference || payload.pay_token || payload.txnid;

  if (!reference) {
    return res.status(400).json({ error: "reference manquante" });
  }

  const eventId = `${providerName}_${reference}_${status}`.replace(/[^A-Za-z0-9_-]/g, "_");
  const eventRef = db.collection("webhookEvents").doc(eventId);

  const isNew = await db.runTransaction(async (tx) => {
    const snap = await tx.get(eventRef);
    if (snap.exists) return false;
    tx.set(eventRef, {
      provider: providerName,
      reference: String(reference),
      status,
      payload,
      receivedAt: FieldValue.serverTimestamp(),
    });
    return true;
  });

  if (!isNew) {
    return res.json({ received: true, duplicate: true });
  }

  const payment = await findPaymentByReference(String(reference));
  if (payment) {
    if (status === "SUCCESS") {
      if (payment.data.statut === "autorise") {
        // L'operateur a valide l'autorisation : on attend toujours la capture
        // de la chauffeuse avant de debiter et de crediter le solde.
        await db
          .collection("payments")
          .doc(payment.id)
          .set(
            { operatorAuthorizationConfirmed: true, updatedAt: FieldValue.serverTimestamp() },
            { merge: true }
          );
      } else {
        await confirmPayment(payment.id, String(reference));
      }
    } else if (status === "FAILED") {
      await failPayment(payment.id, "Notification operateur : echec");
    }
  } else {
    functions.logger.warn("webhook sans paiement correspondant", { providerName, reference });
  }

  return res.json({ received: true });
}

exports.orangeWebhook = paymentEndpoint(async (req, res) => {
  if (isPreflight(req, res)) return;
  try {
    return await handleWebhook("orange", req, res);
  } catch (error) {
    return sendError(res, error);
  }
});

exports.mtnWebhook = paymentEndpoint(async (req, res) => {
  if (isPreflight(req, res)) return;
  try {
    return await handleWebhook("mtn", req, res);
  } catch (error) {
    return sendError(res, error);
  }
});

// ---------------------------------------------------------------------------
// Notifications FCM (inchange)
// ---------------------------------------------------------------------------

exports.sendFcmNotification = functions.firestore
  .document("notifications/{notificationId}")
  .onCreate(async (snap) => {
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
        await db.collection("users").doc(userId).update({ fcmToken: "" }).catch(() => {});
      }
    }
  });

// Rappels de courses programmees (inchange).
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
        body: "Votre course programmee part bientot. Votre chauffeuse peut se preparer.",
        type: "ride_scheduled_reminder",
        rideId: doc.id,
        timestamp: FieldValue.serverTimestamp(),
      });

      await doc.ref.update({ rappelEnvoye: true });
      count += 1;
    }
    functions.logger.info("scheduledRideReminders sent", { count });
  });

// ---------------------------------------------------------------------------
// Console admin (web) — endpoints Admin SDK.
//
// Ces endpoints vérifient le rôle ADMIN CÔTÉ SERVEUR : le navigateur ne peut
// pas contourner la console en modifiant JavaScript ou l'état local.
// ---------------------------------------------------------------------------

const HttpsError = functions.https.HttpsError;

async function requireAdmin(context) {
  if (!context.auth || !context.auth.uid) {
    throw new HttpsError("unauthenticated", "Connexion requise.");
  }
  const snap = await db.collection("users").doc(context.auth.uid).get();
  if (!snap.exists || snap.data().role !== "admin") {
    throw new HttpsError("permission-denied", "Accès réservé aux administrateurs.");
  }
  return context.auth.uid;
}

const DOC_STATUSES = ["en_attente", "valide", "refuse", "document_complementaire_demande"];

function computeProfileUpdates(docs, adminId) {
  const now = FieldValue.serverTimestamp();
  const allValid = docs.length > 0 && docs.every((d) => d.statut === "valide");
  if (allValid) {
    return {
      statutProfil: "valide",
      dateValidationProfil: now,
      documentsValides: true,
      adminCommentaireProfil: "",
      lastAdminId: adminId,
      dateModerationProfil: now,
    };
  }
  const statutProfil = docs.some((d) => d.statut === "en_attente")
    ? "en_attente"
    : docs.some((d) => d.statut === "document_complementaire_demande")
      ? "documents_complementaires_demandes"
      : "rejete";
  return {
    statutProfil,
    documentsValides: false,
    lastAdminId: adminId,
    dateModerationProfil: now,
  };
}

/**
 * Valide/refuse un document et recalcule le profil chauffeur dans la MÊME
 * transaction. Un profil n'est approuvé que si TOUS ses documents sont valides.
 */
exports.adminReviewDocument = functions.region("us-central1").https.onCall(async (data, context) => {
  const adminId = await requireAdmin(context);
  const docId = String(data.docId || "");
  const statut = String(data.statut || "");
  const commentaire = String(data.commentaire || "");
  if (!docId || !DOC_STATUSES.includes(statut)) {
    throw new HttpsError("invalid-argument", "Document ou statut invalide.");
  }

  const driverId = await db.runTransaction(async (tx) => {
    const docRef = db.collection("documents").doc(docId);
    const docSnap = await tx.get(docRef);
    if (!docSnap.exists) throw new HttpsError("not-found", "Document introuvable.");
    const did = docSnap.data().driverId;
    if (!did) throw new HttpsError("failed-precondition", "Document sans chauffeur.");

    // Firestore exige que TOUTES les lectures soient faites avant les écritures.
    // On lit donc aussi les autres documents avant de modifier quoi que ce soit,
    // puis on remplace la décision en cours dans la copie utilisée pour recalculer
    // le profil chauffeur.
    const allDocs = await tx.get(db.collection("documents").where("driverId", "==", did));
    const updatedDocs = allDocs.docs.map((d) => d.id === docId ? { ...d.data(), statut } : d.data());

    tx.update(docRef, {
      statut,
      commentaireAdmin: commentaire,
      dateTraitement: FieldValue.serverTimestamp(),
      adminId,
    });
    tx.update(db.collection("drivers").doc(did), computeProfileUpdates(updatedDocs, adminId));
    return did;
  });

  const messages = {
    valide: ["Document validé", "Votre document a été accepté."],
    refuse: ["Document refusé", commentaire || "Votre document a été refusé."],
    document_complementaire_demande: ["Document complémentaire demandé", commentaire || "Veuillez fournir un document complémentaire."],
  };
  const [title, body] = messages[statut] || ["Document mis à jour", ""];
  await db.collection("notifications").add({
    token: "",
    userId: driverId,
    title,
    body,
    type: `doc_${statut}`,
    timestamp: FieldValue.serverTimestamp(),
  });

  return { ok: true, driverId, statut };
});

exports.adminSetUserStatus = functions.region("us-central1").https.onCall(async (data, context) => {
  const adminId = await requireAdmin(context);
  const userId = String(data.userId || "");
  const statut = String(data.statut || "");
  if (!userId || !["actif", "bloque"].includes(statut)) {
    throw new HttpsError("invalid-argument", "Utilisateur ou statut invalide.");
  }

  const snap = await db.collection("users").doc(userId).get();
  if (!snap.exists) throw new HttpsError("not-found", "Utilisateur introuvable.");
  const role = snap.data().role || "passenger";

  await db.runTransaction(async (tx) => {
    tx.update(db.collection("users").doc(userId), {
      statut,
      lastAdminId: adminId,
      dateModerationCompte: FieldValue.serverTimestamp(),
    });
    if (role === "driver" && statut === "bloque") {
      tx.update(db.collection("drivers").doc(userId), {
        statutConduite: "hors_ligne",
        estDisponible: false,
      });
    }
  });

  try {
    await admin.auth().updateUser(userId, { disabled: statut === "bloque" });
  } catch (e) {
    functions.logger.warn("adminSetUserStatus: Auth update failed", e.message);
  }
  return { ok: true, userId, statut };
});

exports.adminDeleteUser = functions.region("us-central1").https.onCall(async (data, context) => {
  await requireAdmin(context);
  const userId = String(data.userId || "");
  if (!userId) throw new HttpsError("invalid-argument", "Utilisateur requis.");

  const batch = db.batch();
  batch.delete(db.collection("users").doc(userId));
  batch.delete(db.collection("drivers").doc(userId));

  const docs = await db.collection("documents").where("driverId", "==", userId).get();
  docs.docs.forEach((doc) => batch.delete(doc.ref));
  const vehicles = await db.collection("vehicles").where("driverId", "==", userId).get();
  vehicles.docs.forEach((doc) => batch.delete(doc.ref));
  await batch.commit();

  try {
    await admin.auth().deleteUser(userId);
  } catch (e) {
    if (e.code !== "auth/user-not-found") {
      functions.logger.warn("adminDeleteUser: Auth delete failed", e.message);
    }
  }
  return { ok: true, userId };
});

exports.adminReplyTicket = functions.region("us-central1").https.onCall(async (data, context) => {
  const adminId = await requireAdmin(context);
  const ticketId = String(data.ticketId || "");
  const message = String(data.message || "").trim();
  const statut = String(data.statut || "en_cours");
  if (!ticketId || !message) throw new HttpsError("invalid-argument", "Ticket et message requis.");

  await db.collection("support_tickets").doc(ticketId).update({
    statut,
    updatedAt: FieldValue.serverTimestamp(),
    messages: FieldValue.arrayUnion({
      authorId: adminId,
      authorRole: "admin",
      message,
      date: admin.firestore.Timestamp.now(),
    }),
  });
  return { ok: true, ticketId };
});

exports.adminResolveTicket = functions.region("us-central1").https.onCall(async (data, context) => {
  await requireAdmin(context);
  const ticketId = String(data.ticketId || "");
  if (!ticketId) throw new HttpsError("invalid-argument", "Ticket requis.");
  await db.collection("support_tickets").doc(ticketId).update({
    statut: "resolu",
    updatedAt: FieldValue.serverTimestamp(),
  });
  return { ok: true, ticketId };
});

/** Catalogue dynamique (types de véhicules) lu depuis config/vehicleTypes. */
exports.getCatalog = functions.region("us-central1").https.onCall(async (_data, context) => {
  if (!context.auth) throw new HttpsError("unauthenticated", "Connexion requise.");
  const snap = await db.collection("config").doc("vehicleTypes").get();
  const types = snap.exists && Array.isArray(snap.data().items) && snap.data().items.length
    ? snap.data().items
    : [
        { id: "berline", name: "Berline", basePrice: 3.0, pricePerKm: 1.2, seats: 4, etaMinutes: 5 },
        { id: "suv", name: "SUV", basePrice: 4.0, pricePerKm: 1.5, seats: 6, etaMinutes: 7 },
        { id: "moto", name: "Moto", basePrice: 2.0, pricePerKm: 0.9, seats: 1, etaMinutes: 3 },
      ];
  return { vehicleTypes: types };
});

// ---------------------------------------------------------------------------
// Partage de trajet en direct
// ---------------------------------------------------------------------------
// Un lien public contient UNIQUEMENT un token opaque : ni rideId, ni uid, ni
// position. Le backend lit Firestore avec l'Admin SDK, donc aucune modification
// des rules n'est necessaire. Le token expire et peut etre revoque.

const TRIP_SHARE_COLLECTION = "rideShares";
const TRIP_SHARE_TTL_MS = 24 * 60 * 60 * 1000;
const TRACKING_PAGE_URL = "https://uberkms-b05fa.web.app/track.html";
const ACTIVE_SHARE_STATUSES = ["en_attente", "programmee", "acceptee", "chauffeur_en_route", "arrivee", "en_cours"];

function publicCors(req, res) {
  res.set("Access-Control-Allow-Origin", "*");
  res.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  res.set("Access-Control-Allow-Headers", "Content-Type, Authorization, X-Webhook-Secret");
  if (req.method === "OPTIONS") {
    res.status(204).end();
    return true;
  }
  return false;
}

/** Cree un lien de suivi public pour une course (passager ou chauffeur seulement). */
exports.createTripShareLink = functions.region("us-central1").https.onRequest(async (req, res) => {
  if (publicCors(req, res)) return;
  try {
    const uid = await requireAuth(req);
    const body = readBodyObject(req);
    const rideId = String(body.rideId || "").trim();
    if (!rideId) throw Object.assign(new Error("Course requise."), { status: 400 });

    const rideSnap = await db.collection("rides").doc(rideId).get();
    if (!rideSnap.exists) throw Object.assign(new Error("Course introuvable."), { status: 404 });
    const ride = rideSnap.data();
    if (ride.passagerId !== uid && ride.chauffeuseId !== uid) {
      throw Object.assign(new Error("Accès refusé à cette course."), { status: 403 });
    }

    const token = crypto.randomBytes(24).toString("hex");
    await db.collection(TRIP_SHARE_COLLECTION).doc(token).set({
      rideId,
      createdBy: uid,
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
      expiresAt: admin.firestore.Timestamp.fromMillis(Date.now() + TRIP_SHARE_TTL_MS),
      active: true,
    });
    res.json({ url: `${TRACKING_PAGE_URL}?token=${token}`, expiresAt: Date.now() + TRIP_SHARE_TTL_MS });
  } catch (error) {
    sendError(res, error);
  }
});

/** Donnees minimales et publiques pour la page de suivi, authentifiees par token. */
exports.getTripShare = functions.region("us-central1").https.onRequest(async (req, res) => {
  if (publicCors(req, res)) return;
  try {
    const token = String((req.query && req.query.token) || readBodyObject(req).token || "").trim();
    if (!token) throw Object.assign(new Error("Lien de suivi invalide."), { status: 400 });

    const shareSnap = await db.collection(TRIP_SHARE_COLLECTION).doc(token).get();
    if (!shareSnap.exists) throw Object.assign(new Error("Lien de suivi introuvable."), { status: 404 });
    const share = shareSnap.data();
    if (share.active === false) throw Object.assign(new Error("Lien de suivi révoqué."), { status: 403 });
    const expiresAt = share.expiresAt && typeof share.expiresAt.toMillis === "function"
      ? share.expiresAt.toMillis()
      : 0;
    if (expiresAt && expiresAt < Date.now()) {
      throw Object.assign(new Error("Lien de suivi expiré."), { status: 410 });
    }

    const rideSnap = await db.collection("rides").doc(share.rideId).get();
    if (!rideSnap.exists) throw Object.assign(new Error("Course introuvable."), { status: 404 });
    const ride = rideSnap.data();

    let driverPosition = null;
    let positionUpdatedAt = null;
    let driverName = "";
    let driverRating = 0;
    let reviewCount = 0;
    let vehicle = null;
    if (ride.chauffeuseId) {
      const driverSnap = await db.collection("drivers").doc(ride.chauffeuseId).get();
      const driver = driverSnap.exists ? driverSnap.data() : {};
      if (driver.position && typeof driver.position.latitude === "number") {
        driverPosition = { lat: driver.position.latitude, lng: driver.position.longitude };
      }
      if (driver.derniereMiseAJourPosition && typeof driver.derniereMiseAJourPosition.toMillis === "function") {
        positionUpdatedAt = driver.derniereMiseAJourPosition.toMillis();
      }
      driverRating = Number(driver.noteMoyenne || 0);
      reviewCount = Number(driver.nombreAvis || 0);

      let vehicleSnap = null;
      if (driver.vehiculeActuelId) {
        vehicleSnap = await db.collection("vehicles").doc(driver.vehiculeActuelId).get();
      } else {
        const byDriver = await db.collection("vehicles").where("driverId", "==", ride.chauffeuseId).limit(1).get();
        vehicleSnap = byDriver.docs[0] || null;
      }
      if (vehicleSnap && vehicleSnap.exists) {
        const v = vehicleSnap.data();
        vehicle = {
          marque: v.marque || "",
          modele: v.modele || "",
          plaque: v.plaqueImmatriculation || "",
          photoUrl: v.photoUrl || "",
        };
      }

      const userSnap = await db.collection("users").doc(ride.chauffeuseId).get();
      if (userSnap.exists) {
        const user = userSnap.data();
        driverName = [user.prenom, user.nom].filter(Boolean).join(" ").trim();
      }
    }

    const status = ride.statut || "en_attente";
    res.json({
      status,
      active: ACTIVE_SHARE_STATUSES.includes(status),
      depart: ride.depart || null,
      arrivee: ride.arrivee || null,
      driverPosition,
      positionUpdatedAt,
      driverName,
      driverRating,
      reviewCount,
      vehicle,
      price: Number(ride.prixFinal || 0) || (Number(ride.prixEstime || 0) + Number(ride.montantAttente || 0)),
      estimatedMinutes: Number(ride.dureeEstimeeMinutes || 0),
      updatedAt: Date.now(),
    });
  } catch (error) {
    sendError(res, error);
  }
});

/** Revoque un lien de partage (passager ou chauffeur de la course). */
exports.revokeTripShare = functions.region("us-central1").https.onRequest(async (req, res) => {
  if (publicCors(req, res)) return;
  try {
    const uid = await requireAuth(req);
    const token = String(readBodyObject(req).token || "").trim();
    if (!token) throw Object.assign(new Error("Token requis."), { status: 400 });
    const ref = db.collection(TRIP_SHARE_COLLECTION).doc(token);
    const snap = await ref.get();
    if (!snap.exists) throw Object.assign(new Error("Lien introuvable."), { status: 404 });
    const rideId = snap.data().rideId;
    const rideSnap = await db.collection("rides").doc(rideId).get();
    const ride = rideSnap.exists ? rideSnap.data() : {};
    if (ride.passagerId !== uid && ride.chauffeuseId !== uid) {
      throw Object.assign(new Error("Accès refusé."), { status: 403 });
    }
    await ref.update({ active: false, revokedAt: admin.firestore.FieldValue.serverTimestamp() });
    res.json({ ok: true });
  } catch (error) {
    sendError(res, error);
  }
});

/**
 * Le partage live s'arrête avec la course : dès que le statut passe à
 * terminee/annulee, tous les liens actifs de cette course sont révoqués.
 * Côté client, le token est aussi supprimé du stockage local.
 */
exports.revokeTripSharesOnRideEnd = functions.region("us-central1")
  .firestore.document("rides/{rideId}")
  .onUpdate(async (change, context) => {
    const before = change.before.data() || {};
    const after = change.after.data() || {};
    if (before.statut === after.statut || !["terminee", "annulee"].includes(after.statut)) return null;

    const snap = await db.collection(TRIP_SHARE_COLLECTION)
      .where("rideId", "==", context.params.rideId)
      .where("active", "==", true)
      .get();
    if (snap.empty) return null;

    const batch = db.batch();
    snap.forEach((doc) => batch.update(doc.ref, {
      active: false,
      revokedAt: admin.firestore.FieldValue.serverTimestamp(),
      revokedReason: after.statut,
    }));
    await batch.commit();
    return null;
  });

// ---------------------------------------------------------------------------
// Récapitulatif par e-mail
// ---------------------------------------------------------------------------
// L'envoi réel nécessite SMTP_HOST / SMTP_PORT / SMTP_USER / SMTP_PASS et
// éventuellement SMTP_FROM. Sans configuration, le trigger se contente de
// journaliser : aucune course n'est bloquée par l'absence de fournisseur mail.

function escapeHtml(value) {
  return String(value ?? "").replace(/[&<>"']/g, (c) => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;",
  }[c]));
}

function formatXaf(value) {
  return new Intl.NumberFormat("fr-FR").format(Math.round(Number(value) || 0)) + " FCFA";
}

function addressLabel(location) {
  if (!location) return "—";
  const text = String(location.adresse || "").trim();
  if (text.length > 3) return text;
  if (typeof location.lat === "number" && typeof location.lng === "number") {
    return `${location.lat.toFixed(5)}, ${location.lng.toFixed(5)}`;
  }
  return "—";
}

function dateLabel(timestamp) {
  if (!timestamp || typeof timestamp.toDate !== "function") return "—";
  return new Intl.DateTimeFormat("fr-FR", {
    dateStyle: "long", timeStyle: "short", timeZone: "Africa/Abidjan",
  }).format(timestamp.toDate());
}

exports.sendRideReceipt = functions.region("us-central1")
  .firestore.document("rides/{rideId}")
  .onUpdate(async (change, context) => {
    const before = change.before.data() || {};
    const after = change.after.data() || {};
    if (after.statut !== "terminee" || before.statut === "terminee" || before.recapEnvoye) return null;
    // Ignore la mise à jour interne `recapTentativeAt` pour éviter une boucle
    // de trigger, tout en autorisant une nouvelle tentative sur une vraie
    // modification ultérieure de la course.
    if (after.recapTentativeAt && !before.recapTentativeAt) return null;

    const rideId = context.params.rideId;
    const ref = change.after.ref;

    const host = process.env.SMTP_HOST;
    const user = process.env.SMTP_USER;
    const pass = process.env.SMTP_PASS;
    if (!host || !user || !pass) {
      // On ne marque pas `recapEnvoye` : dès que SMTP sera configuré, une
      // prochaine mise à jour de la course déclenchera l'envoi normalement.
      console.warn("Récapitulatif non envoyé : SMTP non configuré pour la course", rideId);
      return null;
    }
    await ref.update({ recapTentativeAt: admin.firestore.FieldValue.serverTimestamp() });

    const [userSnap, driverSnap] = await Promise.all([
      after.passagerId ? db.collection("users").doc(after.passagerId).get() : Promise.resolve(null),
      after.chauffeuseId ? db.collection("users").doc(after.chauffeuseId).get() : Promise.resolve(null),
    ]);
    const email = userSnap && userSnap.exists ? userSnap.data().email : "";
    if (!email) {
      console.warn("Récapitulatif non envoyé : e-mail passager absent pour", rideId);
      return null;
    }

    const driver = driverSnap && driverSnap.exists ? driverSnap.data() : {};
    const driverName = [driver.prenom, driver.nom].filter(Boolean).join(" ").trim() || "Votre chauffeuse";
    const finalPrice = Number(after.prixFinal || after.prixEstime || 0);
    const waiting = Number(after.montantAttente || 0);
    const basePrice = Math.max(0, finalPrice - waiting);
    const rows = [
      ["Numéro de course", after.numeroCourse || rideId],
      ["Date", dateLabel(after.dateFin || after.dateDebut)],
      ["Départ", addressLabel(after.depart)],
      ["Arrivée", addressLabel(after.arrivee)],
      ["Chauffeuse", driverName],
      ["Distance", `${Number(after.distanceKm || 0).toFixed(1)} km`],
      ["Paiement", after.paiementStatut === "en_attente" ? "Espèces réglées à l'arrivée" : "Digital"],
    ];

    const html = `
      <div style="font-family:Arial,sans-serif;color:#0F172A;max-width:620px;margin:auto">
        <div style="background:linear-gradient(120deg,#1565C0,#EC4899);padding:22px;border-radius:16px;color:#fff">
          <h1 style="margin:0;font-size:22px">Votre course SafeRide est terminée</h1>
          <p style="margin:6px 0 0;opacity:.9">Merci de votre confiance. Voici le récapitulatif de votre trajet.</p>
        </div>
        <table style="width:100%;border-collapse:collapse;margin-top:18px;font-size:14px">
          ${rows.map(([label, value]) => `
            <tr><td style="padding:9px 0;color:#475569;border-bottom:1px solid #E2E8F0">${escapeHtml(label)}</td>
            <td style="padding:9px 0;text-align:right;font-weight:600;border-bottom:1px solid #E2E8F0">${escapeHtml(value)}</td></tr>
          `).join("")}
        </table>
        <div style="margin-top:18px;background:#F8FAFC;border-radius:12px;padding:16px">
          <div style="display:flex;justify-content:space-between"><span>Trait du trajet</span><strong>${formatXaf(basePrice)}</strong></div>
          ${waiting > 0 ? `<div style="display:flex;justify-content:space-between;margin-top:6px;color:#475569"><span>Attente (${Number(after.attenteMinutesFacturees || 0)} min)</span><strong>${formatXaf(waiting)}</strong></div>` : ""}
          <div style="display:flex;justify-content:space-between;margin-top:12px;padding-top:12px;border-top:1px solid #CBD5E1;font-size:18px"><strong>Total</strong><strong style="color:#1565C0">${formatXaf(finalPrice)}</strong></div>
        </div>
        <p style="margin-top:20px;font-size:13px;color:#475569">
          N'hésitez pas à laisser une note à votre chauffeuse depuis l'application : votre avis alimente le classement SafeRide.
        </p>
      </div>`;

    const transporter = nodemailer.createTransport({
      host,
      port: Number(process.env.SMTP_PORT || 587),
      secure: process.env.SMTP_SECURE === "true",
      auth: { user, pass },
    });
    await transporter.sendMail({
      from: process.env.SMTP_FROM || `SafeRide <${user}>`,
      to: email,
      subject: `Récapitulatif de votre course ${after.numeroCourse || rideId}`,
      html,
    });
    await ref.update({ recapEnvoye: true, recapEnvoyeaAt: admin.firestore.FieldValue.serverTimestamp() });
    return null;
  });

// ---------------------------------------------------------------------------
// Classement des chauffeuses (admin)
// ---------------------------------------------------------------------------
// La moyenne est recalculée depuis `reviews` : somme des étoiles / nombre d'avis.
// On ne fait pas confiance aux champs dénormalisés du document chauffeur, qui
// peuvent être absents ou périmés sur d'anciennes courses.

const RANKING_TIERS = {
  premium: { min: 4.7, minReviews: 10, bonus: 10000, label: "Premium" },
  gold: { min: 4.2, minReviews: 5, bonus: 5000, label: "Gold" },
  classic: { min: 0, minReviews: 0, bonus: 0, label: "Classique" },
};

function tierFor(average, count) {
  if (count >= RANKING_TIERS.premium.minReviews && average >= RANKING_TIERS.premium.min) return "premium";
  if (count >= RANKING_TIERS.gold.minReviews && average >= RANKING_TIERS.gold.min) return "gold";
  return "classic";
}

/** Classement complet réservé à l'administrateur : note = somme(étoiles) / nombreAvis. */
exports.adminGetDriverRankings = functions.region("us-central1").https.onRequest(async (req, res) => {
  if (publicCors(req, res)) return;
  try {
    const uid = await requireAuth(req);
    const userSnap = await db.collection("users").doc(uid).get();
    if (!userSnap.exists || userSnap.data().role !== "admin") {
      throw Object.assign(new Error("Accès réservé aux administrateurs."), { status: 403 });
    }

    const [driversSnap, reviewsSnap, ridesSnap, paymentsSnap] = await Promise.all([
      db.collection("drivers").get(),
      db.collection("reviews").get(),
      db.collection("rides").get(),
      db.collection("payments").get(),
    ]);

    const totals = new Map();
    reviewsSnap.forEach((doc) => {
      const data = doc.data();
      const recipient = data.destinataireId;
      const note = Number(data.note);
      if (!recipient || !Number.isFinite(note) || note < 1 || note > 5) return;
      const current = totals.get(recipient) || { sum: 0, count: 0 };
      current.sum += note;
      current.count += 1;
      totals.set(recipient, current);
    });

    // Courses terminées et gains réellement capturés : on ne fait pas confiance
    // au compteur dénormalisé du document chauffeur.
    const activity = new Map();
    const statsFor = (id) => {
      if (!activity.has(id)) activity.set(id, { courses: 0, gains: 0 });
      return activity.get(id);
    };
    ridesSnap.forEach((doc) => {
      const ride = doc.data() || {};
      if (ride.statut !== "terminee" || !ride.chauffeuseId) return;
      statsFor(ride.chauffeuseId).courses += 1;
    });
    paymentsSnap.forEach((doc) => {
      const payment = doc.data() || {};
      const captured = payment.statut === "reussi" || payment.captureStatut === "capture";
      if (!captured || !payment.chauffeuseId) return;
      statsFor(payment.chauffeuseId).gains += Number(payment.montantChauffeur || 0);
    });

    const rankings = driversSnap.docs.map((doc) => {
      const driver = doc.data() || {};
      const total = totals.get(doc.id) || { sum: 0, count: 0 };
      const stats = activity.get(doc.id) || { courses: 0, gains: 0 };
      const average = total.count ? total.sum / total.count : 0;
      const tier = tierFor(average, total.count);
      const name = [driver.prenom, driver.nom].filter(Boolean).join(" ").trim() ||
        driver.nomComplet || "Chauffeur";
      return {
        driverId: doc.id,
        name,
        sommeEtoiles: total.sum,
        nombreAvis: total.count,
        noteMoyenne: Math.round(average * 100) / 100,
        tier,
        tierLabel: RANKING_TIERS[tier].label,
        primeMensuelle: RANKING_TIERS[tier].bonus,
        statutProfil: driver.statutProfil || "en_attente",
        nombreCourses: stats.courses || Number(driver.nombreCourses || 0),
        gainsTotaux: Math.round(stats.gains),
      };
    }).sort((a, b) =>
      b.noteMoyenne - a.noteMoyenne ||
      b.nombreAvis - a.nombreAvis ||
      b.nombreCourses - a.nombreCourses ||
      a.name.localeCompare(b.name, "fr")
    );

    const aggregates = rankings.reduce((acc, row) => ({
      chauffeuses: acc.chauffeuses + 1,
      avis: acc.avis + row.nombreAvis,
      courses: acc.courses + row.nombreCourses,
      gains: acc.gains + row.gainsTotaux,
      primes: acc.primes + row.primeMensuelle,
    }), { chauffeuses: 0, avis: 0, courses: 0, gains: 0, primes: 0 });

    res.json({
      rankings,
      tiers: RANKING_TIERS,
      aggregates,
      rule: "noteMoyenne = somme des étoiles / nombre d'avis",
    });
  } catch (error) {
    sendError(res, error);
  }
});
