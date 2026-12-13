package ao.barbershop.reports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Saldo em caixa acumulado desde o início até ao fim do mês: o dinheiro que devia existir e de quem é.
 * cash = revenue - expenses - advances - paidToPeople = envelopes + owedToPeople.
 *
 * @param revenue      receita dos atendimentos COMPLETED
 * @param expenses     despesas pagas
 * @param advances     adiantamentos a sócios e profissionais
 * @param paidToPeople linhas do fecho de sócios e profissionais marcadas como pagas (valor líquido)
 * @param envelopes    soma dos saldos dos envelopes (despesas e renda)
 * @param owedToPeople ainda por pagar a sócios e profissionais
 */
public record CashReport(YearMonth period, LocalDate asOf, BigDecimal revenue, BigDecimal expenses,
                         BigDecimal advances, BigDecimal paidToPeople, BigDecimal cash, BigDecimal envelopes,
                         BigDecimal owedToPeople) {
}
