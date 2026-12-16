package ao.barbershop.closing;

import ao.barbershop.support.ApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static ao.barbershop.support.TestUsers.cashierA;
import static ao.barbershop.support.TestUsers.partnerA;
import static ao.barbershop.support.TestUsers.partnerB;
import static ao.barbershop.support.TestUsers.professionalA;
import static ao.barbershop.support.TestUsers.user;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SplitRulesIT extends ApiTest {

    RequestPostProcessor manager;
    String partner1;
    String partner2;

    @BeforeEach
    void setUp() throws Exception {
        UUID tenant = newTenant();
        manager = user(tenant, UUID.randomUUID().toString(), "MANAGER");
        partner1 = createPartner(tenant);
        partner2 = createPartner(tenant);
    }

    private String createPartner(UUID tenant) throws Exception {
        UUID userId = provision(user(tenant, UUID.randomUUID().toString(), "PARTNER"));
        return read(postJson("/api/v1/partners", manager, "{\"userId\":\"" + userId + "\"}"), "$.id");
    }

    private String ruleSet(String validFrom, String professionals, String p1, String p2, String expenses, String rent) {
        return """
                {"validFrom":"%s","rules":[
                  {"destination":"PROFESSIONALS","percentage":"%s"},
                  {"destination":"PARTNER","partnerId":"%s","percentage":"%s"},
                  {"destination":"PARTNER","partnerId":"%s","percentage":"%s"},
                  {"destination":"EXPENSES","percentage":"%s"},
                  {"destination":"RENT","percentage":"%s"}]}"""
                .formatted(validFrom, professionals, partner1, p1, partner2, p2, expenses, rent);
    }

    @Test
    void ruleSetAddingUpTo100IsAccepted() throws Exception {
        postJson("/api/v1/split-rules", manager, ruleSet("2026-01-01", "40", "20", "20", "15", "5"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rules", hasSize(5)))
                .andExpect(jsonPath("$.rules[0].percentage").value("40.00"));

        getJson("/api/v1/split-rules?date=2026-03-15", manager)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validFrom").value("2026-01-01"))
                .andExpect(jsonPath("$.validTo").doesNotExist())
                .andExpect(jsonPath("$.rules", hasSize(5)));
        getJson("/api/v1/split-rules?date=2025-12-31", manager).andExpect(jsonPath("$.rules", hasSize(0)));
    }

    @Test
    void ruleSetAddingUpTo99IsRejected() throws Exception {
        postJson("/api/v1/split-rules", manager, ruleSet("2026-01-01", "40", "20", "20", "14", "5"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("As percentagens somam 99,00%; têm de somar exactamente 100,00%."));
    }

    @Test
    void ruleSetAddingUpTo101IsRejected() throws Exception {
        postJson("/api/v1/split-rules", manager, ruleSet("2026-01-01", "40", "20", "20", "16", "5"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void decimalPercentagesAddingUpTo100AreAccepted() throws Exception {
        postJson("/api/v1/split-rules", manager, ruleSet("2026-01-01", "40.50", "19.75", "19.75", "15", "5"))
                .andExpect(status().isCreated());
    }

    @Test
    void partnerDestinationRequiresPartner() throws Exception {
        postJson("/api/v1/split-rules", manager, """
                {"validFrom":"2026-01-01","rules":[
                  {"destination":"PROFESSIONALS","percentage":"80"},
                  {"destination":"PARTNER","percentage":"20"}]}""")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("Uma regra para sócio tem de indicar o sócio."));
    }

    @Test
    void newRuleSetClosesThePreviousOne() throws Exception {
        postJson("/api/v1/split-rules", manager, ruleSet("2026-01-01", "40", "20", "20", "15", "5"))
                .andExpect(status().isCreated());
        postJson("/api/v1/split-rules", manager, ruleSet("2026-07-01", "45", "17.5", "17.5", "15", "5"))
                .andExpect(status().isCreated());

        getJson("/api/v1/split-rules?date=2026-06-30", manager)
                .andExpect(jsonPath("$.validTo").value("2026-06-30"))
                .andExpect(jsonPath("$.rules[0].percentage").value("40.00"));
        getJson("/api/v1/split-rules?date=2026-07-01", manager)
                .andExpect(jsonPath("$.rules[0].percentage").value("45.00"));
        getJson("/api/v1/split-rules/history", manager).andExpect(jsonPath("$", hasSize(2)));

        // Não se pode criar um conjunto que comece antes do mais recente
        postJson("/api/v1/split-rules", manager, ruleSet("2026-03-01", "40", "20", "20", "15", "5"))
                .andExpect(status().isUnprocessableEntity());
    }

    private String ownRateSet(String professionalId, String percentage) {
        return """
                {"validFrom":"2026-01-01","rules":[
                  {"destination":"PROFESSIONALS","percentage":"40"},
                  {"destination":"PROFESSIONALS","professionalId":"%s","percentage":"%s"},
                  {"destination":"PARTNER","partnerId":"%s","percentage":"20"},
                  {"destination":"PARTNER","partnerId":"%s","percentage":"20"},
                  {"destination":"EXPENSES","percentage":"15"},
                  {"destination":"RENT","percentage":"5"}]}"""
                .formatted(professionalId, percentage, partner1, partner2);
    }

    @Test
    void professionalOwnRateStaysOutOfThe100Percent() throws Exception {
        String professional = read(postJson("/api/v1/professionals", manager, "{\"name\":\"Zeca\"}"), "$.id");

        postJson("/api/v1/split-rules", manager, ownRateSet(professional, "55"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rules", hasSize(6)))
                .andExpect(jsonPath("$.rules[0].professionalId").doesNotExist())
                .andExpect(jsonPath("$.rules[0].percentage").value("40.00"))
                .andExpect(jsonPath("$.rules[1].professionalId").value(professional))
                .andExpect(jsonPath("$.rules[1].professionalName").value("Zeca"))
                .andExpect(jsonPath("$.rules[1].percentage").value("55.00"));
    }

    @Test
    void professionalOwnRateNeedsTheBaseRate() throws Exception {
        String professional = read(postJson("/api/v1/professionals", manager, "{\"name\":\"Zeca\"}"), "$.id");

        postJson("/api/v1/split-rules", manager, """
                {"validFrom":"2026-01-01","rules":[
                  {"destination":"PROFESSIONALS","professionalId":"%s","percentage":"50"},
                  {"destination":"EXPENSES","percentage":"100"}]}""".formatted(professional))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(
                        "Indique a percentagem base dos profissionais antes das percentagens por profissional."));
    }

    @Test
    void professionalOwnRateIsRejectedForInactiveOrRepeatedProfessionals() throws Exception {
        String professional = read(postJson("/api/v1/professionals", manager, "{\"name\":\"Zeca\"}"), "$.id");

        postJson("/api/v1/split-rules", manager, """
                {"validFrom":"2026-01-01","rules":[
                  {"destination":"PROFESSIONALS","percentage":"85"},
                  {"destination":"PROFESSIONALS","professionalId":"%1$s","percentage":"50"},
                  {"destination":"PROFESSIONALS","professionalId":"%1$s","percentage":"60"},
                  {"destination":"EXPENSES","percentage":"15"}]}""".formatted(professional))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("Há destinos repetidos no conjunto de regras."));

        putJson("/api/v1/professionals/" + professional, manager, "{\"name\":\"Zeca\",\"active\":false}")
                .andExpect(status().isOk());
        postJson("/api/v1/split-rules", manager, ownRateSet(professional, "50"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("O profissional Zeca está inactivo."));
    }

    @Test
    void professionalOwnRateCannotPointToAnotherTenantsProfessional() throws Exception {
        postJson("/api/v1/split-rules", manager, ownRateSet("b2000000-0000-0000-0000-000000000001", "50"))
                .andExpect(status().isNotFound());
    }

    @Test
    void ruleCannotPointToAnotherTenantsPartner() throws Exception {
        postJson("/api/v1/split-rules", manager, """
                {"validFrom":"2026-01-01","rules":[
                  {"destination":"PROFESSIONALS","percentage":"80"},
                  {"destination":"PARTNER","partnerId":"b1000000-0000-0000-0000-000000000001","percentage":"20"}]}""")
                .andExpect(status().isNotFound());
    }

    @Test
    void tenantsSeeOnlyTheirOwnRules() throws Exception {
        getJson("/api/v1/split-rules?date=2026-06-01", partnerA())
                .andExpect(jsonPath("$.rules[?(@.partnerId == 'b1000000-0000-0000-0000-000000000001')]", hasSize(0)))
                .andExpect(jsonPath("$.rules", hasSize(5)));
        getJson("/api/v1/split-rules?date=2026-06-01", partnerB())
                .andExpect(jsonPath("$.rules[?(@.partnerId == 'b1000000-0000-0000-0000-000000000001')]", hasSize(1)));
        getJson("/api/v1/split-rules", manager).andExpect(jsonPath("$.rules", hasSize(0)));
    }

    @Test
    void onlyPartnerAndManagerManageRules() throws Exception {
        getJson("/api/v1/split-rules", cashierA()).andExpect(status().isForbidden());
        getJson("/api/v1/split-rules", professionalA()).andExpect(status().isForbidden());
        postJson("/api/v1/split-rules", cashierA(), ruleSet("2026-01-01", "40", "20", "20", "15", "5"))
                .andExpect(status().isForbidden());
    }

    private String withRules(String validFrom, String... extraRules) {
        return ruleSet(validFrom, "40", "20", "20", "15", "5")
                .replace("]}", "," + String.join(",", extraRules) + "]}");
    }

    private String salaryRule(String professionalId, String amount) {
        return "{\"destination\":\"SALARIES\",\"professionalId\":\"%s\",\"amount\":\"%s\"}".formatted(professionalId, amount);
    }

    private void assertRejected(String body, String detail) throws Exception {
        postJson("/api/v1/split-rules", manager, body)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(detail));
    }

    @Test
    void monthlySalaryStaysOutOfThe100PercentAndHasItsOwnValidity() throws Exception {
        String professional = read(postJson("/api/v1/professionals", manager, "{\"name\":\"Zeca\"}"), "$.id");
        postJson("/api/v1/split-rules", manager, ruleSet("2026-01-01", "40", "20", "20", "15", "5"))
                .andExpect(status().isCreated());

        postJson("/api/v1/split-rules", manager, withRules("2026-08-01", salaryRule(professional, "150000")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rules", hasSize(6)))
                .andExpect(jsonPath("$.rules[0].destination").value("PROFESSIONALS"))
                .andExpect(jsonPath("$.rules[0].amount").doesNotExist())
                .andExpect(jsonPath("$.rules[1].destination").value("SALARIES"))
                .andExpect(jsonPath("$.rules[1].professionalName").value("Zeca"))
                .andExpect(jsonPath("$.rules[1].amount").value("150000.00"))
                .andExpect(jsonPath("$.rules[1].percentage").doesNotExist());

        getJson("/api/v1/split-rules?date=2026-07-31", manager)
                .andExpect(jsonPath("$.rules[?(@.destination == 'SALARIES')]", hasSize(0)));
        getJson("/api/v1/split-rules?date=2026-08-01", manager)
                .andExpect(jsonPath("$.rules[?(@.destination == 'SALARIES')]", hasSize(1)));
    }

    @Test
    void invalidSalariesAreRejected() throws Exception {
        String professional = read(postJson("/api/v1/professionals", manager, "{\"name\":\"Zeca\"}"), "$.id");
        String from = "2026-01-01";

        assertRejected(withRules(from, "{\"destination\":\"SALARIES\",\"amount\":\"1000\"}"),
                "Um salário tem de indicar o profissional.");
        assertRejected(withRules(from, "{\"destination\":\"SALARIES\",\"professionalId\":\"" + professional + "\"}"),
                "O salário tem de ser maior que zero.");
        assertRejected(withRules(from, "{\"destination\":\"SALARIES\",\"professionalId\":\"" + professional
                + "\",\"amount\":\"1000\",\"percentage\":\"10\"}"), "Um salário é indicado por valor, não por percentagem.");
        assertRejected(withRules(from, "{\"destination\":\"PROFESSIONALS\",\"professionalId\":\"" + professional
                + "\",\"percentage\":\"50\",\"amount\":\"1000\"}"),
                "Só os salários são indicados por valor; as outras regras são percentagens.");
        assertRejected(withRules(from, salaryRule(professional, "1000"), salaryRule(professional, "2000")),
                "Há destinos repetidos no conjunto de regras.");
        assertRejected(withRules(from, salaryRule(professional, "1000"),
                "{\"destination\":\"PROFESSIONALS\",\"professionalId\":\"" + professional + "\",\"percentage\":\"50\"}"),
                "O profissional Zeca não pode ter salário e percentagem própria ao mesmo tempo.");
        assertRejected("{\"validFrom\":\"2026-01-01\",\"rules\":[{\"destination\":\"EXPENSES\",\"percentage\":\"100\"},"
                + salaryRule(professional, "1000") + "]}", "Indique a percentagem base dos profissionais antes dos salários.");
        postJson("/api/v1/split-rules", manager, withRules(from, salaryRule(professional, "-5")))
                .andExpect(status().isBadRequest());
        // Sem percentagem, uma regra que não é salário continua a ser recusada
        assertRejected("{\"validFrom\":\"2026-01-01\",\"rules\":[{\"destination\":\"EXPENSES\"}]}",
                "Cada percentagem tem de ser maior que zero.");
        postJson("/api/v1/split-rules", manager,
                withRules(from, salaryRule("b2000000-0000-0000-0000-000000000001", "1000")))
                .andExpect(status().isNotFound());

        putJson("/api/v1/professionals/" + professional, manager, "{\"name\":\"Zeca\",\"active\":false}")
                .andExpect(status().isOk());
        assertRejected(withRules(from, salaryRule(professional, "1000")), "O profissional Zeca está inactivo.");
    }
}
