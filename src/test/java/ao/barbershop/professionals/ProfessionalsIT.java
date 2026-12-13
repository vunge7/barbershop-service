package ao.barbershop.professionals;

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

class ProfessionalsIT extends ApiTest {

    @Test
    void managerCreatesAndUpdatesProfessional() throws Exception {
        UUID tenant = newTenant();
        var manager = user(tenant, UUID.randomUUID().toString(), "MANAGER");
        UUID linkedUser = provision(user(tenant, UUID.randomUUID().toString(), "PROFESSIONAL"));

        String id = read(postJson("/api/v1/professionals", manager,
                "{\"name\":\"Nelson Cassoma\",\"specialty\":\"Barbeiro\",\"userId\":\"" + linkedUser + "\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payType").value("COMMISSION"))
                .andExpect(jsonPath("$.userId").value(linkedUser.toString())), "$.id");

        // O mesmo utilizador não pode estar ligado a dois profissionais
        postJson("/api/v1/professionals", manager, "{\"name\":\"Outro\",\"userId\":\"" + linkedUser + "\"}")
                .andExpect(status().isConflict());

        putJson("/api/v1/professionals/" + id, manager, "{\"name\":\"Nelson C.\",\"active\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nelson C."))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.userId").doesNotExist());
        getJson("/api/v1/professionals?active=true", manager).andExpect(jsonPath("$[*].id", not(hasItem(id))));
    }

    @Test
    void nameIsRequired() throws Exception {
        postJson("/api/v1/professionals", managerA(), "{\"name\":\" \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists());
    }

    @Test
    void permissions() throws Exception {
        getJson("/api/v1/professionals", partnerA()).andExpect(status().isOk());
        getJson("/api/v1/professionals", cashierA()).andExpect(status().isOk());
        getJson("/api/v1/professionals", professionalA()).andExpect(status().isForbidden());
        postJson("/api/v1/professionals", cashierA(), "{\"name\":\"X\"}").andExpect(status().isForbidden());
        postJson("/api/v1/professionals", professionalA(), "{\"name\":\"X\"}").andExpect(status().isForbidden());
    }

    @Test
    void tenantCannotSeeAnotherTenantsProfessionals() throws Exception {
        String professionalOfB = "b2000000-0000-0000-0000-000000000001";
        getJson("/api/v1/professionals", managerA()).andExpect(jsonPath("$[*].id", not(hasItem(professionalOfB))));
        getJson("/api/v1/professionals/" + professionalOfB, managerA()).andExpect(status().isNotFound());
        putJson("/api/v1/professionals/" + professionalOfB, managerA(), "{\"name\":\"Invasão\"}")
                .andExpect(status().isNotFound());
        getJson("/api/v1/professionals/" + professionalOfB, partnerB())
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Joana Muondo"));
    }
}
