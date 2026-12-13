package ao.barbershop.company;

import ao.barbershop.company.domain.AppUser;
import ao.barbershop.company.infra.AppUserRepository;
import ao.barbershop.shared.error.ForbiddenException;
import ao.barbershop.shared.security.CurrentUserProvider;
import ao.barbershop.shared.security.KeycloakRolesConverter;
import ao.barbershop.shared.security.Role;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Resolve o utilizador autenticado (app_user) a partir do JWT. Na primeira vez que alguém entra,
 * o registo é criado automaticamente; nome, email e papéis são mantidos em sincronia com o Keycloak.
 */
@Service
public class CurrentUserService implements CurrentUserProvider {

    private static final String CACHE_KEY = CurrentUserService.class.getName() + ".user";

    private final AppUserRepository users;
    private final TransactionTemplate newTransaction;

    public CurrentUserService(AppUserRepository users, PlatformTransactionManager transactionManager) {
        this.users = users;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Utilizador do pedido actual; 403 se não houver utilizador autenticado. */
    public UserSummary current() {
        return find().orElseThrow(() -> new ForbiddenException("Utilizador não autenticado."));
    }

    public UUID currentId() {
        return current().id();
    }

    @Override
    public Optional<UUID> currentUserId() {
        return find().map(UserSummary::id);
    }

    public Optional<UserSummary> find() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken token)) {
            return Optional.empty();
        }
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        if (request != null && request.getAttribute(CACHE_KEY, RequestAttributes.SCOPE_REQUEST) instanceof UserSummary cached) {
            return Optional.of(cached);
        }
        UserSummary user = resolve(token.getToken());
        if (request != null) {
            request.setAttribute(CACHE_KEY, user, RequestAttributes.SCOPE_REQUEST);
        }
        return Optional.of(user);
    }

    private UserSummary resolve(Jwt jwt) {
        String authId = jwt.getSubject();
        String name = Optional.ofNullable(jwt.getClaimAsString("name"))
                .orElseGet(() -> Optional.ofNullable(jwt.getClaimAsString("preferred_username")).orElse(authId));
        String email = jwt.getClaimAsString("email");
        Set<Role> roles = EnumSet.noneOf(Role.class);
        KeycloakRolesConverter.rolesOf(jwt).forEach(role -> roles.add(Role.valueOf(role)));
        Instant issuedAt = jwt.getIssuedAt();
        try {
            return newTransaction.execute(status -> upsert(authId, name, email, roles, issuedAt));
        } catch (DataIntegrityViolationException concurrentInsert) {
            // Outro pedido criou o mesmo utilizador ao mesmo tempo: basta voltar a ler
            return newTransaction.execute(status -> upsert(authId, name, email, roles, issuedAt));
        }
    }

    private UserSummary upsert(String authId, String name, String email, Set<Role> roles, Instant issuedAt) {
        AppUser user = users.findByAuthId(authId)
                .map(existing -> {
                    existing.syncFromToken(name, email, roles, issuedAt);
                    return existing;
                })
                .orElseGet(() -> users.saveAndFlush(new AppUser(authId, name, email, roles)));
        if (!user.isActive()) {
            throw new ForbiddenException("O seu utilizador está inactivo.");
        }
        return UserService.toSummary(user);
    }
}
