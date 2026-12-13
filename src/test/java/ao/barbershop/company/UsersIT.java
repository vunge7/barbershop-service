package ao.barbershop.company;

import ao.barbershop.company.infra.IdentityAdmin.IdentityUser;
import ao.barbershop.shared.audit.AuditAction;
import ao.barbershop.shared.audit.AuditLog;
import ao.barbershop.shared.audit.AuditService;
import ao.barbershop.shared.security.Role;
import ao.barbershop.shared.tenant.TenantContext;
import ao.barbershop.support.ApiTest;
import ao.barbershop.support.InMemoryIdentityAdmin;
import ao.barbershop.support.TestUsers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UsersIT extends ApiTest {

    @Autowired
    InMemoryIdentityAdmin identity;
    @Autowired
    AuditService auditService;

    UUID tenant;
    String partnerSub;
    String cashierSub;
    String otherPartnerSub;
    RequestPostProcessor partner;
    RequestPostProcessor manager;
    RequestPostProcessor cashier;
    UUID partnerId;
    UUID managerId;
    UUID cashierId;
    UUID otherPartnerId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        partnerSub = UUID.randomUUID().toString();
        cashierSub = UUID.randomUUID().toString();
        otherPartnerSub = UUID.randomUUID().toString();
        partner = TestUsers.user(tenant, partnerSub, "PARTNER");
        manager = TestUsers.user(tenant, UUID.randomUUID().toString(), "MANAGER");
        cashier = TestUsers.user(tenant, cashierSub, "CASHIER");
        partnerId = provision(partner);
        managerId = provision(manager);
        cashierId = provision(cashier);
        otherPartnerId = provision(TestUsers.user(tenant, otherPartnerSub, "PARTNER"));
    }

    private static String body(String name, String email, String phone, boolean active, String... roles) {
        String roleList = String.join(",", List.of(roles).stream().map(r -> "\"" + r + "\"").toList());
        return "{\"name\":\"" + name + "\",\"email\":" + (email == null ? "null" : "\"" + email + "\"")
                + ",\"phone\":" + (phone == null ? "null" : "\"" + phone + "\"")
                + ",\"active\":" + active + ",\"roles\":[" + roleList + "]}";
    }

    private static String newUser(String username, String password, String... roles) {
        String roleList = String.join(",", List.of(roles).stream().map(r -> "\"" + r + "\"").toList());
        return "{\"username\":\"" + username + "\",\"name\":\"Novo Utilizador\",\"email\":\"novo@teste.ao\""
                + ",\"phone\":\"923555666\",\"password\":\"" + password + "\",\"roles\":[" + roleList + "]}";
    }

    private String createUser(RequestPostProcessor by, String username, String... roles) throws Exception {
        return read(postJson("/api/v1/users", by, newUser(username, "Segredo123", roles))
                .andExpect(status().isCreated()), "$.id");
    }

    private String authIdOf(String username) {
        return identity.created.entrySet().stream().filter(e -> e.getValue().username().equals(username))
                .map(Map.Entry::getKey).findFirst().orElseThrow();
    }

    private static String uniqueUsername() {
        return "user." + UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    void partnerCreatesUserInOwnTenantHereAndInKeycloakWithAudit() throws Exception {
        String username = uniqueUsername();
        String id = read(postJson("/api/v1/users", partner, newUser(username.toUpperCase(), "Segredo123", "CASHIER"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Novo Utilizador"))
                .andExpect(jsonPath("$.email").value("novo@teste.ao"))
                .andExpect(jsonPath("$.phone").value("923555666"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.roles[0]").value("CASHIER")), "$.id");

        // No Keycloak: username em minúsculas, tenant de quem criou, palavra-passe inicial
        String authId = authIdOf(username);
        assertThat(identity.createdTenants.get(authId)).isEqualTo(tenant);
        assertThat(identity.created.get(authId).password()).isEqualTo("Segredo123");
        assertThat(identity.created.get(authId).roles()).containsExactly(Role.CASHIER);
        assertThat(TenantContext.callAs(tenant, () -> auditService.history("app_user", UUID.fromString(id))))
                .singleElement().satisfies(entry -> assertThat(entry.getAfter()).contains("Novo Utilizador"));

        // No primeiro login o token traz o mesmo sub: liga-se ao utilizador criado, sem duplicar
        assertThat(provision(TestUsers.user(tenant, authId, "CASHIER"))).hasToString(id);
        getJson("/api/v1/users", partner).andExpect(jsonPath("$.length()").value(5));
        // Outro tenant não o vê
        getJson("/api/v1/users", TestUsers.partnerB())
                .andExpect(jsonPath("$[?(@.id=='" + id + "')]").isEmpty());
    }

    @Test
    void managerCreatesUsersButNotPartners() throws Exception {
        createUser(manager, uniqueUsername(), "CASHIER", "PROFESSIONAL");

        String username = uniqueUsername();
        postJson("/api/v1/users", manager, newUser(username, "Segredo123", "PARTNER"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Só um sócio pode criar utilizadores com o papel de sócio."));
        assertThat(identity.created.values()).noneMatch(u -> u.username().equals(username));
    }

    @Test
    void cashierAndProfessionalCannotCreateOrDeleteUsers() throws Exception {
        RequestPostProcessor professional = TestUsers.user(tenant, UUID.randomUUID().toString(), "PROFESSIONAL");
        postJson("/api/v1/users", cashier, newUser(uniqueUsername(), "Segredo123", "CASHIER"))
                .andExpect(status().isForbidden());
        postJson("/api/v1/users", professional, newUser(uniqueUsername(), "Segredo123", "CASHIER"))
                .andExpect(status().isForbidden());
        deleteJson("/api/v1/users/" + managerId, cashier).andExpect(status().isForbidden());
        deleteJson("/api/v1/users/" + managerId, professional).andExpect(status().isForbidden());
    }

    @Test
    void invalidNewUserIsRejected() throws Exception {
        postJson("/api/v1/users", partner, newUser("a b", "curta", "CASHIER"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.username").exists())
                .andExpect(jsonPath("$.errors.password").exists());
        postJson("/api/v1/users", partner, newUser(uniqueUsername(), "Segredo123"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.roles").exists());
    }

    @Test
    void duplicateUsernameIsRejected() throws Exception {
        String username = uniqueUsername();
        createUser(partner, username, "CASHIER");
        postJson("/api/v1/users", partner, newUser(username, "Segredo123", "CASHIER"))
                .andExpect(status().isConflict());
    }

    @Test
    void keycloakFailureOnCreateLeavesNothingBehind() throws Exception {
        String username = uniqueUsername();
        identity.failFor = username;
        try {
            postJson("/api/v1/users", partner, newUser(username, "Segredo123", "CASHIER"))
                    .andExpect(status().isBadGateway());
        } finally {
            identity.failFor = null;
        }
        getJson("/api/v1/users", partner).andExpect(jsonPath("$.length()").value(4));
    }

    @Test
    void partnerDeletesUserWithoutHistoryHereAndInKeycloak() throws Exception {
        String username = uniqueUsername();
        String id = createUser(partner, username, "CASHIER");
        String authId = authIdOf(username);

        deleteJson("/api/v1/users/" + id, partner).andExpect(status().isNoContent());

        getJson("/api/v1/users", partner).andExpect(jsonPath("$[?(@.id=='" + id + "')]").isEmpty());
        assertThat(identity.deleted).contains(authId);
        assertThat(TenantContext.callAs(tenant, () -> auditService.history("app_user", UUID.fromString(id))))
                .extracting(AuditLog::getAction).containsExactlyInAnyOrder(AuditAction.CREATE, AuditAction.DELETE);
    }

    @Test
    void userWithHistoryCannotBeDeleted() throws Exception {
        // O sócio criou um utilizador, por isso tem registos na auditoria
        createUser(partner, uniqueUsername(), "CASHIER");

        deleteJson("/api/v1/users/" + partnerId, TestUsers.user(tenant, otherPartnerSub, "PARTNER"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail")
                        .value("O utilizador tem registos associados e não pode ser removido. Desactive-o."));
        assertThat(identity.deleted).doesNotContain(partnerSub);
        getJson("/api/v1/users", partner).andExpect(jsonPath("$[?(@.id=='" + partnerId + "')]").isNotEmpty());
    }

    @Test
    void managerCannotDeletePartnersAndNobodyDeletesSelf() throws Exception {
        deleteJson("/api/v1/users/" + otherPartnerId, manager)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Só um sócio pode remover utilizadores com o papel de sócio."));
        deleteJson("/api/v1/users/" + partnerId, partner).andExpect(status().isUnprocessableEntity());
        assertThat(identity.deleted).doesNotContain(otherPartnerSub, partnerSub);
    }

    @Test
    void keycloakFailureOnDeleteKeepsTheUser() throws Exception {
        identity.failFor = cashierSub;
        try {
            deleteJson("/api/v1/users/" + cashierId, partner).andExpect(status().isBadGateway());
        } finally {
            identity.failFor = null;
        }
        getJson("/api/v1/users", partner).andExpect(jsonPath("$[?(@.id=='" + cashierId + "')]").isNotEmpty());
        assertThat(TenantContext.callAs(tenant, () -> auditService.history("app_user", cashierId))).isEmpty();
    }

    @Test
    void tenantCannotDeleteAnotherTenantsUsers() throws Exception {
        deleteJson("/api/v1/users/" + cashierId, TestUsers.partnerB()).andExpect(status().isNotFound());
        assertThat(identity.deleted).doesNotContain(cashierSub);
    }

    @Test
    void partnerUpdatesUserHereAndInKeycloakWithAudit() throws Exception {
        putJson("/api/v1/users/" + cashierId, partner,
                body("Carla Domingos", "carla@teste.ao", "923000111", true, "CASHIER", "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Carla Domingos"))
                .andExpect(jsonPath("$.email").value("carla@teste.ao"))
                .andExpect(jsonPath("$.phone").value("923000111"))
                .andExpect(jsonPath("$.roles.length()").value(2));

        assertThat(identity.updates.get(cashierSub)).isEqualTo(new IdentityUser("Carla Domingos", "carla@teste.ao",
                true, Set.of(Role.CASHIER, Role.MANAGER)));
        List<AuditLog> history = TenantContext.callAs(tenant, () -> auditService.history("app_user", cashierId));
        assertThat(history).singleElement().satisfies(entry -> {
            assertThat(entry.getBefore()).doesNotContain("Carla Domingos");
            assertThat(entry.getAfter()).contains("Carla Domingos", "MANAGER");
        });
    }

    @Test
    void tokenIssuedBeforeTheEditDoesNotRevertIt() throws Exception {
        Instant beforeEdit = Instant.now().minusSeconds(60);
        putJson("/api/v1/users/" + cashierId, partner, body("Nome Novo", null, null, true, "CASHIER", "MANAGER"))
                .andExpect(status().isOk());

        // O utilizador continua a usar o token antigo (nome e papéis antigos) até este expirar
        getJson("/api/v1/me", TestUsers.issuedAt(tenant, cashierSub, "Nome Antigo", beforeEdit, "CASHIER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nome Novo"));
        getJson("/api/v1/users", partner)
                .andExpect(jsonPath("$[?(@.id=='" + cashierId + "')].name").value("Nome Novo"))
                .andExpect(jsonPath("$[?(@.id=='" + cashierId + "')].roles.length()").value(2));

        // Um token emitido depois (ex.: alteração feita na consola do Keycloak) volta a sincronizar
        getJson("/api/v1/me", TestUsers.issuedAt(tenant, cashierSub, "Nome do Keycloak",
                Instant.now().plusSeconds(1), "CASHIER"))
                .andExpect(jsonPath("$.name").value("Nome do Keycloak"));
    }

    @Test
    void partnerCanPromoteToPartnerAndDeactivate() throws Exception {
        putJson("/api/v1/users/" + cashierId, partner, body("Caixa", null, null, false, "PARTNER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.roles[0]").value("PARTNER"));
        assertThat(identity.updates.get(cashierSub).enabled()).isFalse();

        // O utilizador desactivado deixa de ter acesso à API
        getJson("/api/v1/me", cashier).andExpect(status().isForbidden());
    }

    @Test
    void managerUpdatesNonPartnerUsers() throws Exception {
        putJson("/api/v1/users/" + cashierId, manager, body("Caixa Nova", null, null, true, "CASHIER", "PROFESSIONAL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Caixa Nova"));
    }

    @Test
    void managerCannotTouchPartnersNorGrantPartnerRole() throws Exception {
        putJson("/api/v1/users/" + otherPartnerId, manager, body("Sócio", null, null, true, "PARTNER"))
                .andExpect(status().isForbidden());
        putJson("/api/v1/users/" + otherPartnerId, manager, body("Sócio", null, null, true, "CASHIER"))
                .andExpect(status().isForbidden());
        putJson("/api/v1/users/" + cashierId, manager, body("Caixa", null, null, true, "PARTNER"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Só um sócio pode alterar utilizadores com o papel de sócio."));
        assertThat(identity.updates).doesNotContainKeys(otherPartnerSub, cashierSub);
    }

    @Test
    void nobodyChangesOwnRolesOrDeactivatesSelf() throws Exception {
        putJson("/api/v1/users/" + partnerId, partner, body("Eu", null, null, true, "PARTNER", "MANAGER"))
                .andExpect(status().isUnprocessableEntity());
        putJson("/api/v1/users/" + partnerId, partner, body("Eu", null, null, false, "PARTNER"))
                .andExpect(status().isUnprocessableEntity());
        // O próprio nome e contactos pode alterar
        putJson("/api/v1/users/" + partnerId, partner, body("Eu Mesmo", null, "923111222", true, "PARTNER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Eu Mesmo"));
    }

    @Test
    void cashierAndProfessionalCannotUpdateUsers() throws Exception {
        putJson("/api/v1/users/" + cashierId, cashier, body("Caixa", null, null, true, "CASHIER"))
                .andExpect(status().isForbidden());
        putJson("/api/v1/users/" + cashierId, TestUsers.user(tenant, UUID.randomUUID().toString(), "PROFESSIONAL"),
                body("Caixa", null, null, true, "CASHIER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidDataIsRejected() throws Exception {
        putJson("/api/v1/users/" + cashierId, partner, body("Caixa", null, null, true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.roles").exists());
        putJson("/api/v1/users/" + cashierId, partner, body(" ", "não-é-email", null, true, "CASHIER"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.email").exists());
    }

    @Test
    void keycloakFailureRollsBackLocalChanges() throws Exception {
        identity.failFor = cashierSub;
        try {
            putJson("/api/v1/users/" + cashierId, partner, body("Não Grava", null, null, true, "MANAGER"))
                    .andExpect(status().isBadGateway());
        } finally {
            identity.failFor = null;
        }
        List<String> roles = read(getJson("/api/v1/users", partner), "$[?(@.id=='" + cashierId + "')].roles[*]");
        assertThat(roles).containsExactly("CASHIER");
        assertThat(TenantContext.callAs(tenant, () -> auditService.history("app_user", cashierId))).isEmpty();
    }

    @Test
    void tenantCannotUpdateAnotherTenantsUsers() throws Exception {
        putJson("/api/v1/users/" + cashierId, TestUsers.partnerB(), body("Intruso", null, null, true, "CASHIER"))
                .andExpect(status().isNotFound());
        assertThat(identity.updates).doesNotContainKey(cashierSub);
    }
}
