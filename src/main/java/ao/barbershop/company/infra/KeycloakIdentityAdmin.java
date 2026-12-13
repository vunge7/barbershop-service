package ao.barbershop.company.infra;

import ao.barbershop.shared.error.BusinessRuleException;
import ao.barbershop.shared.error.ConflictException;
import ao.barbershop.shared.error.ExternalServiceException;
import ao.barbershop.shared.error.NotFoundException;
import ao.barbershop.shared.security.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Implementação com a Admin API REST do Keycloak (token por client_credentials, guardado até expirar). */
@Component
@EnableConfigurationProperties(KeycloakAdminProperties.class)
class KeycloakIdentityAdmin implements IdentityAdmin {

    private static final Logger log = LoggerFactory.getLogger(KeycloakIdentityAdmin.class);
    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() {
    };
    private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST = new ParameterizedTypeReference<>() {
    };
    private static final String USERS = "/admin/realms/{realm}/users";
    private static final String USER = USERS + "/{id}";
    private static final String USER_ROLES = USER + "/role-mappings/realm";
    private static final Set<String> MANAGED_ROLES = Arrays.stream(Role.values()).map(Enum::name)
            .collect(Collectors.toUnmodifiableSet());

    private final KeycloakAdminProperties properties;
    private final RestClient client;
    private String accessToken;
    private Instant accessTokenExpiresAt = Instant.EPOCH;

    KeycloakIdentityAdmin(KeycloakAdminProperties properties, RestClient.Builder builder) {
        this.properties = properties;
        this.client = builder.baseUrl(properties.url()).build();
    }

    @Override
    public String createUser(UUID tenantId, NewIdentityUser user) {
        String authId;
        try {
            Map<String, Object> representation = new HashMap<>();
            representation.put("username", user.username());
            putName(representation, user.name());
            if (user.email() != null) {
                representation.put("email", user.email());
            }
            representation.put("enabled", true);
            representation.put("attributes", Map.of("tenant_id", List.of(tenantId.toString())));
            representation.put("credentials",
                    List.of(Map.of("type", "password", "value", user.password(), "temporary", true)));
            URI location = client.post().uri(USERS, properties.realm()).headers(h -> h.setBearerAuth(token()))
                    .contentType(MediaType.APPLICATION_JSON).body(representation).retrieve().toBodilessEntity()
                    .getHeaders().getLocation();
            if (location == null) {
                throw new ExternalServiceException("O Keycloak não devolveu o utilizador criado.");
            }
            // O Location termina no id do utilizador: .../users/{id}
            String path = location.getPath();
            authId = path.substring(path.lastIndexOf('/') + 1);
        } catch (HttpClientErrorException.Conflict e) {
            throw new ConflictException("Já existe um utilizador com este nome de utilizador ou email.");
        } catch (HttpClientErrorException.BadRequest e) {
            log.warn("O Keycloak recusou o utilizador {}: {}", user.username(), e.getResponseBodyAsString());
            throw new BusinessRuleException("O Keycloak recusou os dados do utilizador. Verifique a palavra-passe.");
        } catch (RestClientException e) {
            log.error("Falha ao criar o utilizador {} no Keycloak", user.username(), e);
            throw new ExternalServiceException("Não foi possível criar o utilizador no Keycloak. Tente de novo.");
        }
        try {
            updateRoles(authId, user.roles());
        } catch (RestClientException e) {
            // Sem papéis o utilizador ficaria inútil: desfaz a criação
            log.error("Falha ao atribuir papéis ao utilizador {} no Keycloak", authId, e);
            deleteQuietly(authId);
            throw new ExternalServiceException("Não foi possível criar o utilizador no Keycloak. Tente de novo.");
        }
        return authId;
    }

    @Override
    public void deleteUser(String authId, UUID tenantId) {
        try {
            Map<String, Object> representation = client.get().uri(USER, properties.realm(), authId)
                    .headers(h -> h.setBearerAuth(token())).retrieve().body(MAP);
            if (representation == null || !belongsTo(representation, tenantId)) {
                throw new NotFoundException("Utilizador não encontrado.");
            }
            client.delete().uri(USER, properties.realm(), authId).headers(h -> h.setBearerAuth(token()))
                    .retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            // Já não existe no Keycloak: o resultado pretendido já se verifica
        } catch (RestClientException e) {
            log.error("Falha ao apagar o utilizador {} no Keycloak", authId, e);
            throw new ExternalServiceException("Não foi possível remover o utilizador no Keycloak. Tente de novo.");
        }
    }

