package ao.barbershop.support;

import ao.barbershop.company.infra.IdentityAdmin;
import ao.barbershop.shared.error.ConflictException;
import ao.barbershop.shared.error.ExternalServiceException;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Substitui o Keycloak nos testes: guarda a última alteração de cada utilizador (por auth_id). */
public class InMemoryIdentityAdmin implements IdentityAdmin {

    public final Map<String, IdentityUser> updates = new ConcurrentHashMap<>();
    /** Utilizadores criados, por auth_id (os apagados saem daqui). */
    public final Map<String, NewIdentityUser> created = new ConcurrentHashMap<>();
    /** Tenant de cada utilizador criado, por auth_id. */
    public final Map<String, UUID> createdTenants = new ConcurrentHashMap<>();
    public final Set<String> deleted = ConcurrentHashMap.newKeySet();
    /** auth_id (ou username, na criação) para o qual o "Keycloak" falha (simula indisponibilidade). */
    public volatile String failFor;

    @Override
    public String createUser(UUID tenantId, NewIdentityUser user) {
        if (user.username().equals(failFor)) {
            throw new ExternalServiceException("Não foi possível criar o utilizador no Keycloak. Tente de novo.");
        }
        if (created.values().stream().anyMatch(u -> u.username().equals(user.username()))) {
            throw new ConflictException("Já existe um utilizador com este nome de utilizador ou email.");
        }
        String authId = UUID.randomUUID().toString();
        created.put(authId, user);
        createdTenants.put(authId, tenantId);
        return authId;
    }

    @Override
    public void updateUser(String authId, UUID tenantId, IdentityUser user) {
        if (authId.equals(failFor)) {
            throw new ExternalServiceException("Não foi possível actualizar o utilizador no Keycloak. Tente de novo.");
        }
        updates.put(authId, user);
    }

    @Override
    public void deleteUser(String authId, UUID tenantId) {
        if (authId.equals(failFor)) {
            throw new ExternalServiceException("Não foi possível remover o utilizador no Keycloak. Tente de novo.");
        }
        created.remove(authId);
        deleted.add(authId);
    }
}
