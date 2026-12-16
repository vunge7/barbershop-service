package ao.barbershop.expenses.domain;

/** Origem de um movimento de envelope. */
public enum ReferenceType {
    EXPENSE,
    CLOSING,
    /** Salários do mês, debitados pelo fecho no envelope dos salários. */
    SALARY,
    ADJUSTMENT,
    LOAN,
    LOAN_REPAYMENT
}
