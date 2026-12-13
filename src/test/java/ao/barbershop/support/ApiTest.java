package ao.barbershop.support;

import com.jayway.jsonpath.JsonPath;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Base dos testes da API: atalhos para pedidos JSON e criação de tenants isolados. */
public abstract class ApiTest extends IntegrationTest {

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected JdbcTemplate jdbc;

    protected ResultActions getJson(String url, RequestPostProcessor user) throws Exception {
        return mvc.perform(get(url).with(user));
    }

    protected ResultActions postJson(String url, RequestPostProcessor user, String body) throws Exception {
        return mvc.perform(post(url).with(user).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected ResultActions putJson(String url, RequestPostProcessor user, String body) throws Exception {
        return mvc.perform(put(url).with(user).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected ResultActions deleteJson(String url, RequestPostProcessor user) throws Exception {
        return mvc.perform(delete(url).with(user));
    }

    protected static <T> T read(ResultActions actions, String path) throws Exception {
        MvcResult result = actions.andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), path);
    }

    /** Cria um tenant novo, sem dados, para testes que alteram configuração (regras, fechos, ...). */
    protected UUID newTenant() {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into tenant (id, name) values (?, ?)", id, "Teste " + id.toString().substring(0, 8));
        return id;
    }

    /** Provisiona o utilizador (GET /me) e devolve o id de app_user. */
    protected UUID provision(RequestPostProcessor user) throws Exception {
        return UUID.fromString(read(getJson("/api/v1/me", user), "$.id"));
    }

    /** Cria um tenant completo pela API (ver TenantFixture). */
    protected TenantFixture fixture() throws Exception {
        UUID tenant = newTenant();
        RequestPostProcessor manager = TestUsers.user(tenant, UUID.randomUUID().toString(), "MANAGER");
        RequestPostProcessor cashier = TestUsers.user(tenant, UUID.randomUUID().toString(), "CASHIER");
        RequestPostProcessor partner1 = TestUsers.user(tenant, UUID.randomUUID().toString(), "PARTNER");
        RequestPostProcessor partner2 = TestUsers.user(tenant, UUID.randomUUID().toString(), "PARTNER");
        RequestPostProcessor professionalUser = TestUsers.user(tenant, UUID.randomUUID().toString(), "PROFESSIONAL");

        String partner1Id = read(postJson("/api/v1/partners", manager,
                "{\"userId\":\"" + provision(partner1) + "\"}"), "$.id");
        String partner2Id = read(postJson("/api/v1/partners", manager,
                "{\"userId\":\"" + provision(partner2) + "\"}"), "$.id");
        String professional1Id = read(postJson("/api/v1/professionals", manager,
                "{\"name\":\"Profissional Um\",\"userId\":\"" + provision(professionalUser) + "\"}"), "$.id");
        String professional2Id = read(postJson("/api/v1/professionals", manager,
                "{\"name\":\"Profissional Dois\"}"), "$.id");
        String haircutId = read(postJson("/api/v1/services", manager,
                "{\"name\":\"Corte\",\"price\":\"3000.00\"}"), "$.id");
        String beardId = read(postJson("/api/v1/services", manager,
                "{\"name\":\"Barba\",\"price\":\"2000.00\"}"), "$.id");
        String rentCategoryId = read(postJson("/api/v1/expense-categories", manager,
                "{\"name\":\"Renda\",\"type\":\"FIXED\",\"defaultEnvelope\":\"RENT\"}"), "$.id");
        String productsCategoryId = read(postJson("/api/v1/expense-categories", manager,
                "{\"name\":\"Produtos\",\"type\":\"VARIABLE\",\"defaultEnvelope\":\"EXPENSES\"}"), "$.id");
        return new TenantFixture(tenant, manager, cashier, partner1, partner2, professionalUser, partner1Id,
                partner2Id, professional1Id, professional2Id, haircutId, beardId, rentCategoryId, productsCategoryId);
    }
}
