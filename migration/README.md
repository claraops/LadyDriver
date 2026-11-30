# Migration Firebase — `ubers-9fdd2` → `uberkms-b05fa`

> ⚠️ **Ce guide ne s'applique que si tu as encore accès à `ubers-9fdd2`.**
> Si tu n'y as plus accès, les données ne sont pas récupérables : suis
> `../BASCULE-UBERKMS.md` (bascule vers `uberkms-b05fa` sans migration).

Objectif : basculer l'application sur le nouveau projet Firebase **sans toucher au code métier**,
et récupérer les données existantes (Firestore + Storage + comptes Auth).

| | Ancien | Nouveau |
|---|---|---|
| Projet | `ubers-9fdd2` | `uberkms-b05fa` |
| Numéro | 807642052487 | 955333116778 |
| Bucket | `ubers-9fdd2.firebasestorage.app` | `uberkms-b05fa.firebasestorage.app` |
| Package app | `com.kbs.saferide` | ⚠️ voir étape 1 |

> `.firebaserc` pointe déjà sur `uberkms-b05fa`. Toutes les commandes `firebase`
> ci-dessous visent donc le nouveau projet.

---

## 0. Prérequis

- Node.js 18+
- Firebase CLI : `npm i -g firebase-tools`
- Plan **Blaze** sur `uberkms-b05fa` (Firestore + Storage + Functions)
- Dans la console du **nouveau** projet, activer :
  - **Authentication** → Sign-in method → **E-mail/Mot de passe**
  - **Firestore Database** → créer la base (mode production, région `europe-west1` de préférence)
  - **Storage** → commencer (crée le bucket)
  - **Functions** → l'activation se fait au premier déploiement

---

## 1. ⚠️ google-services.json : le package ne correspond pas

Le fichier fourni (`google-services (3).json`) déclare l'app Android :

```
package_name = "com.company.ladydriver"
```

Or l'application est :

```
applicationId = "com.kbs.saferide"
```

Le plugin Google Services **fait échouer le build** dans ce cas.

### Option A — recommandée : ajouter la bonne app Android

