package ao.barbershop.company.infra;

import ao.barbershop.shared.security.Role;

import java.util.Set;
import java.util.UUID;

/**
 * Gestão dos utilizadores no fornecedor de identidade (Keycloak), que é a fonte de verdade do nome,
 * email e papéis: o app_user é sincronizado a partir do token em cada pedido.
 */
public interface IdentityAdmin {

    record IdentityUser(String name, String email, boolean enabled, Set<Role> roles) {
    }

    /** Utilizador novo: a palavra-passe é temporária e tem de ser trocada no primeiro login. */
    record NewIdentityUser(String username, String name, String email, String password, Set<Role> roles) {
    }

    /** Cria o utilizador no tenant indicado (atributo tenant_id) e devolve o seu auth_id. */
    String createUser(UUID tenantId, NewIdentityUser user);

    /** Actualiza o utilizador com este auth_id; falha se não pertencer ao tenant indicado. */
    void updateUser(String authId, UUID tenantId, IdentityUser user);

    /** Apaga o utilizador com este auth_id; falha se não pertencer ao tenant indicado. Se já não existir, não faz nada. */
    void deleteUser(String authId, UUID tenantId);
}
