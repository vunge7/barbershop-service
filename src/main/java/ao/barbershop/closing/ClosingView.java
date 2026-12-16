package ao.barbershop.closing;

import ao.barbershop.closing.domain.ClosingStatus;
import ao.barbershop.closing.domain.SplitDestination;
import ao.barbershop.expenses.EnvelopeBalance;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/**
 * Fecho de um mês. Se ainda não foi calculado, é uma pré-visualização (provisional = true, sem id nem estado).
 *
 * @param lines    divisão da receita (a soma dos valores brutos é a receita)
 * @param salaries salário de cada profissional assalariado, pago pelo envelope dos salários
 */
public record ClosingView(UUID id, YearMonth period, ClosingStatus status, boolean provisional, BigDecimal revenue,
                          Instant calculatedAt, Instant submittedAt, Instant closedAt, List<LineView> lines,
                          List<LineView> salaries, List<ApprovalView> approvals, List<PartnerRef> pendingApprovals,
                          List<EnvelopeBalance> envelopes, List<String> alerts) {

    public record LineView(UUID id, SplitDestination destination, UUID partnerId, UUID professionalId, String name,
                           BigDecimal baseAmount, BigDecimal percentage, BigDecimal grossAmount, BigDecimal advances,
                           BigDecimal netAmount, Instant paidAt) {
    }

    public record ApprovalView(UUID partnerId, String name, Instant approvedAt) {
    }

    public record PartnerRef(UUID partnerId, String name) {
    }
}
