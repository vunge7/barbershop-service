package ao.barbershop.reports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Saldo em caixa acumulado desde o início até ao fim do mês: o dinheiro que devia existir e de quem é.
 * cash = revenue - expenses - advances - paidToPeople + loans - loanRepayments = envelopes + owedToPeople
 * (os empréstimos entram nos envelopes e os reembolsos saem deles, por isso a igualdade mantém-se).
 *
 * @param revenue      receita dos atendimentos COMPLETED
 * @param expenses     despesas pagas
 * @param advances     adiantamentos a sócios e profissionais
 * @param paidToPeople linhas do fecho de sócios e profissionais marcadas como pagas (valor líquido)
 * @param loans          empréstimos recebidos para reforço do caixa
 * @param loanRepayments reembolsos desses empréstimos
 * @param loansOutstanding ainda em dívida nos empréstimos (loans - loanRepayments)
 * @param envelopes    soma dos saldos dos envelopes (despesas, renda e salários)
 * @param owedToPeople ainda por pagar a sócios e profissionais (os salários do mês já saíram do envelope)
 */
public record CashReport(YearMonth period, LocalDate asOf, BigDecimal revenue, BigDecimal expenses,
                         BigDecimal advances, BigDecimal paidToPeople, BigDecimal loans,
                         BigDecimal loanRepayments, BigDecimal loansOutstanding, BigDecimal cash,
                         BigDecimal envelopes, BigDecimal owedToPeople) {
}