1. Console Firebase → `uberkms-b05fa` → **Paramètres du projet** → *Vos applications*
2. **Ajouter une application** → Android
3. Nom du package : `com.kbs.saferide`
4. Télécharger le `google-services.json` généré
5. Le placer dans `app/google-services.json` (remplacer l'ancien)

Aucun changement de code, aucune réinstallation d'identité d'app.

### Option B — changer l'identité de l'app (déconseillé)

Modifier `applicationId` en `com.company.ladydriver` dans `app/build.gradle.kts`.
Conséquences : nouvelle app sur le téléphone, autre identité Play Store, anciennes
installations non mises à jour. À ne faire que si tu veux vraiment renommer l'app.

---

## 2. Migrer Firestore + Storage

### 2.1 Clés de service (à garder en local, jamais commitées)

Pour **chaque** projet (ancien et nouveau) :

1. Console Firebase → **Paramètres du projet** → **Comptes de service**
2. **Générer une nouvelle clé privée** → télécharger le JSON
3. Placer :
   - ancien projet → `migration/keys/old.json`
   - nouveau projet → `migration/keys/new.json`

`/migration/keys/` est déjà dans `.gitignore`.

### 2.2 Lancer la migration

```powershell
cd F:\LadyDriver\migration
npm install
node migrate-firestore.js
node migrate-storage.js
```

Ce que fait le script Firestore :

- copie toutes les collections **et sous-collections** (ex. `users/{uid}/favorite_addresses`)
  en conservant les **mêmes IDs de documents** ;
- conserve les `Timestamp` et `GeoPoint` tels quels ;
- **ignore** la collection `notifications` (sinon les Cloud Functions
  rejoueraient d'anciens push) ;
- remet `fcmToken` à vide sur les utilisateurs (les tokens de l'ancien projet
  sont invalides dans le nouveau — l'app les ré-enregistre automatiquement).

Ce que fait le script Storage :

- copie tous les fichiers (documents chauffeurs, avatars…) en conservant les
  chemins (`documents/...`, `avatars/...`).

> Les règles Firestore ne sont **pas** nécessaires pour la migration : les
> scripts utilisent les clés de service (accès admin).

---

## 3. Migrer les comptes utilisateurs (Auth)

Les comptes ne sont **pas** dans Firestore : il faut les exporter/importer.

```powershell
# Export de l'ancien projet
firebase auth:export auth-old.json --project ubers-9fdd2 --format=json

# Import dans le nouveau
firebase auth:import auth-old.json --project uberkms-b05fa
```

Si la CLI réclame les paramètres de hash (mots de passe), ils figurent dans
l'en-tête du fichier exporté (`hashAlgorithm`, `hashKey`, `saltSeparator`) :

```powershell
firebase auth:import auth-old.json --project uberkms-b05fa `
  --hash-algo=SCRYPT --hash-key=<hashKey> --salt-separator=<saltSeparator> `
  --rounds=8 --mem-cost=14
```

Si les hashes ne peuvent pas être repris, les utilisateurs devront utiliser
« Mot de passe oublié » (l'app le gère déjà). Les profils Firestore, eux, sont
bien conservés.

---

## 4. Déployer règles + index

Depuis `F:\LadyDriver\` :

```powershell
firebase deploy --only firestore:rules,firestore:indexes,storage
```

`firestore.indexes.json` a été ajouté au projet : il contient les 7 index
composites nécessaires aux requêtes existantes (historique passager/chauffeur,
avis, documents, paiements, paie). Sans eux, ces écrans afficheraient
« index requis ».

---

## 5. Cloud Functions + Stripe

```powershell
firebase functions:secrets:set STRIPE_SECRET_KEY
firebase functions:secrets:set STRIPE_WEBHOOK_SECRET
firebase deploy --only functions
```

Puis :

1. Dans Stripe → **Developers > Webhooks**, créer un **nouvel** endpoint vers
   `https://<REGION>-uberkms-b05fa.cloudfunctions.net/stripeWebhook`
   (événements `payment_intent.succeeded` + `payment_intent.payment_failed`).
2. Renseigner `STRIPE_WEBHOOK_SECRET` avec le nouveau `whsec_...`.
3. Mettre à jour `Constants.kt` :
   - `STRIPE_PUBLISHABLE_KEY` = `pk_test_...`
   - `STRIPE_BACKEND_URL` = `https://<REGION>-uberkms-b05fa.cloudfunctions.net/createPaymentIntent`

> Le compte Stripe reste le même ; seule l'URL du backend change.

---

## 6. Clé Google Maps — ne pas la remplacer par celle du nouveau projet

L'app utilise :

- `app/src/main/res/values/strings.xml` → `maps_api_key`
- `Constants.MAPS_API_KEY`

avec la clé **`AIzaSyCDu3UsiegDKI9KrBjfCp6O4AAprHLnYFg`** (ancien projet Google Cloud).

**Garde-la telle quelle** : la clé Maps est indépendante du projet Firebase.
La clé auto-générée du nouveau `google-services.json`
(`AIzaSyDSnHiVYyC2glGdwufpVc0PpcEUVlKa5dw`) n'a **pas** les APIs Maps activées :
si tu la mets, la carte et le calcul d'itinéraire cesseront de fonctionner.

Si tu veux plus tard utiliser la nouvelle clé, il faudra d'abord activer dans
le nouveau projet Google Cloud : **Maps SDK for Android**, **Geocoding API**,
**Routes API**, **Directions API**, puis mettre à jour les deux emplacements.

---

## 7. Build + vérifications

```powershell
# Émulateur éteint
.\gradlew assembleDebug
```

Checklist après installation :

- [ ] Connexion / inscription (Auth du nouveau projet)
- [ ] Données visibles : utilisateurs, chauffeurs, courses, paiements, avis
- [ ] Documents chauffeurs : images toujours accessibles (Storage)
- [ ] Historique passager/chauffeur (index Firestore)
- [ ] Notation d'une course (avis + commentaire)
- [ ] Carte + itinéraire (clé Maps conservée)
- [ ] Paiement carte Stripe (PaymentSheet + webhook)
- [ ] Notifications push (le token se ré-enregistre tout seul)

---

## Ce qui ne change PAS

- Aucun identifiant de vue, aucune activité, aucun adapter, aucun modèle.
- Aucune règle métier, aucun flux, aucune validation.
- Les règles Firestore/Storage et la structure des collections restent identiques.
- Seuls fichiers modifiés : `app/google-services.json` (à remplacer), `.firebaserc`
  (déjà fait), `firebase.json` (ajout des index), `firestore.indexes.json` (nouveau),
  `migration/*` (outils), et `Constants.kt` (clés Stripe uniquement).
