package ao.barbershop.visits;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Percentagem dos profissionais em vigor num mês (implementado pelo módulo closing, a partir das regras). */
public interface ProfessionalsRateProvider {

    /** Percentagem base, para quem não tem percentagem própria. */
    Optional<BigDecimal> professionalsRate(YearMonth period);

    /** Percentagens próprias (contrato) dos profissionais que as têm. */
    Map<UUID, BigDecimal> ownRates(YearMonth period);

    /** Profissionais com salário mensal: não recebem comissão. */
    Set<UUID> salaried(YearMonth period);
}
