package ao.barbershop.closing.domain;

import ao.barbershop.closing.domain.SplitCalculator.Advances;
import ao.barbershop.closing.domain.SplitCalculator.Line;
import ao.barbershop.closing.domain.SplitCalculator.Result;
import ao.barbershop.closing.domain.SplitCalculator.Rule;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static ao.barbershop.closing.domain.SplitDestination.EXPENSES;
import static ao.barbershop.closing.domain.SplitDestination.PARTNER;
import static ao.barbershop.closing.domain.SplitDestination.PROFESSIONALS;
import static ao.barbershop.closing.domain.SplitDestination.RENT;
import static ao.barbershop.closing.domain.SplitDestination.SALARIES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SplitCalculatorTest {

    static final UUID PARTNER_A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final UUID PARTNER_B = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    static final UUID BARBER_1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
    static final UUID BARBER_2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
    static final UUID BARBER_3 = UUID.fromString("00000000-0000-0000-0000-000000000003");

    static final List<Rule> DEFAULT_RULES = List.of(
            new Rule(PROFESSIONALS, null, bd("40.00")),
            new Rule(PARTNER, PARTNER_A, bd("20.00")),
            new Rule(PARTNER, PARTNER_B, bd("20.00")),
            new Rule(EXPENSES, null, bd("15.00")),
            new Rule(RENT, null, bd("5.00")));

    static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    static Map<UUID, BigDecimal> revenue(Object... pairs) {
        Map<UUID, BigDecimal> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((UUID) pairs[i], bd((String) pairs[i + 1]));
        }
        return map;
    }

    static Line professional(Result result, UUID id) {
        return result.lines().stream().filter(l -> id.equals(l.professionalId())).findFirst().orElseThrow();
    }

    static Line partner(Result result, UUID id) {
        return result.lines().stream().filter(l -> id.equals(l.partnerId())).findFirst().orElseThrow();
    }

    static Line single(Result result, SplitDestination destination) {
        return result.lines().stream().filter(l -> l.destination() == destination).findFirst().orElseThrow();
    }

    @Test
    void exampleFromTheBusinessRules() {
        // Receita 1 500 000,00; um barbeiro facturou 500 000,00
        Result result = SplitCalculator.calculate(
                revenue(BARBER_1, "500000.00", BARBER_2, "600000.00", BARBER_3, "400000.00"),
                DEFAULT_RULES, Advances.none());

        assertThat(result.revenue()).isEqualByComparingTo("1500000.00");
        assertThat(result.grossOf(PROFESSIONALS)).isEqualByComparingTo("600000.00");
        assertThat(partner(result, PARTNER_A).grossAmount()).isEqualByComparingTo("300000.00");
        assertThat(partner(result, PARTNER_B).grossAmount()).isEqualByComparingTo("300000.00");
        assertThat(single(result, EXPENSES).grossAmount()).isEqualByComparingTo("225000.00");
        assertThat(single(result, RENT).grossAmount()).isEqualByComparingTo("75000.00");
        assertThat(professional(result, BARBER_1).grossAmount()).isEqualByComparingTo("200000.00");
        assertThat(professional(result, BARBER_1).baseAmount()).isEqualByComparingTo("500000.00");
        assertThat(result.totalGross()).isEqualByComparingTo(result.revenue());
        assertThat(result.lines()).allSatisfy(l -> assertThat(l.grossAmount().scale()).isEqualTo(2));
    }

    @Test
    void linesAreOrderedProfessionalsPartnersExpensesRent() {
        Result result = SplitCalculator.calculate(revenue(BARBER_1, "100.00"), DEFAULT_RULES, Advances.none());
        assertThat(result.lines()).extracting(Line::destination)
                .containsExactly(PROFESSIONALS, PARTNER, PARTNER, EXPENSES, RENT);
    }

    @Test
    void monthWithNoRevenue() {
        Result result = SplitCalculator.calculate(Map.of(), DEFAULT_RULES, Advances.none());

        assertThat(result.revenue()).isEqualByComparingTo("0.00");
        assertThat(result.lines()).extracting(Line::destination).containsExactly(PARTNER, PARTNER, EXPENSES, RENT);
        assertThat(result.lines()).allSatisfy(l -> {
            assertThat(l.grossAmount()).isEqualByComparingTo("0.00");
            assertThat(l.netAmount()).isEqualByComparingTo("0.00");
        });
    }

    @Test
    void roundingDifferenceGoesToExpensesSoLinesAddUpToRevenue() {
        // 3 profissionais com valores que não dividem certo
        Result result = SplitCalculator.calculate(
                revenue(BARBER_1, "333.33", BARBER_2, "333.33", BARBER_3, "333.35"),
                List.of(new Rule(PROFESSIONALS, null, bd("33.33")),
                        new Rule(PARTNER, PARTNER_A, bd("33.33")),
                        new Rule(PARTNER, PARTNER_B, bd("33.33")),
                        new Rule(EXPENSES, null, bd("0.01"))),
                Advances.none());

        // 333.33 * 33.33% = 111.0989 -> 111.10 ; 333.35 * 33.33% = 111.105555 -> 111.11
        assertThat(professional(result, BARBER_1).grossAmount()).isEqualByComparingTo("111.10");
        assertThat(professional(result, BARBER_3).grossAmount()).isEqualByComparingTo("111.11");
        // 1000.01 * 33.33% = 333.303333 -> 333.30 ; despesas: 1000.01 * 0.01% = 0.10 + diferença
        assertThat(partner(result, PARTNER_A).grossAmount()).isEqualByComparingTo("333.30");
        BigDecimal expected = bd("1000.01").subtract(bd("111.10").add(bd("111.10")).add(bd("111.11"))
                .add(bd("333.30")).add(bd("333.30")));
        assertThat(single(result, EXPENSES).grossAmount()).isEqualByComparingTo(expected);
        assertThat(result.totalGross()).isEqualByComparingTo("1000.01");
    }

    @Test
    void halfEvenRounding() {
        // 0.125 -> 0.12 (par) ; 0.375 -> 0.38 (par)
        Result result = SplitCalculator.calculate(revenue(BARBER_1, "0.25", BARBER_2, "0.75"),
                List.of(new Rule(PROFESSIONALS, null, bd("50.00")), new Rule(EXPENSES, null, bd("50.00"))),
                Advances.none());
        assertThat(professional(result, BARBER_1).grossAmount()).isEqualByComparingTo("0.12");
        assertThat(professional(result, BARBER_2).grossAmount()).isEqualByComparingTo("0.38");
        assertThat(single(result, EXPENSES).grossAmount()).isEqualByComparingTo("0.50");
        assertThat(result.totalGross()).isEqualByComparingTo("1.00");
    }

    @Test
    void manyRandomRevenuesAlwaysAddUpToRevenue() {
        java.util.Random random = new java.util.Random(42);
        for (int run = 0; run < 500; run++) {
            Map<UUID, BigDecimal> revenue = new LinkedHashMap<>();
            int count = 1 + random.nextInt(6);
            for (int i = 0; i < count; i++) {
                revenue.put(UUID.randomUUID(), BigDecimal.valueOf(random.nextInt(10_000_000), 2));
            }
            Result result = SplitCalculator.calculate(revenue, DEFAULT_RULES, Advances.none());
            assertThat(result.totalGross()).isEqualByComparingTo(result.revenue());
        }
    }

    @Test
    void partnerWhoAlsoWorksAsProfessionalGetsBothLines() {
        UUID partnerAsBarber = BARBER_1;
        Result result = SplitCalculator.calculate(revenue(partnerAsBarber, "300000.00", BARBER_2, "700000.00"),
                DEFAULT_RULES,
                new Advances(Map.of(PARTNER_A, bd("50000.00")), Map.of(partnerAsBarber, bd("20000.00"))));

        Line asProfessional = professional(result, partnerAsBarber);
        Line asPartner = partner(result, PARTNER_A);
        assertThat(asProfessional.grossAmount()).isEqualByComparingTo("120000.00");
        assertThat(asProfessional.advances()).isEqualByComparingTo("20000.00");
        assertThat(asProfessional.netAmount()).isEqualByComparingTo("100000.00");
        assertThat(asPartner.grossAmount()).isEqualByComparingTo("200000.00");
        assertThat(asPartner.advances()).isEqualByComparingTo("50000.00");
        assertThat(asPartner.netAmount()).isEqualByComparingTo("150000.00");
        assertThat(result.totalGross()).isEqualByComparingTo("1000000.00");
    }

    @Test
    void advanceLargerThanTheShareLeavesANegativeNet() {
        Result result = SplitCalculator.calculate(revenue(BARBER_1, "10000.00"), DEFAULT_RULES,
                new Advances(Map.of(), Map.of(BARBER_1, bd("6000.00"))));

        Line line = professional(result, BARBER_1);
        assertThat(line.grossAmount()).isEqualByComparingTo("4000.00");
        assertThat(line.advances()).isEqualByComparingTo("6000.00");
        assertThat(line.netAmount()).isEqualByComparingTo("-2000.00");
        // Os adiantamentos não mexem na divisão bruta
        assertThat(result.totalGross()).isEqualByComparingTo("10000.00");
    }

    @Test
    void advanceOfSomeoneWithoutShareStillAppears() {
        Result result = SplitCalculator.calculate(revenue(BARBER_1, "1000.00"), DEFAULT_RULES,
                new Advances(Map.of(), Map.of(BARBER_2, bd("500.00"))));

        Line line = professional(result, BARBER_2);
        assertThat(line.baseAmount()).isEqualByComparingTo("0.00");
        assertThat(line.grossAmount()).isEqualByComparingTo("0.00");
        assertThat(line.netAmount()).isEqualByComparingTo("-500.00");
    }

    static List<Rule> withOwnRate(UUID professionalId, String percentage) {
        List<Rule> rules = new java.util.ArrayList<>(DEFAULT_RULES);
        rules.add(new Rule(PROFESSIONALS, null, professionalId, bd(percentage)));
        return rules;
    }

    @Test
    void ownRateAboveTheBaseIsPaidByThePartners() {
        // O barbeiro 1 tem contrato de 50%: recebe mais 50 000,00 do que com a base de 40%
        Result result = SplitCalculator.calculate(
                revenue(BARBER_1, "500000.00", BARBER_2, "600000.00", BARBER_3, "400000.00"),
                withOwnRate(BARBER_1, "50.00"), Advances.none());

        assertThat(professional(result, BARBER_1).percentage()).isEqualByComparingTo("50.00");
        assertThat(professional(result, BARBER_1).grossAmount()).isEqualByComparingTo("250000.00");
        assertThat(professional(result, BARBER_2).grossAmount()).isEqualByComparingTo("240000.00");
        // Base dos sócios: 1 500 000 - 50 000 / 40% = 1 375 000; cada um fica com 20% (menos 25 000)
        assertThat(partner(result, PARTNER_A).baseAmount()).isEqualByComparingTo("1375000.00");
        assertThat(partner(result, PARTNER_A).grossAmount()).isEqualByComparingTo("275000.00");
        assertThat(partner(result, PARTNER_B).grossAmount()).isEqualByComparingTo("275000.00");
        // Despesas e renda não mudam
        assertThat(single(result, EXPENSES).grossAmount()).isEqualByComparingTo("225000.00");
        assertThat(single(result, RENT).grossAmount()).isEqualByComparingTo("75000.00");
        assertThat(result.totalGross()).isEqualByComparingTo("1500000.00");
    }

    @Test
    void ownRateBelowTheBaseGoesToThePartners() {
        Result result = SplitCalculator.calculate(
                revenue(BARBER_1, "500000.00", BARBER_2, "600000.00", BARBER_3, "400000.00"),
                withOwnRate(BARBER_1, "30.00"), Advances.none());

        assertThat(professional(result, BARBER_1).grossAmount()).isEqualByComparingTo("150000.00");
        assertThat(partner(result, PARTNER_A).grossAmount()).isEqualByComparingTo("325000.00");
        assertThat(partner(result, PARTNER_B).grossAmount()).isEqualByComparingTo("325000.00");
        assertThat(single(result, EXPENSES).grossAmount()).isEqualByComparingTo("225000.00");
        assertThat(result.totalGross()).isEqualByComparingTo("1500000.00");
    }

    @Test
    void partnersShareTheDifferenceInProportionToTheirPercentages() {
        List<Rule> rules = List.of(
                new Rule(PROFESSIONALS, null, bd("40.00")),
                new Rule(PARTNER, PARTNER_A, bd("30.00")),
                new Rule(PARTNER, PARTNER_B, bd("10.00")),
                new Rule(EXPENSES, null, bd("20.00")),
                new Rule(PROFESSIONALS, null, BARBER_1, bd("60.00")));
        Result result = SplitCalculator.calculate(revenue(BARBER_1, "100000.00", BARBER_2, "100000.00"), rules,
                Advances.none());

        // Mais 20 000,00 para o barbeiro 1: o sócio A paga 15 000,00 e o B 5 000,00
        assertThat(partner(result, PARTNER_A).grossAmount()).isEqualByComparingTo("45000.00");
        assertThat(partner(result, PARTNER_B).grossAmount()).isEqualByComparingTo("15000.00");
        assertThat(result.totalGross()).isEqualByComparingTo("200000.00");
    }

    @Test
    void withoutPartnersTheDifferenceComesFromExpenses() {
        Result result = SplitCalculator.calculate(revenue(BARBER_1, "1000.00"),
                List.of(new Rule(PROFESSIONALS, null, bd("50.00")), new Rule(EXPENSES, null, bd("50.00")),
                        new Rule(PROFESSIONALS, null, BARBER_1, bd("60.00"))),
                Advances.none());

        assertThat(professional(result, BARBER_1).grossAmount()).isEqualByComparingTo("600.00");
        assertThat(single(result, EXPENSES).grossAmount()).isEqualByComparingTo("400.00");
    }

    @Test
    void manyRandomRevenuesWithOwnRatesAlwaysAddUpToRevenue() {
        java.util.Random random = new java.util.Random(7);
        for (int run = 0; run < 500; run++) {
            Map<UUID, BigDecimal> revenue = new LinkedHashMap<>();
            List<Rule> rules = new java.util.ArrayList<>(DEFAULT_RULES);
            int count = 1 + random.nextInt(6);
            for (int i = 0; i < count; i++) {
                UUID id = UUID.randomUUID();
                revenue.put(id, BigDecimal.valueOf(random.nextInt(10_000_000), 2));
                if (random.nextBoolean()) {
                    rules.add(new Rule(PROFESSIONALS, null, id, BigDecimal.valueOf(1 + random.nextInt(7000), 2)));
                }
            }
            Result result = SplitCalculator.calculate(revenue, rules, Advances.none());
            assertThat(result.totalGross()).isEqualByComparingTo(result.revenue());
        }
    }

    @Test
    void ownRateOnlyForProfessionals() {
        assertThatThrownBy(() -> new Rule(PARTNER, PARTNER_A, BARBER_1, bd("10.00")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rulesThatDoNotAddUpTo100AreRejected() {
        assertThatThrownBy(() -> SplitCalculator.calculate(revenue(BARBER_1, "1.00"),
                List.of(new Rule(PROFESSIONALS, null, bd("99.00"))), Advances.none()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static Line salary(Result result, UUID id) {
        return result.salaries().stream().filter(l -> id.equals(l.professionalId())).findFirst().orElseThrow();
    }

    @Test
    void salariedProfessionalFeedsASingleSalariesShareInsteadOfACommission() {
        // O barbeiro 1 tem salário de 150 000,00: os 40% do que facturou vão para a parte dos salários
        Result result = SplitCalculator.calculate(
                revenue(BARBER_1, "500000.00", BARBER_2, "600000.00", BARBER_3, "400000.00"),
                DEFAULT_RULES, Map.of(BARBER_1, bd("150000.00")),
                new Advances(Map.of(), Map.of(BARBER_1, bd("20000.00"))));

        assertThat(result.lines()).extracting(Line::destination)
                .containsExactly(PROFESSIONALS, PROFESSIONALS, SALARIES, PARTNER, PARTNER, EXPENSES, RENT);
        assertThat(result.grossOf(PROFESSIONALS)).isEqualByComparingTo("400000.00");
        Line share = single(result, SALARIES);
        assertThat(share.professionalId()).isNull();
        assertThat(share.baseAmount()).isEqualByComparingTo("500000.00");
        assertThat(share.percentage()).isEqualByComparingTo("40.00");
        assertThat(share.grossAmount()).isEqualByComparingTo("200000.00");
        assertThat(share.advances()).isEqualByComparingTo("0.00");
        // As outras partes não mudam e a divisão continua a somar a receita
        assertThat(partner(result, PARTNER_A).grossAmount()).isEqualByComparingTo("300000.00");
        assertThat(partner(result, PARTNER_B).grossAmount()).isEqualByComparingTo("300000.00");
        assertThat(single(result, EXPENSES).grossAmount()).isEqualByComparingTo("225000.00");
        assertThat(single(result, RENT).grossAmount()).isEqualByComparingTo("75000.00");
        assertThat(result.totalGross()).isEqualByComparingTo("1500000.00");

        assertThat(result.salaries()).hasSize(1);
        assertThat(salary(result, BARBER_1).grossAmount()).isEqualByComparingTo("150000.00");
        assertThat(salary(result, BARBER_1).advances()).isEqualByComparingTo("20000.00");
        assertThat(salary(result, BARBER_1).netAmount()).isEqualByComparingTo("130000.00");
        assertThat(result.totalSalaries()).isEqualByComparingTo("150000.00");
    }

    @Test
    void whenEveryoneIsSalariedThereIsOneSalariesShareAndNoCommissions() {
        Result result = SplitCalculator.calculate(revenue(BARBER_1, "100000.00", BARBER_2, "300000.00"),
                DEFAULT_RULES, Map.of(BARBER_1, bd("50000.00"), BARBER_2, bd("70000.00")), Advances.none());

        assertThat(result.lines()).extracting(Line::destination)
                .containsExactly(SALARIES, PARTNER, PARTNER, EXPENSES, RENT);
        assertThat(single(result, SALARIES).grossAmount()).isEqualByComparingTo("160000.00");
        assertThat(result.totalSalaries()).isEqualByComparingTo("120000.00");
        assertThat(result.totalGross()).isEqualByComparingTo("400000.00");
    }

    @Test
    void salaryIsDueEvenWithoutVisitsAndAnAdvanceCanExceedIt() {
        Result result = SplitCalculator.calculate(Map.of(), DEFAULT_RULES, Map.of(BARBER_1, bd("50000.00")),
                new Advances(Map.of(), Map.of(BARBER_1, bd("60000.00"))));

        assertThat(single(result, SALARIES).grossAmount()).isEqualByComparingTo("0.00");
        assertThat(salary(result, BARBER_1).grossAmount()).isEqualByComparingTo("50000.00");
        assertThat(salary(result, BARBER_1).netAmount()).isEqualByComparingTo("-10000.00");
        // O adiantamento é descontado só no salário: não aparece também uma linha de comissão
        assertThat(result.lines()).noneMatch(l -> l.professionalId() != null);
        assertThat(result.totalGross()).isEqualByComparingTo("0.00");
    }

    @Test
    void salaryDoesNotChangeTheOwnRateDifferencePaidByThePartners() {
        // O barbeiro 1 tem 50% (mais 50 000,00 pagos pelos sócios); o barbeiro 2 tem salário
        Result result = SplitCalculator.calculate(
                revenue(BARBER_1, "500000.00", BARBER_2, "600000.00", BARBER_3, "400000.00"),
                withOwnRate(BARBER_1, "50.00"), Map.of(BARBER_2, bd("100000.00")), Advances.none());

        assertThat(professional(result, BARBER_1).grossAmount()).isEqualByComparingTo("250000.00");
        assertThat(single(result, SALARIES).grossAmount()).isEqualByComparingTo("240000.00");
        assertThat(partner(result, PARTNER_A).grossAmount()).isEqualByComparingTo("275000.00");
        assertThat(result.totalGross()).isEqualByComparingTo("1500000.00");
    }

    @Test
    void manyRandomRevenuesWithSalariesAlwaysAddUpToRevenue() {
        java.util.Random random = new java.util.Random(11);
        for (int run = 0; run < 500; run++) {
            Map<UUID, BigDecimal> revenue = new LinkedHashMap<>();
            Map<UUID, BigDecimal> salaries = new LinkedHashMap<>();
            int count = 1 + random.nextInt(6);
            for (int i = 0; i < count; i++) {
                UUID id = UUID.randomUUID();
                revenue.put(id, BigDecimal.valueOf(random.nextInt(10_000_000), 2));
                if (random.nextBoolean()) {
                    salaries.put(id, BigDecimal.valueOf(1 + random.nextInt(10_000_000), 2));
                }
            }
            Result result = SplitCalculator.calculate(revenue, DEFAULT_RULES, salaries, Advances.none());
            assertThat(result.totalGross()).isEqualByComparingTo(result.revenue());
            assertThat(result.salaries()).hasSize(salaries.size());
        }
    }
}
