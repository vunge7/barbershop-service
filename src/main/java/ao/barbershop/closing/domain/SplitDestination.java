package ao.barbershop.closing.domain;

/** Destino de uma parte da receita do mês. */
public enum SplitDestination {
    PROFESSIONALS,
    /** Profissionais com salário mensal fixo: a parte deles na divisão e, por pessoa, o salário a pagar. */
    SALARIES,
    PARTNER,
    EXPENSES,
    RENT
}
