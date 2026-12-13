package ao.barbershop.catalog;

import ao.barbershop.support.ApiTest;
import org.junit.jupiter.api.Test;

import static ao.barbershop.support.TestUsers.cashierA;
import static ao.barbershop.support.TestUsers.managerA;
import static ao.barbershop.support.TestUsers.partnerA;
import static ao.barbershop.support.TestUsers.partnerB;
import static ao.barbershop.support.TestUsers.professionalA;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CatalogIT extends ApiTest {

    @Test
    void managerCreatesServiceWithMoneyAsDecimalString() throws Exception {
        String id = read(postJson("/api/v1/services", managerA(),
                "{\"name\":\"Corte infantil\",\"category\":\"Cabelo\",\"price\":\"2500.5\",\"durationMin\":25}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.price").value("2500.50")), "$.id");

        putJson("/api/v1/services/" + id, partnerA(),
                "{\"name\":\"Corte infantil\",\"category\":\"Cabelo\",\"price\":2800,\"durationMin\":25}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price").value("2800.00"));
        deleteJson("/api/v1/services/" + id, managerA()).andExpect(status().isNoContent());
    }

    @Test
    void negativePriceIsRejected() throws Exception {
        postJson("/api/v1/services", managerA(), "{\"name\":\"Errado\",\"price\":\"-1.00\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.price").exists());
    }

    @Test
    void cashierAndProfessionalOnlyReadServices() throws Exception {
        getJson("/api/v1/services", cashierA()).andExpect(status().isOk());
        getJson("/api/v1/services", professionalA()).andExpect(status().isOk());
        String body = "{\"name\":\"X\",\"price\":\"1.00\"}";
        postJson("/api/v1/services", cashierA(), body).andExpect(status().isForbidden());
        postJson("/api/v1/services", professionalA(), body).andExpect(status().isForbidden());
        putJson("/api/v1/services/a4000000-0000-0000-0000-000000000001", cashierA(), body)
                .andExpect(status().isForbidden());
        deleteJson("/api/v1/services/a4000000-0000-0000-0000-000000000001", professionalA())
                .andExpect(status().isForbidden());
    }

    @Test
    void tenantCannotSeeAnotherTenantsServices() throws Exception {
        String serviceOfB = "b4000000-0000-0000-0000-000000000001";
        getJson("/api/v1/services", managerA()).andExpect(jsonPath("$[*].id", not(hasItem(serviceOfB))));
        getJson("/api/v1/services/" + serviceOfB, managerA()).andExpect(status().isNotFound());
        deleteJson("/api/v1/services/" + serviceOfB, managerA()).andExpect(status().isNotFound());
        getJson("/api/v1/services/" + serviceOfB, partnerB()).andExpect(status().isOk());
    }
}
