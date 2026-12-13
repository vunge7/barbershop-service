package ao.barbershop.shared;

import ao.barbershop.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import static ao.barbershop.support.TestUsers.cashierA;
import static ao.barbershop.support.TestUsers.user;
import static ao.barbershop.support.TestUsers.withTenantClaim;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SecurityIT extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void requestWithoutTokenReturns401AsProblemDetail() throws Exception {
        mvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Não autenticado"));
    }

    @Test
    void tokenWithoutTenantClaimReturns403() throws Exception {
        mvc.perform(get("/api/v1/me").with(user(null, "cccccccc-0000-0000-0000-000000000001", "PARTNER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("O utilizador não está associado a nenhuma empresa."));
    }

    @Test
    void tokenWithInvalidTenantClaimReturns403() throws Exception {
        mvc.perform(get("/api/v1/me").with(withTenantClaim("nao-e-um-uuid", "cccccccc-0000-0000-0000-000000000002", "PARTNER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void roleWithoutPermissionReturns403() throws Exception {
        mvc.perform(get("/api/v1/users").with(cashierA()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Acesso negado"));
    }
}
