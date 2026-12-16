package ao.barbershop.closing;

import ao.barbershop.closing.domain.SplitDestination;
import ao.barbershop.closing.domain.SplitRule;
import ao.barbershop.closing.infra.SplitRuleRepository;
import ao.barbershop.partners.PartnerService;
import ao.barbershop.partners.PartnerSummary;
import ao.barbershop.professionals.ProfessionalService;
import ao.barbershop.professionals.ProfessionalSummary;
import ao.barbershop.shared.audit.AuditAction;
import ao.barbershop.shared.audit.AuditService;
import ao.barbershop.shared.error.BusinessRuleException;
import ao.barbershop.shared.money.Money;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Conjuntos de regras de divisão com vigência. Cada conjunto tem de somar exactamente 100,00%.
 * Um conjunto novo fecha o anterior (valid_to = dia anterior ao novo valid_from).
 */
@Service
@Transactional(readOnly = true)
public class SplitRuleService {

    public static final String AUDIT_ENTITY = "SplitRule";

    /**
     * Fora da soma dos 100% ficam a percentagem própria de um profissional (PROFESSIONALS com professionalId) e o
     * salário mensal (SALARIES, com professionalId e amount em vez de percentage).
     */
    public record RuleInput(SplitDestination destination, UUID partnerId, UUID professionalId, BigDecimal percentage,
                            BigDecimal amount) {
    }

    public record RuleView(UUID id, SplitDestination destination, UUID partnerId, String partnerName,
                           UUID professionalId, String professionalName, BigDecimal percentage, BigDecimal amount) {
    }

    public record RuleSet(LocalDate validFrom, LocalDate validTo, List<RuleView> rules) {
    }

    private final SplitRuleRepository rules;
    private final PartnerService partners;
    private final ProfessionalService professionals;
    private final AuditService audit;
    private final List<PeriodGuard> guards;

    /** Permite ao fecho do mês impedir regras novas que alterem meses já fechados. */
    public interface PeriodGuard {
        void checkRulesCanStartOn(LocalDate validFrom);
    }

    public SplitRuleService(SplitRuleRepository rules, PartnerService partners, ProfessionalService professionals,
                            AuditService audit, List<PeriodGuard> guards) {
        this.rules = rules;
        this.partners = partners;
        this.professionals = professionals;
        this.audit = audit;
        this.guards = guards;
    }

    /** Regras em vigor numa data (entidades: só para uso dentro do módulo closing). */
    public List<SplitRule> rulesInForce(LocalDate date) {
        return rules.findInForce(date);
    }

    public RuleSet inForce(LocalDate date) {
        List<SplitRule> found = rules.findInForce(date);
        if (found.isEmpty()) {
            return new RuleSet(null, null, List.of());
        }
        return toSet(found);
    }

    public List<RuleSet> history() {
        Map<LocalDate, List<SplitRule>> byStart = new LinkedHashMap<>();
        rules.findAllByOrderByValidFromDesc()
                .forEach(rule -> byStart.computeIfAbsent(rule.getValidFrom(), d -> new ArrayList<>()).add(rule));
        return byStart.values().stream().map(this::toSet).toList();
    }

    @Transactional
    public RuleSet createRuleSet(LocalDate validFrom, List<RuleInput> inputs) {
        validate(inputs);
        guards.forEach(guard -> guard.checkRulesCanStartOn(validFrom));

        LocalDate latest = rules.findLatestValidFrom();
        if (latest != null && validFrom.isBefore(latest)) {
            throw new BusinessRuleException("Já existe um conjunto de regras a partir de " + latest
                    + ". A data de início tem de ser igual ou posterior.");
        }
        // Mesma data de início: o conjunto novo substitui o existente
        for (SplitRule replaced : rules.findByValidFrom(validFrom)) {
            audit.record(AUDIT_ENTITY, replaced.getId(), AuditAction.DELETE, toView(replaced), null);
            rules.delete(replaced);
        }
        rules.flush();
        for (SplitRule open : rules.findInForce(validFrom.minusDays(1))) {
            if (open.getValidTo() == null) {
                open.endOn(validFrom.minusDays(1));
            }
        }

        List<SplitRule> created = new ArrayList<>();
        for (RuleInput input : inputs) {
            SplitRule rule = rules.save(new SplitRule(input.destination(), input.partnerId(), input.professionalId(),
                    input.percentage() == null ? null : Money.normalize(input.percentage()),
                    input.amount() == null ? null : Money.normalize(input.amount()), validFrom));
            audit.record(AUDIT_ENTITY, rule.getId(), AuditAction.CREATE, null, toView(rule));
            created.add(rule);
        }
        return toSet(created);
    }

