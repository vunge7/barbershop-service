package ao.barbershop.shared.security;

import java.util.Optional;
import java.util.UUID;

/** Id (app_user.id) do utilizador autenticado. Implementado pelo módulo company. */
public interface CurrentUserProvider {

    /** Vazio fora de pedidos autenticados (ex.: tarefas agendadas). */
    Optional<UUID> currentUserId();
}
