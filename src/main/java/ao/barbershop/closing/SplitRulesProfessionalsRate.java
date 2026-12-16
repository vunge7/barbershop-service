package ao.barbershop.closing;

import ao.barbershop.closing.domain.SplitDestination;
import ao.barbershop.closing.domain.SplitRule;
import ao.barbershop.visits.ProfessionalsRateProvider;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** A percentagem dos profissionais vem das regras em vigor no 1.º dia do mês. */
@Component
class SplitRulesProfessionalsRate implements ProfessionalsRateProvider {

    private final SplitRuleService rules;

    SplitRulesProfessionalsRate(SplitRuleService rules) {
        this.rules = rules;
    }

    @Override
    public Optional<BigDecimal> professionalsRate(YearMonth period) {
        return rules.rulesInForce(period.atDay(1)).stream()
                .filter(r -> r.getDestination() == SplitDestination.PROFESSIONALS && r.getProfessionalId() == null)
                .map(SplitRule::getPercentage)
                .findFirst();
    }

    @Override
    public Map<UUID, BigDecimal> ownRates(YearMonth period) {
        return rules.rulesInForce(period.atDay(1)).stream()
                .filter(r -> r.getDestination() == SplitDestination.PROFESSIONALS && r.getProfessionalId() != null)
                .collect(Collectors.toMap(SplitRule::getProfessionalId, SplitRule::getPercentage));
    }

    @Override
    public Set<UUID> salaried(YearMonth period) {
        return rules.rulesInForce(period.atDay(1)).stream()
                .filter(r -> r.getDestination() == SplitDestination.SALARIES)
                .map(SplitRule::getProfessionalId).collect(Collectors.toSet());
    }
}
