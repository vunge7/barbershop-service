package ao.barbershop.closing;

import ao.barbershop.closing.ClosingView.ApprovalView;
import ao.barbershop.closing.ClosingView.LineView;
import ao.barbershop.closing.ClosingView.PartnerRef;
import ao.barbershop.closing.domain.ClosingLine;
import ao.barbershop.closing.domain.ClosingStatus;
import ao.barbershop.closing.domain.MonthlyClosing;
import ao.barbershop.closing.domain.SplitCalculator;
import ao.barbershop.closing.domain.SplitDestination;
import ao.barbershop.closing.domain.SplitRule;
import ao.barbershop.closing.infra.MonthlyClosingRepository;
import ao.barbershop.company.CurrentUserService;
import ao.barbershop.expenses.Envelope;
import ao.barbershop.expenses.EnvelopeBalance;
import ao.barbershop.expenses.EnvelopeService;
import ao.barbershop.partners.PartnerService;
import ao.barbershop.partners.PartnerSummary;
import ao.barbershop.professionals.ProfessionalService;
import ao.barbershop.professionals.ProfessionalSummary;
import ao.barbershop.shared.audit.AuditAction;
import ao.barbershop.shared.audit.AuditService;
import ao.barbershop.shared.error.BusinessRuleException;
import ao.barbershop.shared.error.ConflictException;
import ao.barbershop.shared.error.ForbiddenException;
import ao.barbershop.shared.error.NotFoundException;
import ao.barbershop.shared.money.Money;
import ao.barbershop.visits.VisitService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Fecho mensal: calcular/recalcular (OPEN), submeter (PENDING_APPROVAL), aprovar por sócio e fechar (CLOSED)
 * quando todos os sócios activos aprovaram. As linhas e os movimentos dos envelopes são substituídos em cada
 * cálculo, por isso recalcular nunca duplica.
 */
@Service
@Transactional(readOnly = true)
public class MonthlyClosingService {

    public static final String AUDIT_ENTITY = "MonthlyClosing";

    public record ClosingSummary(UUID id, YearMonth period, ClosingStatus status, BigDecimal revenue, Instant closedAt) {
    }

    private record AuditSnapshot(YearMonth period, ClosingStatus status, BigDecimal revenue, List<AuditLine> lines) {
    }

    private record AuditLine(SplitDestination destination, UUID partnerId, UUID professionalId, BigDecimal gross,
                             BigDecimal advances, BigDecimal net) {
    }

