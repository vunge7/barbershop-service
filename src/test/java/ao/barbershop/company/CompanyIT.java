package ao.barbershop.company;

import ao.barbershop.company.domain.AppUser;
import ao.barbershop.company.infra.AppUserRepository;
import ao.barbershop.shared.audit.AuditAction;
import ao.barbershop.shared.audit.AuditLog;
import ao.barbershop.shared.audit.AuditService;
import ao.barbershop.shared.security.Role;
import ao.barbershop.shared.tenant.TenantContext;
import ao.barbershop.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static ao.barbershop.support.TestUsers.PARTNER_A1;
import static ao.barbershop.support.TestUsers.TENANT_A;
import static ao.barbershop.support.TestUsers.TENANT_B;
import static ao.barbershop.support.TestUsers.partnerA;
import static ao.barbershop.support.TestUsers.partnerB;
import static ao.barbershop.support.TestUsers.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CompanyIT extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    AppUserRepository users;
    @Autowired
    AuditService auditService;
    @Autowired
    TransactionTemplate tx;

    @Test
    void meReturnsCurrentUserTenantAndRoles() throws Exception {
        mvc.perform(get("/api/v1/me").with(partnerA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(PARTNER_A1))
                .andExpect(jsonPath("$.roles[0]").value("PARTNER"))
                .andExpect(jsonPath("$.tenant.id").value(TENANT_A.toString()))
                .andExpect(jsonPath("$.tenant.name").value("Barbearia Estilo"));
    }

    @Test
    void firstLoginProvisionsUserInTokenTenant() throws Exception {
        String sub = UUID.randomUUID().toString();
        mvc.perform(get("/api/v1/me").with(user(TENANT_B, sub, "CASHIER", "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenant.id").value(TENANT_B.toString()))
                .andExpect(jsonPath("$.roles[0]").value("CASHIER"))
                .andExpect(jsonPath("$.roles[1]").value("MANAGER"));

        AppUser created = TenantContext.callAs(TENANT_B, () -> users.findByAuthId(sub)).orElseThrow();
        assertThat(created.getTenantId()).isEqualTo(TENANT_B);
        assertThat(created.getRoles()).containsExactlyInAnyOrder(Role.CASHIER, Role.MANAGER);
    }

    @Test
    void tenantCannotReadAnotherTenantsUsers() throws Exception {
        UUID userOfB = TenantContext.callAs(TENANT_B,
                () -> users.save(new AppUser(UUID.randomUUID().toString(), "Só do B", null, Set.of(Role.CASHIER))).getId());

        // Pela camada de dados: o filtro Hibernate esconde os registos do outro tenant, incluindo findById
        TenantContext.runAs(TENANT_A, () -> {
            List<AppUser> visible = users.findAll();
            assertThat(visible).isNotEmpty().allSatisfy(u -> assertThat(u.getTenantId()).isEqualTo(TENANT_A));
            assertThat(users.findById(userOfB)).isEmpty();
        });
        TenantContext.runAs(TENANT_B, () -> assertThat(users.findById(userOfB)).isPresent());

        // Pela API
        mvc.perform(get("/api/v1/users").with(partnerA()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", not(hasItem(userOfB.toString()))))
                .andExpect(jsonPath("$[*].name", everyItem(not("Só do B"))));
        mvc.perform(get("/api/v1/users").with(partnerB()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(userOfB.toString())));
    }

    @Test
    void auditServiceStoresEntryInCurrentTenant() {
        UUID entityId = UUID.randomUUID();
        TenantContext.runAs(TENANT_A, () -> tx.executeWithoutResult(s -> auditService.record("test", entityId,
                AuditAction.UPDATE, Map.of("total", "10.00"), Map.of("total", "20.00"))));

        List<AuditLog> history = TenantContext.callAs(TENANT_A, () -> auditService.history("test", entityId));
        assertThat(history).singleElement().satisfies(entry -> {
            assertThat(entry.getTenantId()).isEqualTo(TENANT_A);
            assertThat(entry.getAction()).isEqualTo(AuditAction.UPDATE);
            assertThat(entry.getBefore()).contains("10.00");
            assertThat(entry.getAfter()).contains("20.00");
        });
        assertThat(TenantContext.callAs(TENANT_B, () -> auditService.history("test", entityId))).isEmpty();
    }
}
