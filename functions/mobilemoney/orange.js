// Adaptateur Orange Money Cameroun (offre Web Payment / marketplace).
//
// Variables d'environnement (Secret Manager) :
//   ORANGE_MONEY_CLIENT_ID
//   ORANGE_MONEY_CLIENT_SECRET
//   ORANGE_MONEY_MERCHANT_KEY
//   ORANGE_MONEY_TOKEN_URL    (defaut: https://api.orange.com/oauth/v3/token)
//   ORANGE_MONEY_BASE_URL     (defaut: https://api.orange.com/orange-money-webpay/cm/v1)
//   ORANGE_MONEY_PAYOUT_URL   (endpoint de decaissement fourni par Orange)
//   ORANGE_MONEY_NOTIF_URL    (URL publique de orangeWebhook)
//   ORANGE_MONEY_RETURN_URL   (retour navigateur, optionnel)
//
// Les noms de champs suivent l'API Web Payment Cameroun. Ils doivent etre
// revalides avec la documentation remise lors de l'ouverture du compte
// marchand : c'est le seul point a ajuster pour passer en production.

let cachedToken = null;
let cachedTokenExpiry = 0;

function requireConfig(keys) {
  const missing = keys.filter((k) => !process.env[k]);
  if (missing.length > 0) {
    throw new Error(`Orange Money non configure : variables manquantes (${missing.join(", ")})`);
  }
}

async function getToken() {
  requireConfig(["ORANGE_MONEY_CLIENT_ID", "ORANGE_MONEY_CLIENT_SECRET"]);
  const now = Date.now();
  if (cachedToken && now < cachedTokenExpiry) return cachedToken;

  const tokenUrl = process.env.ORANGE_MONEY_TOKEN_URL || "https://api.orange.com/oauth/v3/token";
  const basic = Buffer.from(
    `${process.env.ORANGE_MONEY_CLIENT_ID}:${process.env.ORANGE_MONEY_CLIENT_SECRET}`
  ).toString("base64");

  const res = await fetch(tokenUrl, {
    method: "POST",
    headers: {
      Authorization: `Basic ${basic}`,
      "Content-Type": "application/x-www-form-urlencoded",
    },
    body: "grant_type=client_credentials",
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok || !data.access_token) {
    throw new Error(`Orange token: ${res.status} ${JSON.stringify(data)}`);
  }
  cachedToken = data.access_token;
  cachedTokenExpiry = now + Math.max(60, (Number(data.expires_in) || 3600) - 60) * 1000;
  return cachedToken;
}

function baseUrl() {
  return process.env.ORANGE_MONEY_BASE_URL || "https://api.orange.com/orange-money-webpay/cm/v1";
}

class OrangeMoneyProvider {
  async collectPayment({ paymentId, amount, currency }) {
    requireConfig(["ORANGE_MONEY_MERCHANT_KEY"]);
    const token = await getToken();

    const res = await fetch(`${baseUrl()}/webpayment`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        merchant_key: process.env.ORANGE_MONEY_MERCHANT_KEY,
        currency: currency || "XAF",
        order_id: paymentId,
        amount: Math.round(amount),
        return_url: process.env.ORANGE_MONEY_RETURN_URL || "",
        cancel_url: process.env.ORANGE_MONEY_RETURN_URL || "",
        notif_url: process.env.ORANGE_MONEY_NOTIF_URL || "",
        lang: "fr",
        reference: `LADYDRIVER-${paymentId}`,
      }),
    });

    const data = await res.json().catch(() => ({}));
    if (!res.ok || !data.pay_token) {
      throw new Error(`Orange webpayment: ${res.status} ${JSON.stringify(data)}`);
    }
    return {
      providerReference: `${paymentId}|${Math.round(amount)}|${data.pay_token}`,
      status: "PENDING",
      paymentUrl: data.payment_url || "",
      raw: data,
    };
  }

  async checkPayment(reference) {
    const token = await getToken();
    const [orderId, amountStr, payToken] = String(reference || "").split("|");
    const res = await fetch(`${baseUrl()}/transactionstatus`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        order_id: orderId || "",
        amount: Number(amountStr || 0),
        pay_token: payToken || reference,
      }),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      throw new Error(`Orange statut: ${res.status} ${JSON.stringify(data)}`);
    }
    return { status: mapOrangeStatus(data.status), raw: data };
  }

  async payout({ amount, phoneNumber, currency }) {
    requireConfig(["ORANGE_MONEY_PAYOUT_URL"]);
    const token = await getToken();
    const res = await fetch(process.env.ORANGE_MONEY_PAYOUT_URL, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        amount: Math.round(amount),
        currency: currency || "XAF",
        subscriber_msisdn: phoneNumber,
        reference: `LADYDRIVER-PAYOUT-${Date.now()}`,
      }),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      throw new Error(`Orange payout: ${res.status} ${JSON.stringify(data)}`);
    }
    return {
      providerReference: data.txnid || data.transaction_id || data.reference || "",
      status: "PROCESSING",
      raw: data,
    };
  }

  async checkPayout(reference) {
    return { status: "PENDING", reference };
  }
}

function mapOrangeStatus(status) {
  switch (String(status || "").toUpperCase()) {
    case "SUCCESS":
    case "SUCCESSFUL":
      return "SUCCESS";
    case "FAILED":
    case "CANCELLED":
    case "EXPIRED":
      return "FAILED";
    default:
      return "PENDING";
  }
}

module.exports = OrangeMoneyProvider;