    private final MonthlyClosingRepository closings;
    private final SplitRuleService splitRules;
    private final AdvanceService advances;
    private final VisitService visits;
    private final EnvelopeService envelopes;
    private final PartnerService partners;
    private final ProfessionalService professionals;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public MonthlyClosingService(MonthlyClosingRepository closings, SplitRuleService splitRules,
                                 AdvanceService advances, VisitService visits, EnvelopeService envelopes,
                                 PartnerService partners, ProfessionalService professionals,
                                 CurrentUserService currentUser, AuditService audit, ObjectMapper objectMapper,
                                 Clock clock) {
        this.closings = closings;
        this.splitRules = splitRules;
        this.advances = advances;
        this.visits = visits;
        this.envelopes = envelopes;
        this.partners = partners;
        this.professionals = professionals;
        this.currentUser = currentUser;
        this.audit = audit;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public List<ClosingSummary> list() {
        return closings.findAllByOrderByPeriodDesc().stream()
                .map(c -> new ClosingSummary(c.getId(), c.getPeriod(), c.getStatus(), c.getRevenue(), c.getClosedAt()))
                .toList();
    }

    /** Fecho gravado ou, se ainda não foi calculado, uma pré-visualização (nada é gravado). */
    public ClosingView get(YearMonth period) {
        return closings.findByPeriod(period).map(this::toView).orElseGet(() -> preview(period));
    }

    @Transactional
    public ClosingView calculate(YearMonth period) {
        if (period.isAfter(YearMonth.now(clock))) {
            throw new BusinessRuleException("Não é possível calcular um mês futuro.");
        }
        MonthlyClosing closing = closings.findByPeriod(period).orElseGet(() -> new MonthlyClosing(period));
        SplitCalculator.Result result = compute(period);
        closing.applyCalculation(result, rulesSnapshot(period), clock.instant());
        closings.saveAndFlush(closing);
        Map<Envelope, BigDecimal> credits = new EnumMap<>(Envelope.class);
        credits.put(Envelope.EXPENSES, result.grossOf(SplitDestination.EXPENSES));
        credits.put(Envelope.RENT, result.grossOf(SplitDestination.RENT));
        if (!result.salaries().isEmpty()) {
            credits.put(Envelope.SALARIES, result.grossOf(SplitDestination.SALARIES));
        }
        envelopes.replaceClosingMovements(closing.getId(), period.atEndOfMonth(), credits, result.totalSalaries());
        audit.record(AUDIT_ENTITY, closing.getId(), AuditAction.CALCULATE, null, snapshot(closing));
        return toView(closing);
    }

    /**
     * Recalcula automaticamente o fecho de um mês em aberto (cria-o se ainda não existe), para os saldos dos
     * envelopes reflectirem logo cada atendimento. Um fecho pendente de aprovação não muda sozinho:
     * a aprovação detecta a diferença e pede para recalcular e submeter de novo.
     * Corre numa transacção nova porque é chamado depois do commit da operação que mudou os dados.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recalculateIfOpen(YearMonth period) {
        if (period.isAfter(YearMonth.now(clock))) {
            return;
        }
        boolean open = closings.findByPeriod(period).map(c -> c.getStatus() == ClosingStatus.OPEN).orElse(true);
        if (open) {
            calculate(period);
        }
    }

    @Transactional
    public ClosingView submit(YearMonth period) {
        if (!period.isBefore(YearMonth.now(clock))) {
            throw new BusinessRuleException("Só é possível submeter o fecho depois de o mês terminar.");
        }
        calculate(period);
        MonthlyClosing closing = load(period);
        closing.submit(clock.instant());
        audit.record(AUDIT_ENTITY, closing.getId(), AuditAction.SUBMIT, null, snapshot(closing));
        return toView(closing);
    }

    @Transactional
    public ClosingView approve(YearMonth period) {
        PartnerSummary partner = partners.findByUserId(currentUser.currentId())
                .filter(PartnerSummary::active)
                .orElseThrow(() -> new ForbiddenException("Só os sócios activos podem aprovar o fecho."));
        MonthlyClosing closing = load(period);
        if (closing.getStatus() == ClosingStatus.PENDING_APPROVAL && !closing.matches(compute(period))) {
            throw new ConflictException("Os dados do mês mudaram depois do cálculo. "
                    + "Recalcule e submeta de novo antes de aprovar.");
        }
        Set<UUID> required = partners.listActive().stream().map(PartnerSummary::id).collect(Collectors.toSet());
        closing.approve(partner.id(), required, clock.instant());
        audit.record(AUDIT_ENTITY, closing.getId(), AuditAction.APPROVE, null,
                Map.of("partnerId", partner.id(), "partner", partner.name()));
        if (closing.getStatus() == ClosingStatus.CLOSED) {
            audit.record(AUDIT_ENTITY, closing.getId(), AuditAction.CLOSE, null, snapshot(closing));
        }
        return toView(closing);
    }

    @Transactional
    public ClosingView markLinePaid(YearMonth period, UUID lineId) {
        MonthlyClosing closing = load(period);
        if (closing.getStatus() != ClosingStatus.CLOSED) {
            throw new BusinessRuleException("Só se registam pagamentos depois de o mês estar fechado.");
        }
        ClosingLine line = closing.getLines().stream().filter(l -> l.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> new NotFoundException("Linha não encontrada."));
        if (line.getPaidAt() != null) {
            throw new ConflictException("Esta linha já foi paga.");
        }
        line.markPaid(clock.instant());
        audit.record(AUDIT_ENTITY, closing.getId(), AuditAction.UPDATE, null,
                Map.of("lineId", lineId, "paidAt", line.getPaidAt().toString()));
        return toView(closing);
    }

    /** Total líquido já pago a sócios e profissionais até ao fim do mês, para o caixa. */
    public BigDecimal paidUntil(YearMonth period) {
        return Money.normalize(closings.paidBefore(period.plusMonths(1).atDay(1).atStartOfDay(clock.getZone()).toInstant()));
    }

    /**
     * Saldos dos envelopes no fim do mês. Se o fecho ainda não foi calculado (e há regras em vigor), somam-se
     * os créditos da pré-visualização, como no painel.
     */
    public List<EnvelopeBalance> envelopeBalances(YearMonth period) {
        if (closings.findByPeriod(period).isPresent() || splitRules.rulesInForce(period.atDay(1)).isEmpty()) {
            return envelopes.balances(period);
        }
        return envelopeBalancesWithPreview(period, compute(period));
    }

    /** Extracto por pessoa. Com onlyCurrentUser, só as linhas do utilizador autenticado (como sócio e/ou profissional). */
    public StatementView statement(YearMonth period, boolean onlyCurrentUser) {
        ClosingView view = get(period);
        Map<UUID, ProfessionalSummary> professionalById = professionals.mapById();
        Map<UUID, UUID> userOfPartner = partners.list().stream()
                .collect(Collectors.toMap(PartnerSummary::id, PartnerSummary::userId));

        Optional<UUID> ownPartner = Optional.empty();
        Optional<UUID> ownProfessional = Optional.empty();
        if (onlyCurrentUser) {
            UUID userId = currentUser.currentId();
            ownPartner = partners.findByUserId(userId).map(PartnerSummary::id);
            ownProfessional = professionals.findByUserId(userId).map(ProfessionalSummary::id);
        }

        // Agrupa por pessoa: um sócio que também é profissional (mesmo utilizador) fica com as duas linhas
        Map<String, List<LineView>> byPerson = new LinkedHashMap<>();
        for (LineView line : Stream.concat(view.lines().stream(), view.salaries().stream()).toList()) {
            String key;
            if (line.partnerId() != null) {
                if (onlyCurrentUser && !ownPartner.map(line.partnerId()::equals).orElse(false)) {
                    continue;
                }
                key = "user:" + userOfPartner.get(line.partnerId());
            } else if (line.professionalId() != null) {
                if (onlyCurrentUser && !ownProfessional.map(line.professionalId()::equals).orElse(false)) {
                    continue;
                }
                UUID userId = Optional.ofNullable(professionalById.get(line.professionalId()))
                        .map(ProfessionalSummary::userId).orElse(null);
                key = userId != null ? "user:" + userId : "professional:" + line.professionalId();
            } else {
                continue;
            }
            byPerson.computeIfAbsent(key, k -> new ArrayList<>()).add(line);
        }
        List<StatementView.Person> people = byPerson.values().stream().map(lines -> {
            String name = lines.stream().filter(l -> l.professionalId() != null).map(LineView::name).findFirst()
                    .orElse(lines.get(0).name());
            return new StatementView.Person(name, lines,
                    lines.stream().map(LineView::grossAmount).reduce(Money.ZERO, BigDecimal::add),
                    lines.stream().map(LineView::advances).reduce(Money.ZERO, BigDecimal::add),
                    lines.stream().map(LineView::netAmount).reduce(Money.ZERO, BigDecimal::add));
        }).sorted(Comparator.comparing(StatementView.Person::net).reversed()).toList();
        return new StatementView(period, view.status(), view.provisional(), people);
    }

    // ---------------------------------------------------------------------------------------------

    private SplitCalculator.Result compute(YearMonth period) {
        List<SplitRule> rules = splitRules.rulesInForce(period.atDay(1));
        if (rules.isEmpty()) {
            throw new BusinessRuleException("Não há regras de divisão em vigor em " + period + ".");
        }
        Map<String, Map<UUID, BigDecimal>> advanceTotals = advances.totals(period);
        return SplitCalculator.calculate(
                visits.revenueByProfessional(period),
                rules.stream().filter(r -> r.getDestination() != SplitDestination.SALARIES)
                        .map(r -> new SplitCalculator.Rule(r.getDestination(), r.getPartnerId(),
                                r.getProfessionalId(), r.getPercentage()))
                        .toList(),
                rules.stream().filter(r -> r.getDestination() == SplitDestination.SALARIES)
                        .collect(Collectors.toMap(SplitRule::getProfessionalId, SplitRule::getAmount)),
                new SplitCalculator.Advances(advanceTotals.get("partner"), advanceTotals.get("professional")));
    }

    private ClosingView preview(YearMonth period) {
        SplitCalculator.Result result = compute(period);
        List<LineView> lines = previewLines(result.lines());
        List<LineView> salaries = previewLines(result.salaries());
        List<PartnerRef> pending = partners.listActive().stream()
                .map(p -> new PartnerRef(p.id(), p.name())).toList();
        List<EnvelopeBalance> balances = envelopeBalancesWithPreview(period, result);
        return new ClosingView(null, period, null, true, result.revenue(), null, null, null, lines, salaries,
                List.of(), pending, balances, alerts(lines, salaries, balances, false));
    }

    private List<LineView> previewLines(List<SplitCalculator.Line> lines) {
        return lines.stream()
                .map(l -> lineView(null, l.destination(), l.partnerId(), l.professionalId(), l.baseAmount(),
                        l.percentage(), l.grossAmount(), l.advances(), l.netAmount(), null))
                .sorted(LINE_ORDER).toList();
    }

    /** Na pré-visualização os movimentos do fecho ainda não existem: somam-se aos saldos para mostrar o resultado. */
    private List<EnvelopeBalance> envelopeBalancesWithPreview(YearMonth period, SplitCalculator.Result result) {
        return envelopes.balances(period).stream().map(b -> {
            BigDecimal credit = result.grossOf(switch (b.envelope()) {
                case EXPENSES -> SplitDestination.EXPENSES;
                case RENT -> SplitDestination.RENT;
                case SALARIES -> SplitDestination.SALARIES;
            });
            BigDecimal debit = b.envelope() == Envelope.SALARIES ? result.totalSalaries() : Money.ZERO;
            BigDecimal balance = b.balance().add(credit).subtract(debit);
            return new EnvelopeBalance(b.envelope(), period, b.openingBalance(), b.ins().add(credit),
                    b.outs().add(debit), balance, balance.signum() < 0);
        }).toList();
    }

    private ClosingView toView(MonthlyClosing closing) {
        List<LineView> lines = savedLines(closing, false);
        List<LineView> salaries = savedLines(closing, true);
        List<ApprovalView> approvals = closing.getApprovals().stream()
                .map(a -> new ApprovalView(a.getPartnerId(), partners.get(a.getPartnerId()).name(), a.getApprovedAt()))
                .toList();
        List<PartnerRef> pending = closing.getStatus() == ClosingStatus.CLOSED ? List.of()
                : partners.listActive().stream().filter(p -> !closing.hasApproved(p.id()))
                .map(p -> new PartnerRef(p.id(), p.name())).toList();
        List<EnvelopeBalance> balances = envelopes.balances(closing.getPeriod());
        return new ClosingView(closing.getId(), closing.getPeriod(), closing.getStatus(), false, closing.getRevenue(),
                closing.getCalculatedAt(), closing.getSubmittedAt(), closing.getClosedAt(), lines, salaries, approvals,
                pending, balances, alerts(lines, salaries, balances, closing.getStatus() == ClosingStatus.CLOSED));
    }

    private List<LineView> savedLines(MonthlyClosing closing, boolean salaries) {
        return closing.getLines().stream().filter(l -> l.isSalary() == salaries)
                .map(l -> lineView(l.getId(), l.getDestination(), l.getPartnerId(), l.getProfessionalId(),
                        l.getBaseAmount(), l.getPercentage(), l.getGrossAmount(), l.getAdvances(), l.getNetAmount(),
                        l.getPaidAt()))
                .sorted(LINE_ORDER).toList();
    }

    private static final Comparator<LineView> LINE_ORDER = Comparator
            .comparing(LineView::destination)
            .thenComparing(LineView::grossAmount, Comparator.reverseOrder())
            .thenComparing(LineView::name);

    private LineView lineView(UUID id, SplitDestination destination, UUID partnerId, UUID professionalId,
                              BigDecimal base, BigDecimal percentage, BigDecimal gross, BigDecimal advance,
                              BigDecimal net, Instant paidAt) {
        String name = switch (destination) {
            case PARTNER -> partners.get(partnerId).name();
            case PROFESSIONALS -> professionals.get(professionalId).name();
            case SALARIES -> professionalId == null ? "Envelope dos salários" : professionals.get(professionalId).name();
            case EXPENSES -> "Envelope de despesas";
            case RENT -> "Envelope da renda";
        };
        return new LineView(id, destination, partnerId, professionalId, name, base, percentage, gross, advance, net,
                paidAt);
    }

    private List<String> alerts(List<LineView> lines, List<LineView> salaries, List<EnvelopeBalance> balances,
                                boolean closed) {
        List<String> alerts = new ArrayList<>();
        for (EnvelopeBalance balance : balances) {
            if (balance.negative()) {
                String name = switch (balance.envelope()) {
                    case EXPENSES -> "de despesas";
                    case RENT -> "da renda";
                    case SALARIES -> "dos salários";
                };
                alerts.add("O envelope " + name + " fica com saldo negativo: " + Money.format(balance.balance()) + ".");
            }
        }
        for (LineView line : lines) {
            if (line.netAmount().signum() < 0) {
                alerts.add(line.name() + ": os adiantamentos excedem a parte do mês; fica a dever "
                        + Money.format(line.netAmount().negate()) + ".");
            }
        }
        for (LineView salary : salaries) {
            if (salary.netAmount().signum() < 0) {
                alerts.add(salary.name() + ": os adiantamentos excedem o salário do mês; fica a dever "
                        + Money.format(salary.netAmount().negate()) + ".");
            }
            // O salário vem das regras de divisão: desactivar o profissional não o retira
            if (!closed && !professionals.get(salary.professionalId()).active()) {
                alerts.add(salary.name() + " está inactivo mas continua com salário nas regras de divisão.");
            }
        }
        return alerts;
    }

    private String rulesSnapshot(YearMonth period) {
        SplitRuleService.RuleSet set = splitRules.inForce(period.atDay(1));
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("validFrom", set.validFrom());
        snapshot.put("validTo", set.validTo());
        snapshot.put("rules", set.rules().stream().map(r -> {
            Map<String, Object> rule = new LinkedHashMap<>();
            rule.put("destination", r.destination());
            rule.put("partnerId", r.partnerId());
            rule.put("partnerName", r.partnerName());
            if (r.professionalId() != null) {
                rule.put("professionalId", r.professionalId());
                rule.put("professionalName", r.professionalName());
            }
            if (r.destination() == SplitDestination.SALARIES) {
                rule.put("amount", r.amount());
            } else {
                rule.put("percentage", r.percentage());
            }
            return rule;
        }).toList());
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static AuditSnapshot snapshot(MonthlyClosing closing) {
        return new AuditSnapshot(closing.getPeriod(), closing.getStatus(), closing.getRevenue(),
                closing.getLines().stream().map(l -> new AuditLine(l.getDestination(), l.getPartnerId(),
                        l.getProfessionalId(), l.getGrossAmount(), l.getAdvances(), l.getNetAmount())).toList());
    }

    private MonthlyClosing load(YearMonth period) {
        return closings.findByPeriod(period)
                .orElseThrow(() -> new NotFoundException("O fecho de " + period + " ainda não foi calculado."));
    }
}
