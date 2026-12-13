package ao.barbershop.company;

import ao.barbershop.shared.audit.AuditService;
import ao.barbershop.shared.tenant.TenantContext;
import ao.barbershop.support.ApiTest;
import ao.barbershop.support.TestUsers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static ao.barbershop.support.TestUsers.partnerA;
import static ao.barbershop.support.TestUsers.partnerB;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BusinessTypeIT extends ApiTest {

    @Autowired
    AuditService auditService;

    @Test
    void meReturnsBusinessTypeOfTokenTenant() throws Exception {
        getJson("/api/v1/me", partnerA()).andExpect(jsonPath("$.tenant.businessType").value("BARBERSHOP"));
        getJson("/api/v1/me", partnerB()).andExpect(jsonPath("$.tenant.businessType").value("BEAUTY_SALON"));
    }

    @Test
    void newTenantStartsAsBarbershop() throws Exception {
        UUID tenant = newTenant();
        getJson("/api/v1/me", TestUsers.user(tenant, UUID.randomUUID().toString(), "MANAGER"))
                .andExpect(jsonPath("$.tenant.businessType").value("BARBERSHOP"));
    }

    @Test
    void managerChangesBusinessTypeOfOwnTenantOnlyAndItIsAudited() throws Exception {
        UUID tenant = newTenant();
        UUID other = newTenant();
        RequestPostProcessor manager = TestUsers.user(tenant, UUID.randomUUID().toString(), "MANAGER");
        RequestPostProcessor otherManager = TestUsers.user(other, UUID.randomUUID().toString(), "MANAGER");

        putJson("/api/v1/company", manager, "{\"businessType\":\"BEAUTY_SALON\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(tenant.toString()))
                .andExpect(jsonPath("$.businessType").value("BEAUTY_SALON"));

        getJson("/api/v1/me", manager).andExpect(jsonPath("$.tenant.businessType").value("BEAUTY_SALON"));
        // O outro tenant não é afectado
        getJson("/api/v1/me", otherManager).andExpect(jsonPath("$.tenant.businessType").value("BARBERSHOP"));

        assertThat(TenantContext.callAs(tenant, () -> auditService.history("tenant", tenant)))
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.getBefore()).contains("BARBERSHOP");
                    assertThat(entry.getAfter()).contains("BEAUTY_SALON");
                });
    }

    @Test
    void cashierAndProfessionalCannotChangeBusinessType() throws Exception {
        UUID tenant = newTenant();
        for (String role : new String[] {"CASHIER", "PROFESSIONAL"}) {
            putJson("/api/v1/company", TestUsers.user(tenant, UUID.randomUUID().toString(), role),
                    "{\"businessType\":\"BEAUTY_SALON\"}")
                    .andExpect(status().isForbidden());
        }
        getJson("/api/v1/me", TestUsers.user(tenant, UUID.randomUUID().toString(), "MANAGER"))
                .andExpect(jsonPath("$.tenant.businessType").value("BARBERSHOP"));
    }

    @Test
    void rejectsMissingOrUnknownBusinessType() throws Exception {
        RequestPostProcessor manager = TestUsers.user(newTenant(), UUID.randomUUID().toString(), "MANAGER");
        putJson("/api/v1/company", manager, "{}").andExpect(status().isBadRequest());
        putJson("/api/v1/company", manager, "{\"businessType\":\"SPA\"}").andExpect(status().isBadRequest());
    }
}
