package ao.barbershop.partners;

import ao.barbershop.support.ApiTest;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static ao.barbershop.support.TestUsers.cashierA;
import static ao.barbershop.support.TestUsers.managerA;
import static ao.barbershop.support.TestUsers.partnerA;
import static ao.barbershop.support.TestUsers.partnerB;
import static ao.barbershop.support.TestUsers.professionalA;
import static ao.barbershop.support.TestUsers.user;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PartnersIT extends ApiTest {

    @Test
    void managerCreatesListsDeactivatesAndDeletesPartner() throws Exception {
        UUID tenant = newTenant();
        UUID userId = provision(user(tenant, UUID.randomUUID().toString(), "PARTNER"));
        var manager = user(tenant, UUID.randomUUID().toString(), "MANAGER");

        String id = read(postJson("/api/v1/partners", manager, "{\"userId\":\"" + userId + "\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(true)), "$.id");

        postJson("/api/v1/partners", manager, "{\"userId\":\"" + userId + "\"}").andExpect(status().isConflict());
        getJson("/api/v1/partners", manager).andExpect(jsonPath("$[*].id", hasItem(id)));
        putJson("/api/v1/partners/" + id, manager, "{\"active\":false}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        deleteJson("/api/v1/partners/" + id, manager).andExpect(status().isNoContent());
        getJson("/api/v1/partners/" + id, manager).andExpect(status().isNotFound());
    }

    @Test
    void createRejectsUserFromAnotherTenant() throws Exception {
        UUID userOfB = provision(partnerB());
        postJson("/api/v1/partners", managerA(), "{\"userId\":\"" + userOfB + "\"}").andExpect(status().isNotFound());
    }

    @Test
    void partnerReadsOwnPartnerRecord() throws Exception {
        getJson("/api/v1/partners/me", partnerA())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("a1000000-0000-0000-0000-000000000001"));
        getJson("/api/v1/partners/me", managerA()).andExpect(status().isForbidden());
    }

    @Test
    void onlyPartnerAndManagerAccessPartners() throws Exception {
        getJson("/api/v1/partners", partnerA()).andExpect(status().isOk());
        getJson("/api/v1/partners", managerA()).andExpect(status().isOk());
        getJson("/api/v1/partners", cashierA()).andExpect(status().isForbidden());
        getJson("/api/v1/partners", professionalA()).andExpect(status().isForbidden());
    }

    @Test
    void tenantCannotSeeAnotherTenantsPartners() throws Exception {
        String partnerOfB = "b1000000-0000-0000-0000-000000000001";
        getJson("/api/v1/partners", partnerA()).andExpect(jsonPath("$[*].id", not(hasItem(partnerOfB))));
        getJson("/api/v1/partners/" + partnerOfB, partnerA()).andExpect(status().isNotFound());
        getJson("/api/v1/partners/" + partnerOfB, partnerB()).andExpect(status().isOk());
    }
}
