# Bascule de l'app vers `uberkms-b05fa` (sans migration de données)

## État des lieux

| Élément | Statut |
|---|---|
| `ubers-9fdd2` (ancien backend) | ❌ Compte Google perdu/piraté → **données définitivement inaccessibles** |
| `uberkms-b05fa` (nouveau compte, accessible) | ✅ **Nouveau backend de l'application** |
| `google-services.json` fourni | ⚠️ Package `com.company.ladydriver` ≠ app `com.kbs.saferide` |
| Clé Maps | ⚠️ Rattachée à l'ancien compte perdu → **à recréer** (voir §6) |

> On repart d'une base neuve. Aucune donnée de l'ancien projet ne peut être
> récupérée : le compte Google qui l'héberge n'est plus accessible.
> `migration/` ne sert donc plus (il est conservé pour mémoire).

---

## 1. Renommer le projet (optionnel)

Console Firebase → `uberkms-b05fa` → ⚙️ **Paramètres du projet** → champ **Nom du projet** → « Cfred » → Enregistrer.

- Le **nom d'affichage** change. C'est ce que tu vois dans la console.
- L'**ID** reste `uberkms-b05fa` (immuable). Ce n'est pas un problème : l'app ne s'en sert pas directement.

---

## 2. Ajouter la bonne application Android (obligatoire)

Le fichier actuel déclare `com.company.ladydriver` ; l'app est `com.kbs.saferide`.
Le build échouerait.

1. Console → `uberkms-b05fa` → ⚙️ **Paramètres du projet** → *Vos applications*
2. **Ajouter une application** → **Android**
3. Nom du package : `com.kbs.saferide`
4. (Surnom facultatif : `LadyDriver`)
5. **Enregistrer l'application** → **Télécharger google-services.json**
6. Remplacer `F:\LadyDriver\app\google-services.json` par ce fichier

Aucun changement de code. Le `project_number` (FCM), l'API key et le bucket
pointent alors tous vers `uberkms-b05fa`.

---

## 3. Activer les services dans `uberkms-b05fa`

- **Authentication** → *Sign-in method* → activer **E-mail/Mot de passe**
- **Firestore Database** → *Créer une base* → mode **production** → région `europe-west1`
- **Storage** → *Commencer* (crée le bucket `uberkms-b05fa.firebasestorage.app`)
- **Functions** → nécessite le plan **Blaze** (facturation déjà active selon toi)

---

## 4. Déployer règles + index

Depuis `F:\LadyDriver\` (`.firebaserc` pointe déjà sur `uberkms-b05fa`) :

```powershell
firebase deploy --only firestore:rules,firestore:indexes
```

✅ **Déjà fait** : `firestore.rules` + les 7 index composites sont déployés sur
la base `(default)` de `uberkms-b05fa`.

✅ **Storage déjà initialisé** : bucket `uberkms-b05fa.firebasestorage.app`
(région `US-WEST1`), règles `storage.rules` déployées, upload/download testés.

Pour rejouer le déploiement des règles Storage :

```powershell
firebase deploy --only storage
```

---

## 5. Cloud Functions + paiement Mobile Money

Stripe a été **entièrement retiré** (code, dépendance Gradle, backend). Le
paiement passe par une couche générique Orange Money / MTN MoMo, avec un mode
simulation utilisable sans contrat opérateur.

### 5.1 Architecture

| Couche | Rôle |
|---|---|
| App Android (`PaymentActivity`, `PayoutDialog`) | Initie la demande, écoute le statut. **N'écrit jamais** un montant ni un statut. |
| `functions/index.js` | Endpoints HTTPS, recalcul serveur des montants, grand livre, webhooks. |
| `functions/mobilemoney/` | `config.js`, `index.js` (fabrique), `mock.js`, `orange.js`, `mtn.js`. |
| Firestore | `payments` (lecture seule client), `payouts`, `ledgerEntries`, `driverBalances`, `webhookEvents` : écriture serveur uniquement. |

Endpoints déployés (région `us-central1`) :

- `createMobileMoneyPayment` — crée/reprend le paiement d'une course
- `checkPaymentStatus` — interroge l'opérateur (polling app toutes les 3 s)
- `confirmCashPayment` — confirmation des espèces **par la chauffeuse**
- `requestDriverPayout` — demande de reversement (solde vérifié côté serveur)
- `checkPayoutStatus` — suivi d'un reversement
- `orangeWebhook` / `mtnWebhook` — notifications opérateurs (idempotentes)

### 5.2 Mode simulation (par défaut)

Sans variable `MOBILE_MONEY_MODE`, le backend utilise `MockProvider` :
`PENDING` pendant 4 s puis `SUCCESS`, reversement immédiat. Aucun appel réseau.
Tout le parcours (paiement → confirmation → crédit du solde → retrait) est donc
testable dès maintenant.

### 5.3 Passage en production

```powershell
# Mode réel
firebase functions:secrets:set MOBILE_MONEY_MODE            # valeur : real
firebase functions:secrets:set MOBILE_MONEY_WEBHOOK_SECRET  # secret partagé webhook

