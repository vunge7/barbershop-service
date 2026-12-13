package ao.barbershop.shared.tenant;

import ao.barbershop.shared.error.ForbiddenException;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Tenant do pedido actual. Vem SEMPRE do claim "tenant_id" do JWT (ver TenantContextFilter),
 * nunca de parâmetros ou do corpo do pedido. Tarefas agendadas usam {@link #callAs}.
 */
public final class TenantContext {

    private static final ThreadLocal<UUID> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static Optional<UUID> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    public static UUID require() {
        UUID tenantId = CURRENT.get();
        if (tenantId == null) {
            throw new ForbiddenException("Tenant não identificado.");
        }
        return tenantId;
    }

    static void set(UUID tenantId) {
        CURRENT.set(tenantId);
    }

    static void clear() {
        CURRENT.remove();
    }

    /** Executa código em nome de um tenant (tarefas agendadas e testes), repondo o contexto anterior no fim. */
    public static <T> T callAs(UUID tenantId, Supplier<T> action) {
        UUID previous = CURRENT.get();
        CURRENT.set(tenantId);
        try {
            return action.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }

    public static void runAs(UUID tenantId, Runnable action) {
        callAs(tenantId, () -> {
            action.run();
            return null;
        });
    }
}
