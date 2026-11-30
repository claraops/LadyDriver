// Adaptateur MTN MoMo (Cameroun).
//
// Deux produits distincts :
//  - Collections : encaissement (RequestToPay)
//  - Disbursements : reversement aux chauffeuses (Transfer)
//
// Variables d'environnement (Secret Manager) :
//   MTN_BASE_URL                        (defaut: https://sandbox.momodeveloper.mtn.com)
//   MTN_TARGET_ENVIRONMENT              (sandbox | mtncameroon)
//   MTN_COLLECTION_SUBSCRIPTION_KEY
//   MTN_DISBURSEMENT_SUBSCRIPTION_KEY
//   MTN_API_USER                        (UUID du compte API)
//   MTN_API_KEY
//
// Documentation de reference :
//   https://momodeveloper.mtn.com/  (Collections / Disbursements)

const crypto = require("crypto");

const BASE_URL = () => process.env.MTN_BASE_URL || "https://sandbox.momodeveloper.mtn.com";
const TARGET_ENV = () => process.env.MTN_TARGET_ENVIRONMENT || "sandbox";

function requireConfig(keys) {
  const missing = keys.filter((k) => !process.env[k]);
  if (missing.length > 0) {
    throw new Error(`MTN non configure : variables manquantes (${missing.join(", ")})`);
  }
}

function basicAuth() {
  const user = process.env.MTN_API_USER;
  const key = process.env.MTN_API_KEY;
  return "Basic " + Buffer.from(`${user}:${key}`).toString("base64");
}

async function getToken(product, subscriptionKey) {
  const res = await fetch(`${BASE_URL()}/${product}/token/`, {
    method: "POST",
    headers: {
      Authorization: basicAuth(),
      "Ocp-Apim-Subscription-Key": subscriptionKey,
    },
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok || !data.access_token) {
    throw new Error(`MTN ${product} token: ${res.status} ${JSON.stringify(data)}`);
  }
  return data.access_token;
}

class MtnMomoProvider {
  async collectPayment({ amount, phoneNumber, currency }) {
    requireConfig([
      "MTN_COLLECTION_SUBSCRIPTION_KEY",
      "MTN_API_USER",
      "MTN_API_KEY",
    ]);
    const subscriptionKey = process.env.MTN_COLLECTION_SUBSCRIPTION_KEY;
    const token = await getToken("collection", subscriptionKey);
    const reference = crypto.randomUUID();

    const res = await fetch(`${BASE_URL()}/collection/v1_0/requesttopay`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "X-Reference-Id": reference,
        "X-Target-Environment": TARGET_ENV(),
        "Ocp-Apim-Subscription-Key": subscriptionKey,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        amount: String(Math.round(amount)),
        currency: currency || "XAF",
        externalId: reference,
        payer: { partyIdType: "MSISDN", partyId: phoneNumber },
        payerMessage: "LadyDriver - course",
        payeeNote: "Paiement course LadyDriver",
      }),
    });

    if (res.status !== 202) {
      const body = await res.text();
      throw new Error(`MTN requesttopay: ${res.status} ${body}`);
    }
    return { providerReference: reference, status: "PENDING" };
  }

  async checkPayment(reference) {
    requireConfig(["MTN_COLLECTION_SUBSCRIPTION_KEY", "MTN_API_USER", "MTN_API_KEY"]);
    const subscriptionKey = process.env.MTN_COLLECTION_SUBSCRIPTION_KEY;
    const token = await getToken("collection", subscriptionKey);

    const res = await fetch(`${BASE_URL()}/collection/v1_0/requesttopay/${reference}`, {
      headers: {
        Authorization: `Bearer ${token}`,
        "X-Target-Environment": TARGET_ENV(),
        "Ocp-Apim-Subscription-Key": subscriptionKey,
      },
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      throw new Error(`MTN statut: ${res.status} ${JSON.stringify(data)}`);
    }
    return { status: mapMtnStatus(data.status), raw: data };
  }

  async payout({ amount, phoneNumber, currency }) {
    requireConfig([
      "MTN_DISBURSEMENT_SUBSCRIPTION_KEY",
      "MTN_API_USER",
      "MTN_API_KEY",
    ]);
    const subscriptionKey = process.env.MTN_DISBURSEMENT_SUBSCRIPTION_KEY;
    const token = await getToken("disbursement", subscriptionKey);
    const reference = crypto.randomUUID();

    const res = await fetch(`${BASE_URL()}/disbursement/v1_0/transfer`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "X-Reference-Id": reference,
        "X-Target-Environment": TARGET_ENV(),
        "Ocp-Apim-Subscription-Key": subscriptionKey,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        amount: String(Math.round(amount)),
        currency: currency || "XAF",
        externalId: reference,
        payee: { partyIdType: "MSISDN", partyId: phoneNumber },
        payerMessage: "Reversement LadyDriver",
        payeeNote: "Gains chauffeur LadyDriver",
      }),
    });

    if (res.status !== 202) {
      const body = await res.text();
      throw new Error(`MTN transfer: ${res.status} ${body}`);
    }
    return { providerReference: reference, status: "PROCESSING" };
  }

  async checkPayout(reference) {
    requireConfig(["MTN_DISBURSEMENT_SUBSCRIPTION_KEY", "MTN_API_USER", "MTN_API_KEY"]);
    const subscriptionKey = process.env.MTN_DISBURSEMENT_SUBSCRIPTION_KEY;
    const token = await getToken("disbursement", subscriptionKey);

    const res = await fetch(`${BASE_URL()}/disbursement/v1_0/transfer/${reference}`, {
      headers: {
        Authorization: `Bearer ${token}`,
        "X-Target-Environment": TARGET_ENV(),
        "Ocp-Apim-Subscription-Key": subscriptionKey,
      },
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      throw new Error(`MTN statut transfert: ${res.status} ${JSON.stringify(data)}`);
    }
    return { status: mapMtnStatus(data.status), raw: data };
  }
}

function mapMtnStatus(status) {
  switch (String(status || "").toUpperCase()) {
    case "SUCCESSFUL":
      return "SUCCESS";
    case "FAILED":
    case "REJECTED":
    case "TIMEOUT":
      return "FAILED";
    default:
      return "PENDING";
  }
}

module.exports = MtnMomoProvider;
