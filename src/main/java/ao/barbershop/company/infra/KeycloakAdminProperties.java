package ao.barbershop.company.infra;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Ligação à Admin API do Keycloak com o cliente "barbershop-admin" (service account com os papéis
 * view-users e manage-users do realm-management). Em Docker o url é o da rede interna.
 */
@ConfigurationProperties(prefix = "app.keycloak-admin")
public record KeycloakAdminProperties(String url, String realm, String clientId, String clientSecret) {
}
