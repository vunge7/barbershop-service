package ao.barbershop.expenses;

/**
 * Envelopes com saldo: o fecho do mês credita-os e cada despesa paga debita o envelope indicado.
 * O dos salários só paga os salários do mês (debitados pelo fecho), nunca despesas nem empréstimos.
 */
public enum Envelope {
    EXPENSES,
    RENT,
    SALARIES
}
