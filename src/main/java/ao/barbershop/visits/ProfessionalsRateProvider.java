package ao.barbershop.visits;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Optional;

/** Percentagem dos profissionais em vigor num mês (implementado pelo módulo closing, a partir das regras). */
public interface ProfessionalsRateProvider {

    Optional<BigDecimal> professionalsRate(YearMonth period);
}
