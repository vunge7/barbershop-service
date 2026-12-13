package ao.barbershop.shared.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Arrays;

/** Consulta dos papéis do utilizador autenticado. */
public final class CurrentRoles {

    private CurrentRoles() {
    }

    public static boolean hasAny(Role... roles) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return false;
        }
        return authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .anyMatch(a -> Arrays.stream(roles).anyMatch(r -> r.authority().equals(a)));
    }

    /** Verdadeiro se o utilizador só tem o papel PROFESSIONAL (vê apenas os seus próprios dados). */
    public static boolean isOnlyProfessional() {
        return hasAny(Role.PROFESSIONAL) && !hasAny(Role.PARTNER, Role.MANAGER, Role.CASHIER);
    }
}