# Orange Money Cameroun
firebase functions:secrets:set ORANGE_MONEY_CLIENT_ID
firebase functions:secrets:set ORANGE_MONEY_CLIENT_SECRET
firebase functions:secrets:set ORANGE_MONEY_MERCHANT_KEY
firebase functions:secrets:set ORANGE_MONEY_NOTIF_URL       # https://us-central1-uberkms-b05fa.cloudfunctions.net/orangeWebhook
firebase functions:secrets:set ORANGE_MONEY_PAYOUT_URL

# MTN MoMo (Collections + Disbursements)
firebase functions:secrets:set MTN_COLLECTION_SUBSCRIPTION_KEY
firebase functions:secrets:set MTN_DISBURSEMENT_SUBSCRIPTION_KEY
firebase functions:secrets:set MTN_API_USER
firebase functions:secrets:set MTN_API_KEY
firebase functions:secrets:set MTN_TARGET_ENVIRONMENT       # sandbox | mtncameroon

firebase deploy --only functions,firestore:rules,firestore:indexes
```

> **Ne jamais** coller une clé secrète dans un fichier du projet : `secrets:set`
> la stocke dans Google Secret Manager. Les clés restent côté Cloud Functions.

### 5.4 Règles de sécurité financières

- `payments` : lecture par le passager / la chauffeuse / l'admin, **écriture
  interdite au client** (`allow write: if false`).
- `payouts`, `ledgerEntries`, `driverBalances`, `webhookEvents` : écriture
  serveur uniquement.
- `drivers` : le chauffeur ne peut pas modifier `argentDisponible` /
  `argentGagne` (seul le backend crédite, via `driverBalances` + `ledgerEntries`).
- Idempotence : chaque mouvement du grand livre a une clé stable
  (`<paymentId>_sale`, `_commission`, `_driver`) ; les webhooks sont dédupliqués
  dans `webhookEvents`.

### 5.5 Tarifs et devise

Devise **XAF (FCFA)**, montants entiers, dans `Constants.kt` :

- prise en charge `500 FCFA`
- `250 FCFA / km`, `50 FCFA / min`
- commission plateforme `20 %`
- course minimum `500 FCFA`, retrait minimum `1 000 FCFA`

> Aucun secret Stripe à créer : `STRIPE_SECRET_KEY` et `STRIPE_WEBHOOK_SECRET`
> ne sont plus utilisés.

### 5.6 Déploiement et test bout-en-bout (vérifiés le 12/11/2026)

**Fonctions déployées** (région `us-central1`, runtime **Node.js 22**) :

| Fonction | État |
|---|---|
| `createMobileMoneyPayment` | ✅ déployée |
| `checkPaymentStatus` | ✅ déployée |
| `confirmCashPayment` | ✅ déployée |
| `requestDriverPayout` | ✅ déployée |
| `checkPayoutStatus` | ✅ déployée |
| `orangeWebhook` / `mtnWebhook` | ✅ déployées |
| `scheduledRideReminders` / `sendFcmNotification` | ✅ déployées (héritées) |

Politique de nettoyage des images configurée (`firebase functions:artifacts:setpolicy`,
3 jours) : plus d'avertissement au déploiement.

**Test E2E réel exécuté en mode mock** (comptes + données de test supprimés après
le test) :

1. Paiement Orange Money 2 500 FCFA → `en_cours` → `reussi`.
2. Montants recalculés serveur : commission 500 FCFA, part chauffeuse 2 000 FCFA.
3. Grand livre : `_sale` (2 500), `_commission` (500), `_driver` (2 000).
4. Solde chauffeuse crédité à 2 000 FCFA (`driverBalances` + `drivers`).
5. Retrait 1 000 FCFA → `reussi`, solde débité à 1 000 FCFA ; retrait < 1 000 refusé (400).
6. Paiement espèces 1 500 FCFA → confirmation par la chauffeuse → `reussi`,
   solde 2 200 FCFA ; double confirmation sans double crédit.
7. Sécurité : sans jeton → 401 ; course d'autrui → 403 ; écriture client d'un
   paiement → 403 (règles Firestore).

> ⚠️ La fenêtre du mode mock est de **4 secondes** : lors d'un cold start, le
> premier `checkPaymentStatus` peut déjà renvoyer `reussi`. L'app gère les deux
> cas (elle écoute Firestore + polling toutes les 3 s).

> ℹ️ `firebase-functions` reste en `4.9.0` (compatible Node 22, simple
> avertissement CLI). La montée en `>=5.1.0` est optionnelle et introduit des
> changements d'API : à planifier séparément, pas nécessaire au fonctionnement.

---

## 6. Google Maps — nouvelle clé obligatoire

L'ancienne clé (`AIzaSyCDu3UsiegDKI9KrBjfCp6O4AAprHLnYFg`) appartient au compte
Google perdu : tu ne peux plus la gérer, la restreindre ni la révoquer, et elle
peut cesser de fonctionner à tout moment. On en crée donc une **nouvelle** dans
le projet Google Cloud de `uberkms-b05fa`.

### 6.1 État : clés déjà créées ✅

Les APIs **Maps SDK for Android**, **Geocoding API** et **Routes API** sont
activées sur `uberkms-b05fa`. Deux clés ont été créées avec les bonnes
restrictions :

| Clé | Nom dans la console | Restrictions | Utilisée dans |
|---|---|---|---|
| **A** | `LadyDriver - Android Maps SDK` | Maps SDK for Android + apps Android `com.kbs.saferide` (SHA-1 debug `69:C9:99:...:FD:09` et release `64:7B:45:...:74:B3`) | `strings.xml` → `maps_api_key` et `Constants.MAPS_API_KEY` |
| **B** | `LadyDriver - Web Services` | Geocoding API + Routes API, aucune restriction d'application | `Constants.MAPS_WEB_API_KEY` |

La clé B a été **testée avec succès** (géocodage + itinéraire Paris → Lyon).

> ⚠️ Les clés générées automatiquement par Firebase (celles du
> `google-services.json`) sont restreintes aux APIs Firebase : elles ne
> fonctionnent **pas** pour Maps. C'est normal, ne les utilise pas pour Maps.

### 6.2 Pourquoi deux clés ?

Une clé restreinte « Applications Android + SHA-1 » fonctionne **uniquement**
pour le SDK Maps. Les appels HTTP (géocodage / itinéraires) n'envoient pas la
signature de l'app : avec cette restriction, ils seraient refusés. D'où :

- **Clé A** : affichage de la carte (SDK), protégée par package + SHA-1.
- **Clé B** : web services, protégée par API uniquement.

### 6.3 Si tu dois recréer les clés plus tard

1. **APIs et services → Identifiants → Créer des identifiants → Clé API**
2. **Clé A** : restrictions *Applications Android* (`com.kbs.saferide` + SHA-1
   debug et release) + APIs *Maps SDK for Android*.
3. **Clé B** : *Aucune* restriction d'application + APIs *Geocoding API* et
   *Routes API*.
4. Renseigner les 3 emplacements du tableau ci-dessus.
5. Attendre 2 à 5 minutes (propagation Google).

Erreur typique si le SHA-1 ou le package ne correspond pas :
`API key not valid` / `Requests from this Android app are blocked`.

---

## 7. Compiler et installer

```powershell
# Émulateur éteint (7 Go de RAM)
.\gradlew assembleDebug
```

✅ **Build vérifié** : `BUILD SUCCESSFUL` avec le nouveau `google-services.json`
(projet `uberkms-b05fa`, package `com.kbs.saferide`).

APK : `app\build\outputs\apk\debug\app-debug.apk`

---

## 8. Recréer les données minimales (base vide)

Les comptes seront recréés (choix validé). Pour que l'app soit utilisable :

1. **Créer un compte passager** via l'écran d'inscription.
2. **Créer un compte chauffeur** (bascule « Chauffeur » à l'inscription) :
   cela crée automatiquement `drivers/{uid}` avec `statutProfil = "en_attente"`.
3. **Promouvoir un admin** (accès au dashboard admin) :
   Firestore → `users` → ton document → champ `role` = `admin`.
4. **Valider le chauffeur** :
   Firestore → `drivers/{uid}` → `statutProfil` = `valide`, `documentsValides` = `true`.
   (Sans ça, les règles Firestore lui refusent l'accès aux courses.)
5. Le compteur de courses `counters/rides` se crée tout seul à la première course.

---

## 9. Ouvrir les comptes marchands Orange Money / MTN MoMo (Cameroun)

À faire **avant** de passer `MOBILE_MONEY_MODE=real`. Les exigences exactes
varient selon l'opérateur et l'agrégateur : cette liste est la base à préparer,
à confirmer auprès du chargé de compte.

### 9.1 Documents entreprise (les deux opérateurs)

- [ ] RCCM (registre du commerce) récent
- [ ] NIU (numéro d'identifiant unique) / carte de contribuable
- [ ] Patente / attestation de non-redevance
- [ ] Statuts de la société + PV de nomination du représentant légal
- [ ] Pièce d'identité du représentant légal (CNI/passeport)
- [ ] Justificatif de domicile professionnel
- [ ] Compte bancaire professionnel au nom de la société (RIB / relevé)
- [ ] Liste des bénéficiaires effectifs (> 25 %) + pièces d'identité
- [ ] Politique LBC/FT (lutte anti-blanchiment) et origine des fonds

### 9.2 Dossier spécifique Orange Money

- [ ] Formulaire « compte marchand Orange Money » (Web Payment / Marketplace)
- [ ] Contrat marchand + conditions tarifaires signés
- [ ] Contrat de **reversement** (décaissement vers les chauffeuses)
- [ ] Identifiants API : `client_id`, `client_secret`, `merchant_key`
- [ ] URL de notification (`orangeWebhook`) et URL de retour
- [ ] Accès sandbox pour valider les appels avant mise en production

### 9.3 Dossier spécifique MTN MoMo

- [ ] Compte développeur `momodeveloper.mtn.com`
- [ ] Souscription aux produits **Collections** (encaissement) et
      **Disbursements** (reversement)
- [ ] Clés : `subscription_key` (Collections + Disbursements), `api_user`, `api_key`
- [ ] `target_environment` : `sandbox` puis `mtncameroon`
- [ ] Contrat marchand + validation KYC MTN
- [ ] Autorisation d'effectuer des transferts sortants (disbursement)

### 9.4 Point juridique CEMAC / BEAC

Si l'application **encaisse pour le compte des chauffeuses puis leur reverse**,
elle peut être assimilée à un service de paiement / établissement de monnaie
électronique, activité réglementée par la BEAC. Deux options :

1. **Recommandé** : passer par un **agrégateur agréé** (CinetPay, Campay,
   Flutterwave, Notch Pay…) qui porte l'agrément et expose une API unique
   Orange + MTN. Le backend reste identique : il suffit d'ajouter un adaptateur.
2. **En direct** : obtenir l'autorisation BEAC / convention avec chaque
   opérateur — délai et dossier plus lourds.

> Tant que ce point n'est pas tranché, rester en mode `mock` : aucun flux
> d'argent réel, donc aucune obligation de licence.

---

## Checklist finale

- [x] `google-services.json` = package `com.kbs.saferide`, projet `uberkms-b05fa`
- [x] Auth e-mail/mot de passe activé
- [x] Firestore + Storage créés
- [x] Règles + index déployés
- [x] Functions déployées (mode `mock` par défaut, aucun secret requis)
- [x] Règles + index financiers déployés
- [ ] Clé Maps fonctionnelle sur un appareil (carte + itinéraire) — clé B testée par API ; rendu carte à vérifier sur téléphone
- [x] Build OK (`BUILD SUCCESSFUL`, APK généré)
- [ ] Connexion/inscription testées sur un appareil
- [ ] `role = admin` sur ton compte → dashboard admin accessible
- [ ] `statutProfil = valide` sur le chauffeur → courses visibles
- [x] Paiement Orange Money simulé testé (attente → réussi, solde crédité)
- [x] Reversement chauffeur simulé testé (minimum 1 000 FCFA)
- [x] Confirmation espèces testée côté chauffeuse
- [ ] Secrets Orange / MTN créés **au moment** de l'ouverture des comptes marchands

---

## Ce qui a changé dans le code

- `google-services.json` remplacé (projet `uberkms-b05fa`, package `com.kbs.saferide`).
- `Constants.kt` : devise XAF, tarifs, endpoints Mobile Money, `formatAmount`.
- `PaymentActivity`, `PaymentSuccessActivity`, `PayoutDialog` : Orange / MTN / espèces.
- `FirebaseRepository` : `observePayment`, `getDriverBalance`, `getPendingCashPayments`,
  `completeRide` ne crédite plus les gains (c'est le serveur qui le fait).
- `StripePaymentManager` supprimé, dépendance Stripe retirée, OkHttp ajouté.
- `functions/` : backend Mobile Money + mode simulation.
- `firestore.rules` / `firestore.indexes.json` : collections financières protégées.
- `strings.xml` : clé Maps Android (clé A).
