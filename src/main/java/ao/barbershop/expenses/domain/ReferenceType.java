package ao.barbershop.expenses.domain;

/** Origem de um movimento de envelope. */
public enum ReferenceType {
    EXPENSE,
    CLOSING,
    ADJUSTMENT,
    LOAN,
    LOAN_REPAYMENT
}
