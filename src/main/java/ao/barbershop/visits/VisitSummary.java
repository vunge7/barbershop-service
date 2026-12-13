package ao.barbershop.visits;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/** Resumo do mês por profissional: total facturado e parte estimada (percentagem dos profissionais). */
public record VisitSummary(YearMonth period, BigDecimal professionalsRate, List<Row> rows, BigDecimal total) {

    public record Row(UUID professionalId, String professionalName, long visits, BigDecimal total,
                      BigDecimal estimatedShare) {
    }
}
