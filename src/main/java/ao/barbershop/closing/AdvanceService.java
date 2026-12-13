package ao.barbershop.closing;

import ao.barbershop.closing.domain.Advance;
import ao.barbershop.closing.infra.AdvanceRepository;
import ao.barbershop.company.CurrentUserService;
import ao.barbershop.partners.PartnerService;
import ao.barbershop.professionals.ProfessionalService;
import ao.barbershop.shared.audit.AuditAction;
import ao.barbershop.shared.audit.AuditService;
import ao.barbershop.shared.error.BusinessRuleException;
import ao.barbershop.shared.error.NotFoundException;
import ao.barbershop.shared.money.Money;
import ao.barbershop.shared.period.PeriodGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class AdvanceService {

    public static final String AUDIT_ENTITY = "Advance";

    public record AdvanceView(UUID id, UUID partnerId, UUID professionalId, String name, BigDecimal amount,
                              LocalDate advanceDate, String description, boolean inCash) {
    }

    private final AdvanceRepository advances;
    private final PartnerService partners;
    private final ProfessionalService professionals;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final PeriodGuard periods;

    public AdvanceService(AdvanceRepository advances, PartnerService partners, ProfessionalService professionals,
                          CurrentUserService currentUser, AuditService audit, PeriodGuard periods) {
        this.advances = advances;
        this.partners = partners;
        this.professionals = professionals;
        this.currentUser = currentUser;
        this.audit = audit;
        this.periods = periods;
    }

    public List<AdvanceView> list(YearMonth period) {
        return listBetween(period.atDay(1), period.atEndOfMonth());
    }

    /** Adiantamentos entre duas datas (inclusive), do mais antigo para o mais recente. */
    public List<AdvanceView> listBetween(LocalDate from, LocalDate to) {
        return advances.findByAdvanceDateBetweenOrderByAdvanceDateAsc(from, to).stream().map(this::toView).toList();
    }

    /** Totais do mês por sócio e por profissional, para o cálculo do fecho. */
    Map<String, Map<UUID, BigDecimal>> totals(YearMonth period) {
        Map<UUID, BigDecimal> byPartner = new HashMap<>();
        Map<UUID, BigDecimal> byProfessional = new HashMap<>();
        for (Advance a : advances.findByAdvanceDateBetweenOrderByAdvanceDateAsc(period.atDay(1), period.atEndOfMonth())) {
            if (a.getPartnerId() != null) {
                byPartner.merge(a.getPartnerId(), a.getAmount(), BigDecimal::add);
            } else {
                byProfessional.merge(a.getProfessionalId(), a.getAmount(), BigDecimal::add);
            }
        }
        return Map.of("partner", byPartner, "professional", byProfessional);
    }

    /** Total adiantado a sócios e profissionais desde o início até ao fim do mês, para o caixa. */
    public BigDecimal totalUntil(YearMonth period) {
        return Money.normalize(advances.totalUntil(period.atEndOfMonth()));
    }

    @Transactional
    public AdvanceView create(UUID partnerId, UUID professionalId, BigDecimal amount, LocalDate date, String description,
                              boolean inCash) {
        if ((partnerId == null) == (professionalId == null)) {
            throw new BusinessRuleException("Indique o sócio ou o profissional (só um).");
        }
        periods.checkOpen(date);
        if (partnerId != null) {
            partners.get(partnerId);
        } else {
            professionals.get(professionalId);
        }
        Advance advance = advances.save(new Advance(partnerId, professionalId, Money.normalize(amount), date,
                description, inCash, currentUser.currentUserId().orElse(null)));
        AdvanceView view = toView(advance);
        audit.record(AUDIT_ENTITY, advance.getId(), AuditAction.CREATE, null, view);
        return view;
    }

    @Transactional
    public void delete(UUID id) {
        Advance advance = advances.findById(id).orElseThrow(() -> new NotFoundException("Adiantamento não encontrado."));
        periods.checkOpen(advance.getAdvanceDate());
        audit.record(AUDIT_ENTITY, id, AuditAction.DELETE, toView(advance), null);
        advances.delete(advance);
    }

    private AdvanceView toView(Advance a) {
        String name = a.getPartnerId() != null
                ? partners.get(a.getPartnerId()).name() + " (sócio)"
                : professionals.get(a.getProfessionalId()).name();
        return new AdvanceView(a.getId(), a.getPartnerId(), a.getProfessionalId(), name, a.getAmount(),
                a.getAdvanceDate(), a.getDescription(), a.isInCash());
    }
}
