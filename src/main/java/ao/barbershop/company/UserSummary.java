package ao.barbershop.company;

import ao.barbershop.shared.security.Role;

import java.util.Set;
import java.util.UUID;

/** Vista pública de um utilizador, para os outros módulos. */
public record UserSummary(UUID id, String name, String email, String phone, boolean active, Set<Role> roles) {
}