    @Override
    public void updateUser(String authId, UUID tenantId, IdentityUser user) {
        try {
            Map<String, Object> representation = client.get().uri(USER, properties.realm(), authId)
                    .headers(h -> h.setBearerAuth(token())).retrieve().body(MAP);
            // Defesa em profundidade: o utilizador do Keycloak tem de ser do mesmo tenant que o app_user
            if (representation == null || !belongsTo(representation, tenantId)) {
                throw new NotFoundException("Utilizador não encontrado.");
            }
            // Reenvia a representação completa para não perder atributos (tenant_id)
            putName(representation, user.name());
            representation.put("email", user.email() == null ? "" : user.email());
            representation.put("enabled", user.enabled());
            client.put().uri(USER, properties.realm(), authId).headers(h -> h.setBearerAuth(token()))
                    .contentType(MediaType.APPLICATION_JSON).body(representation).retrieve().toBodilessEntity();
            updateRoles(authId, user.roles());
        } catch (HttpClientErrorException.NotFound e) {
            throw new NotFoundException("Utilizador não encontrado.");
        } catch (HttpClientErrorException.Conflict e) {
            throw new ConflictException("Já existe outro utilizador com este email.");
        } catch (RestClientException e) {
            log.error("Falha ao actualizar o utilizador {} no Keycloak", authId, e);
            throw new ExternalServiceException("Não foi possível actualizar o utilizador no Keycloak. Tente de novo.");
        }
    }

    /** Acerta só os papéis da aplicação; os restantes (default-roles-barbershop, ...) ficam como estão. */
    private void updateRoles(String authId, Set<Role> wanted) {
        Set<String> wantedNames = wanted.stream().map(Enum::name).collect(Collectors.toSet());
        List<Map<String, Object>> current = client.get().uri(USER_ROLES, properties.realm(), authId)
                .headers(h -> h.setBearerAuth(token())).retrieve().body(LIST);
        Set<String> currentNames = current == null ? Set.of()
                : current.stream().map(r -> (String) r.get("name")).collect(Collectors.toSet());

        List<Map<String, Object>> toRemove = current == null ? List.of() : current.stream()
                .filter(r -> MANAGED_ROLES.contains(r.get("name")) && !wantedNames.contains(r.get("name")))
                .toList();
        List<Map<String, Object>> toAdd = List.of();
        if (!currentNames.containsAll(wantedNames)) {
            // Os papéis atribuíveis vêm do próprio utilizador: ler /roles exigiria view-realm
            List<Map<String, Object>> available = client.get().uri(USER_ROLES + "/available", properties.realm(), authId)
                    .headers(h -> h.setBearerAuth(token())).retrieve().body(LIST);
            toAdd = available == null ? List.of() : available.stream()
                    .filter(r -> wantedNames.contains(r.get("name")) && !currentNames.contains(r.get("name")))
                    .toList();
        }

        if (!toAdd.isEmpty()) {
            client.post().uri(USER_ROLES, properties.realm(), authId).headers(h -> h.setBearerAuth(token()))
                    .contentType(MediaType.APPLICATION_JSON).body(toAdd).retrieve().toBodilessEntity();
        }
        if (!toRemove.isEmpty()) {
            client.method(HttpMethod.DELETE).uri(USER_ROLES, properties.realm(), authId)
                    .headers(h -> h.setBearerAuth(token())).contentType(MediaType.APPLICATION_JSON).body(toRemove)
                    .retrieve().toBodilessEntity();
        }
    }

    /** O Keycloak guarda o nome em duas partes: a primeira palavra e o resto. */
    private static void putName(Map<String, Object> representation, String fullName) {
        String name = fullName.trim();
        int space = name.indexOf(' ');
        representation.put("firstName", space < 0 ? name : name.substring(0, space));
        representation.put("lastName", space < 0 ? "" : name.substring(space + 1).trim());
    }

    private void deleteQuietly(String authId) {
        try {
            client.delete().uri(USER, properties.realm(), authId).headers(h -> h.setBearerAuth(token()))
                    .retrieve().toBodilessEntity();
        } catch (RestClientException e) {
            log.error("Não foi possível apagar o utilizador {} no Keycloak; apague-o à mão", authId, e);
        }
    }

    private static boolean belongsTo(Map<String, Object> representation, UUID tenantId) {
        return representation.get("attributes") instanceof Map<?, ?> attributes
                && attributes.get("tenant_id") instanceof List<?> values
                && values.contains(tenantId.toString());
    }

    private synchronized String token() {
        if (accessToken == null || Instant.now().isAfter(accessTokenExpiresAt)) {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials");
            form.add("client_id", properties.clientId());
            form.add("client_secret", properties.clientSecret());
            Map<String, Object> response = client.post()
                    .uri("/realms/{realm}/protocol/openid-connect/token", properties.realm())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(MAP);
            if (response == null || !(response.get("access_token") instanceof String token)) {
                throw new ExternalServiceException("O Keycloak não devolveu um token de acesso.");
            }
            long expiresIn = response.get("expires_in") instanceof Number n ? n.longValue() : 60;
            accessToken = token;
            // Renova 30 s antes de expirar
            accessTokenExpiresAt = Instant.now().plusSeconds(Math.max(0, expiresIn - 30));
        }
        return accessToken;
    }
}
