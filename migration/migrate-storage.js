#!/usr/bin/env node
/**
 * Migration Firebase Storage : ancien bucket -> nouveau bucket.
 *
 * Usage :
 *   1. Placer les clés de service dans migration/keys/old.json et new.json
 *   2. cd migration && npm install
 *   3. node migrate-storage.js
 *
 * Copie tous les fichiers (documents chauffeurs, avatars, ...) en conservant
 * les chemins. Les téléchargements existants dans l'app continuent donc de
 * fonctionner avec les mêmes URLs de chemin.
 *
 * Les noms de buckets peuvent être surchargés :
 *   OLD_BUCKET=... NEW_BUCKET=... node migrate-storage.js
 */

const fs = require("fs");
const path = require("path");
const admin = require("firebase-admin");

const KEYS_DIR = path.join(__dirname, "keys");
const OLD_KEY = process.env.OLD_KEY || path.join(KEYS_DIR, "old.json");
const NEW_KEY = process.env.NEW_KEY || path.join(KEYS_DIR, "new.json");

// Valeurs issues des google-services.json des deux projets.
const OLD_BUCKET = process.env.OLD_BUCKET || "ubers-9fdd2.firebasestorage.app";
const NEW_BUCKET = process.env.NEW_BUCKET || "uberkms-b05fa.firebasestorage.app";

function loadKey(file) {
  const absolute = path.resolve(file);
  if (!fs.existsSync(absolute)) {
    console.error(`Clé de service introuvable : ${absolute}`);
    process.exit(1);
  }
  return require(absolute);
}

function copyFile(oldBucket, newBucket, file) {
  const destination = newBucket.file(file.name);
  return new Promise((resolve, reject) => {
    file
      .createReadStream()
      .on("error", reject)
      .pipe(
        destination.createWriteStream({
          metadata: {
            contentType: file.metadata.contentType,
            cacheControl: file.metadata.cacheControl,
            metadata: file.metadata.metadata,
          },
        })
      )
      .on("error", reject)
      .on("finish", resolve);
  });
}

async function main() {
  const oldApp = admin.initializeApp(
    { credential: admin.credential.cert(loadKey(OLD_KEY)) },
    "old"
  );
  const newApp = admin.initializeApp(
    { credential: admin.credential.cert(loadKey(NEW_KEY)) },
    "new"
  );

  const oldBucket = oldApp.storage().bucket(OLD_BUCKET);
  const newBucket = newApp.storage().bucket(NEW_BUCKET);

  console.log("=== Migration Storage ===");
  console.log(`  source      : gs://${OLD_BUCKET}`);
  console.log(`  destination : gs://${NEW_BUCKET}`);
  console.log("");

  const [files] = await oldBucket.getFiles({ autoPaginate: true });
  const realFiles = files.filter((file) => !file.name.endsWith("/"));
  console.log(`${realFiles.length} fichier(s) à copier`);
  console.log("");

  let copied = 0;
  for (const file of realFiles) {
    try {
      await copyFile(oldBucket, newBucket, file);
      copied += 1;
      console.log(`  [${copied}/${realFiles.length}] ${file.name}`);
    } catch (error) {
      console.error(`  ÉCHEC ${file.name} : ${error.message}`);
    }
  }

  console.log("");
  console.log(`Terminé : ${copied}/${realFiles.length} fichier(s) copié(s).`);
}

main()
  .then(() => process.exit(0))
  .catch((error) => {
    console.error("Échec de la migration :", error);
    process.exit(1);
  });
