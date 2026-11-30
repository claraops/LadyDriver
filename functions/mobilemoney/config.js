// Configuration commune de la couche Mobile Money.
//
// En production, les secrets opérateurs sont fournis par Secret Manager
// (firebase functions:secrets:set ...). Tant qu'aucun contrat marchand n'est
// disponible, MOBILE_MONEY_MODE reste sur "mock" : tout le parcours est
// testable sans appel réel à Orange ou MTN.

const CURRENCY = "XAF";
const COMMISSION_RATE = 0.20;        // 20 % pour la plateforme
const MIN_PAYOUT_XAF = 1000;         // retrait minimum
const PAYMENT_TTL_MS = 10 * 60 * 1000; // 10 minutes

const mode = () => (process.env.MOBILE_MONEY_MODE || "mock").toLowerCase();

const isMockMode = () => mode() !== "real";

module.exports = {
  CURRENCY,
  COMMISSION_RATE,
  MIN_PAYOUT_XAF,
  PAYMENT_TTL_MS,
  mode,
  isMockMode,
};
