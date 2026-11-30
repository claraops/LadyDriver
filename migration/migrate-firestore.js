#!/usr/bin/env node
/**
 * Migration Firestore : ancien projet -> nouveau projet.
 *
 * Usage :
 *   1. Placer les clés de service dans migration/keys/old.json et new.json
 *   2. cd migration && npm install
 *   3. node migrate-firestore.js
 *
 * Le script :
 *  - copie TOUTES les collections (et sous-collections) en conservant les IDs
 *  - ignore la collection "notifications" (file d'attente FCM : la copier
 *    rejouerait des envois de push côté nouveau projet)
 *  - réinitialise les fcmToken des utilisateurs (les anciens tokens
 *    appartiennent à l'ancien projet Firebase et sont invalides)
 *
 * Les documents ne sont pas modifiés : mêmes champs, mêmes IDs, mêmes
 * Timestamps/GeoPoints. Aucun changement de code n'est nécessaire.
 */

const fs = require("fs");
const path = require("path");
const admin = require("firebase-admin");

const KEYS_DIR = path.join(__dirname, "keys");
const OLD_KEY = process.env.OLD_KEY || path.join(KEYS_DIR, "old.json");
const NEW_KEY = process.env.NEW_KEY || path.join(KEYS_DIR, "new.json");

// Ne jamais recopier la file de notifications : cela déclencherait les
// Cloud Functions d'envoi FCM du nouveau projet.
const SKIP_COLLECTIONS = new Set(["notifications"]);

function loadKey(file) {
  const absolute = path.resolve(file);
  if (!fs.existsSync(absolute)) {
    console.error(`Clé de service introuvable : ${absolute}`);
    console.error("Télécharge-la depuis Firebase Console > Paramètres du projet > Comptes de service.");
    process.exit(1);
  }
  return require(absolute);
}

const oldApp = admin.initializeApp(
  { credential: admin.credential.cert(loadKey(OLD_KEY)) },
  "old"
);
const newApp = admin.initializeApp(
  { credential: admin.credential.cert(loadKey(NEW_KEY)) },
  "new"
);

const oldDb = oldApp.firestore();
const newDb = newApp.firestore();

let copiedDocs = 0;

async function copyCollection(oldRef, newRef, label) {
  const snap = await oldRef.get();
  let batch = newDb.batch();
  let pending = 0;

  for (const doc of snap.docs) {
    batch.set(newRef.doc(doc.id), doc.data());
    pending += 1;
    copiedDocs += 1;

    if (pending >= 400) {
      await batch.commit();
      batch = newDb.batch();
      pending = 0;
    }
  }
  if (pending > 0) await batch.commit();

  console.log(`  ${label} : ${snap.size} document(s)`);

  // Sous-collections (ex: users/{uid}/favorite_addresses)
  for (const doc of snap.docs) {
    const subcollections = await doc.ref.listCollections();
    for (const sub of subcollections) {
      if (SKIP_COLLECTIONS.has(sub.id)) continue;
      await copyCollection(
        sub,
        newRef.doc(doc.id).collection(sub.id),
        `${label}/${doc.id}/${sub.id}`
      );
    }
  }
}

async function clearFcmTokens() {
  const snap = await newDb.collection("users").get();
  let batch = newDb.batch();
  let pending = 0;
  let cleared = 0;

  for (const doc of snap.docs) {
    const data = doc.data();
    if (data && data.fcmToken) {
      batch.update(doc.ref, { fcmToken: "" });
      pending += 1;
      cleared += 1;
    }
    if (pending >= 400) {
      await batch.commit();
      batch = newDb.batch();
      pending = 0;
    }
  }
  if (pending > 0) await batch.commit();
  console.log(`  fcmToken réinitialisés : ${cleared}`);
}

async function main() {
  console.log("=== Migration Firestore ===");
  console.log(`  source      : ${oldApp.options.projectId || "ancien projet"}`);
  console.log(`  destination : ${newApp.options.projectId || "nouveau projet"}`);
  console.log("");

  const collections = await oldDb.listCollections();
  for (const col of collections) {
    if (SKIP_COLLECTIONS.has(col.id)) {
      console.log(`  ${col.id} : ignorée (file d'attente FCM)`);
      continue;
    }
    await copyCollection(col, newDb.collection(col.id), col.id);
  }

  console.log("");
  await clearFcmTokens();

  console.log("");
  console.log(`Terminé : ${copiedDocs} document(s) copié(s).`);
}

main()
  .then(() => process.exit(0))
  .catch((error) => {
    console.error("Échec de la migration :", error);
    process.exit(1);
  });
