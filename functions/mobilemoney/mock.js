// Fournisseur simulé : permet de tester tout le parcours (initiation, polling,
// webhook, grand livre, reversement) sans contrat opérateur.
//
// La référence encode l'horodatage de création : checkPayment renvoie PENDING
// pendant 4 secondes puis SUCCESS, ce qui reproduit une validation téléphone.

class MockProvider {
  constructor(operator = "mock") {
    this.operator = operator;
  }

  async collectPayment({ paymentId }) {
    const reference = `MOCK-${this.operator.toUpperCase()}-${paymentId}-${Date.now()}`;
    return { providerReference: reference, status: "PENDING" };
  }

  async checkPayment(reference) {
    const parts = String(reference || "").split("-");
    const createdAt = Number(parts[parts.length - 1]);
    if (Number.isFinite(createdAt) && Date.now() - createdAt < 4000) {
      return { status: "PENDING" };
    }
    return { status: "SUCCESS" };
  }

  async payout({ payoutId }) {
    return {
      providerReference: `MOCK-PAYOUT-${payoutId}-${Date.now()}`,
      status: "SUCCESS",
    };
  }

  async checkPayout() {
    return { status: "SUCCESS" };
  }
}

module.exports = MockProvider;
