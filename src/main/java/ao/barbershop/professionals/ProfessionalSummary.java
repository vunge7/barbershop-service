package ao.barbershop.professionals;

import ao.barbershop.professionals.domain.PayType;

import java.util.UUID;

/** Vista pública de um profissional, para os outros módulos e para a API. */
public record ProfessionalSummary(UUID id, String name, String specialty, PayType payType, UUID userId,
                                  boolean active) {
}
