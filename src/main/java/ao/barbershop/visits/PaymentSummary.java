package ao.barbershop.visits;

import ao.barbershop.visits.domain.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Quanto entrou por método de pagamento entre duas datas (atendimentos COMPLETED). */
public record PaymentSummary(LocalDate from, LocalDate to, List<Row> rows, BigDecimal total) {

    public record Row(PaymentMethod paymentMethod, long visits, BigDecimal total) {
    }
}
