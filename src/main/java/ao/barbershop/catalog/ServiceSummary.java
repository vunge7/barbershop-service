package ao.barbershop.catalog;

import java.math.BigDecimal;
import java.util.UUID;

/** Vista pública de um serviço do catálogo. */
public record ServiceSummary(UUID id, String name, String category, BigDecimal price, Integer durationMin,
                             boolean active) {
}