    private void validate(List<RuleInput> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            throw new BusinessRuleException("Indique pelo menos uma regra.");
        }
        Set<String> seen = new HashSet<>();
        BigDecimal total = BigDecimal.ZERO;
        for (RuleInput input : inputs) {
            if (input.destination() == SplitDestination.SALARIES) {
                validateSalary(input);
            } else {
                validatePercentage(input);
            }
            if (input.destination() == SplitDestination.PARTNER) {
                if (input.partnerId() == null) {
                    throw new BusinessRuleException("Uma regra para sócio tem de indicar o sócio.");
                }
                PartnerSummary partner = partners.get(input.partnerId());
                if (!partner.active()) {
                    throw new BusinessRuleException("O sócio " + partner.name() + " está inactivo.");
                }
            } else if (input.partnerId() != null) {
                throw new BusinessRuleException("Só as regras para sócio podem indicar um sócio.");
            }
            if (input.professionalId() != null) {
                if (input.destination() != SplitDestination.PROFESSIONALS
                        && input.destination() != SplitDestination.SALARIES) {
                    throw new BusinessRuleException("Só as regras para profissionais podem indicar um profissional.");
                }
                ProfessionalSummary professional = professionals.get(input.professionalId());
                if (!professional.active()) {
                    throw new BusinessRuleException("O profissional " + professional.name() + " está inactivo.");
                }
            }
            String key = input.destination() + ":" + input.partnerId() + ":" + input.professionalId();
            if (!seen.add(key)) {
                throw new BusinessRuleException("Há destinos repetidos no conjunto de regras.");
            }
            // A percentagem própria e o salário de um profissional não entram nos 100%
            if (input.professionalId() == null) {
                total = total.add(input.percentage());
            }
        }
        boolean hasBase = inputs.stream()
                .anyMatch(i -> i.destination() == SplitDestination.PROFESSIONALS && i.professionalId() == null);
        Set<UUID> withOwnRate = professionalsOf(inputs, SplitDestination.PROFESSIONALS);
        Set<UUID> withSalary = professionalsOf(inputs, SplitDestination.SALARIES);
        if (!withOwnRate.isEmpty() && !hasBase) {
            throw new BusinessRuleException(
                    "Indique a percentagem base dos profissionais antes das percentagens por profissional.");
        }
        // A parte dos salários é a percentagem base sobre o que os assalariados facturam
        if (!withSalary.isEmpty() && !hasBase) {
            throw new BusinessRuleException("Indique a percentagem base dos profissionais antes dos salários.");
        }
        withSalary.stream().filter(withOwnRate::contains).findFirst().ifPresent(id -> {
            throw new BusinessRuleException("O profissional " + professionals.get(id).name()
                    + " não pode ter salário e percentagem própria ao mesmo tempo.");
        });
        if (total.compareTo(Money.HUNDRED) != 0) {
            throw new BusinessRuleException("As percentagens somam " + format(total)
                    + "%; têm de somar exactamente 100,00%.");
        }
    }

    private static void validatePercentage(RuleInput input) {
        if (input.percentage() == null || input.percentage().signum() <= 0) {
            throw new BusinessRuleException("Cada percentagem tem de ser maior que zero.");
        }
        if (input.percentage().stripTrailingZeros().scale() > 2) {
            throw new BusinessRuleException("As percentagens só podem ter duas casas decimais.");
        }
        if (input.amount() != null) {
            throw new BusinessRuleException("Só os salários são indicados por valor; as outras regras são percentagens.");
        }
    }

    private static void validateSalary(RuleInput input) {
        if (input.professionalId() == null) {
            throw new BusinessRuleException("Um salário tem de indicar o profissional.");
        }
        if (input.amount() == null || input.amount().signum() <= 0) {
            throw new BusinessRuleException("O salário tem de ser maior que zero.");
        }
        if (input.amount().stripTrailingZeros().scale() > 2) {
            throw new BusinessRuleException("O salário só pode ter duas casas decimais.");
        }
        if (input.percentage() != null) {
            throw new BusinessRuleException("Um salário é indicado por valor, não por percentagem.");
        }
    }

    private static Set<UUID> professionalsOf(List<RuleInput> inputs, SplitDestination destination) {
        return inputs.stream().filter(i -> i.destination() == destination && i.professionalId() != null)
                .map(RuleInput::professionalId).collect(Collectors.toSet());
    }

    /** Ordem de apresentação: profissionais (a base primeiro), salários, sócios, despesas, renda. */
    private static final Comparator<RuleView> ORDER = Comparator
            .comparing(RuleView::destination)
            .thenComparing(r -> r.professionalId() != null)
            .thenComparing(RuleView::percentage, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(r -> r.professionalName() == null ? "" : r.professionalName());

    private RuleSet toSet(List<SplitRule> set) {
        SplitRule first = set.get(0);
        return new RuleSet(first.getValidFrom(), first.getValidTo(),
                set.stream().map(this::toView).sorted(ORDER).toList());
    }

    private RuleView toView(SplitRule rule) {
        String partnerName = rule.getPartnerId() == null ? null : partners.get(rule.getPartnerId()).name();
        String professionalName = rule.getProfessionalId() == null ? null
                : professionals.get(rule.getProfessionalId()).name();
        return new RuleView(rule.getId(), rule.getDestination(), rule.getPartnerId(), partnerName,
                rule.getProfessionalId(), professionalName, rule.getPercentage(), rule.getAmount());
    }

    private static String format(BigDecimal value) {
        DecimalFormat format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.forLanguageTag("pt-AO")));
        return format.format(value);
    }
}
