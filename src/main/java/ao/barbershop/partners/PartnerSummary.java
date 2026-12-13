package ao.barbershop.partners;

import java.util.UUID;

/** Vista pública de um sócio, para os outros módulos e para a API. */
public record PartnerSummary(UUID id, UUID userId, String name, boolean active) {
}
