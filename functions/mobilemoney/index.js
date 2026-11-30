// Fabrique de fournisseurs : le reste du code ne connait que cette interface.
//
//   collectPayment({ paymentId, amount, phoneNumber, currency })
//   checkPayment(reference)
//   payout({ payoutId, amount, phoneNumber, currency })
//   checkPayout(reference)
//
// En mode "mock" (par defaut), aucun appel reseau n'est effectue.

const MockProvider = require("./mock");
const OrangeMoneyProvider = require("./orange");
const MtnMomoProvider = require("./mtn");
const { isMockMode } = require("./config");

function getProvider(operator) {
  const name = String(operator || "").toLowerCase();

  if (isMockMode()) {
    return new MockProvider(name || "mock");
  }

  switch (name) {
    case "orange":
      return new OrangeMoneyProvider();
    case "mtn":
      return new MtnMomoProvider();
    default:
      throw new Error(`Operateur non supporte : ${name}`);
  }
}

module.exports = { getProvider };
