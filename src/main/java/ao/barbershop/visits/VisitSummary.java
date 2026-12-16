package ao.barbershop.visits;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/**
 * Resumo do mês por profissional: total facturado e parte estimada. professionalsRate é a percentagem base; rate
 * em cada linha é a que vale para esse profissional (a própria, se tiver). Quem tem salário mensal (salaried) não
 * recebe comissão: rate e estimatedShare ficam a zero.
 */
public record VisitSummary(YearMonth period, BigDecimal professionalsRate, List<Row> rows, BigDecimal total) {

    public record Row(UUID professionalId, String professionalName, long visits, BigDecimal total,
                      BigDecimal rate, BigDecimal estimatedShare, boolean salaried) {
    }
}
