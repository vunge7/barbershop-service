package ao.barbershop.visits;

import ao.barbershop.visits.domain.PaymentMethod;
import ao.barbershop.visits.domain.VisitStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record VisitView(UUID id, OffsetDateTime visitedAt, UUID professionalId, String professionalName,
                        UUID customerId, String customerName, List<Item> items, BigDecimal total,
                        PaymentMethod paymentMethod, VisitStatus status, String voidReason,
                        OffsetDateTime voidedAt, String voidedByName, UUID createdBy, String createdByName,
                        boolean hasReceipt) {

    public record Item(UUID serviceId, String serviceName, BigDecimal price) {
    }
}
