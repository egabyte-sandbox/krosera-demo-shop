package com.krosera.demoshop.payment;

/** Splits a payment into equal installments (cents). */
final class InstallmentCalculator {

    private InstallmentCalculator() {
    }

    static int perInstallment(int amountCents, int installments) {
        return amountCents / installments;
    }
}
