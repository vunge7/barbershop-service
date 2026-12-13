package ao.barbershop.support;

import ao.barbershop.shared.security.KeycloakRolesConverter;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Tokens JWT de teste com o formato do Keycloak (tenant_id, realm_access.roles). */
public final class TestUsers {

    public static final UUID TENANT_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    public static final UUID TENANT_B = UUID.fromString("22222222-2222-2222-2222-222222222222");

    public static final String PARTNER_A1 = "aaaaaaaa-0000-0000-0000-000000000001";
    public static final String PARTNER_A2 = "aaaaaaaa-0000-0000-0000-000000000002";
    public static final String MANAGER_A = "aaaaaaaa-0000-0000-0000-000000000003";
    public static final String CASHIER_A = "aaaaaaaa-0000-0000-0000-000000000004";
    public static final String PROFESSIONAL_A = "aaaaaaaa-0000-0000-0000-000000000005";
    public static final String PARTNER_B1 = "bbbbbbbb-0000-0000-0000-000000000001";
    public static final String MANAGER_B = "bbbbbbbb-0000-0000-0000-000000000003";

    private TestUsers() {
    }

    public static RequestPostProcessor user(UUID tenantId, String sub, String... roles) {
        return withTenantClaim(tenantId == null ? null : tenantId.toString(), sub, roles);
    }

    /** Token com um valor arbitrário (ou ausente, se null) no claim tenant_id. */
    public static RequestPostProcessor withTenantClaim(String tenantClaim, String sub, String... roles) {
        return SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(jwt -> {
                    jwt.subject(sub)
                            .claim("name", "Utilizador " + sub.substring(0, Math.min(8, sub.length())))
                            .claim("realm_access", Map.of("roles", List.of(roles)));
                    if (tenantClaim != null) {
                        jwt.claim("tenant_id", tenantClaim);
                    }
                })
                .authorities(new KeycloakRolesConverter());
    }

    /** Token com nome e data de emissão (iat) explícitos, como os do Keycloak. */
    public static RequestPostProcessor issuedAt(UUID tenantId, String sub, String name, Instant iat, String... roles) {
        return SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(jwt -> jwt.subject(sub)
                        .claim("name", name)
                        .claim("tenant_id", tenantId.toString())
                        .claim("realm_access", Map.of("roles", List.of(roles)))
                        .issuedAt(iat))
                .authorities(new KeycloakRolesConverter());
    }

    public static RequestPostProcessor partnerA() { return user(TENANT_A, PARTNER_A1, "PARTNER"); }
    public static RequestPostProcessor partnerA2() { return user(TENANT_A, PARTNER_A2, "PARTNER"); }
    public static RequestPostProcessor managerA() { return user(TENANT_A, MANAGER_A, "MANAGER"); }
    public static RequestPostProcessor cashierA() { return user(TENANT_A, CASHIER_A, "CASHIER"); }
    public static RequestPostProcessor professionalA() { return user(TENANT_A, PROFESSIONAL_A, "PROFESSIONAL"); }
    public static RequestPostProcessor partnerB() { return user(TENANT_B, PARTNER_B1, "PARTNER"); }
    public static RequestPostProcessor managerB() { return user(TENANT_B, MANAGER_B, "MANAGER"); }

}
