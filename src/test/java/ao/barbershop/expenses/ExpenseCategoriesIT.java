package ao.barbershop.expenses;

import ao.barbershop.support.ApiTest;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static ao.barbershop.support.TestUsers.cashierA;
import static ao.barbershop.support.TestUsers.managerA;
import static ao.barbershop.support.TestUsers.partnerB;
import static ao.barbershop.support.TestUsers.professionalA;
import static ao.barbershop.support.TestUsers.user;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ExpenseCategoriesIT extends ApiTest {

    @Test
    void managerManagesCategories() throws Exception {
        var manager = user(newTenant(), UUID.randomUUID().toString(), "MANAGER");
        String id = read(postJson("/api/v1/expense-categories", manager,
                "{\"name\":\"Renda\",\"type\":\"FIXED\",\"defaultEnvelope\":\"RENT\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.defaultEnvelope").value("RENT")), "$.id");

        postJson("/api/v1/expense-categories", manager,
                "{\"name\":\"renda\",\"type\":\"FIXED\",\"defaultEnvelope\":\"RENT\"}").andExpect(status().isConflict());
        postJson("/api/v1/expense-categories", manager,
                "{\"name\":\"Outra\",\"type\":\"MENSAL\",\"defaultEnvelope\":\"RENT\"}").andExpect(status().isBadRequest());

        putJson("/api/v1/expense-categories/" + id, manager,
                "{\"name\":\"Renda da loja\",\"type\":\"FIXED\",\"defaultEnvelope\":\"EXPENSES\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renda da loja"))
                .andExpect(jsonPath("$.defaultEnvelope").value("EXPENSES"));
        deleteJson("/api/v1/expense-categories/" + id, manager).andExpect(status().isNoContent());
    }

    @Test
    void cashierAndProfessionalHaveNoAccess() throws Exception {
        getJson("/api/v1/expense-categories", cashierA()).andExpect(status().isForbidden());
        getJson("/api/v1/expense-categories", professionalA()).andExpect(status().isForbidden());
    }

    @Test
    void tenantCannotSeeAnotherTenantsCategories() throws Exception {
        String categoryOfB = "b3000000-0000-0000-0000-000000000001";
        getJson("/api/v1/expense-categories", managerA()).andExpect(jsonPath("$[*].id", not(hasItem(categoryOfB))));
        getJson("/api/v1/expense-categories/" + categoryOfB, managerA()).andExpect(status().isNotFound());
        getJson("/api/v1/expense-categories/" + categoryOfB, partnerB()).andExpect(status().isOk());
    }
}
