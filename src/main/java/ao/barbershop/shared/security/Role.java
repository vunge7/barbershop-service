package ao.barbershop.shared.security;

/** Papéis do realm Keycloak. No Spring Security tornam-se ROLE_PARTNER, ROLE_MANAGER, ... */
public enum Role {
    PARTNER,
    MANAGER,
    CASHIER,
    PROFESSIONAL;

    public String authority() {
        return "ROLE_" + name();
    }
}
