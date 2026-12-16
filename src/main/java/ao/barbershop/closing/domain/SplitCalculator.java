package ao.barbershop.closing.domain;

import ao.barbershop.shared.money.Money;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Cálculo puro da divisão da receita do mês (sem Spring nem base de dados).
 *
 * <ul>
 *   <li>PROFESSIONALS: cada profissional recebe a percentagem sobre o que ele próprio facturou: a sua percentagem
 *       própria (contrato), se tiver, ou a percentagem base.</li>
 *   <li>PARTNER, EXPENSES, RENT: percentagem sobre a receita total.</li>
 *   <li>Só a percentagem base entra nos 100%. O que os profissionais com percentagem própria recebem a mais (ou a
 *       menos) face à base sai (ou volta) para os sócios, na proporção das suas percentagens: a base dos sócios
 *       passa a ser a receita menos essa diferença a dividir pelo peso dos sócios. Sem sócios, vai para EXPENSES.</li>
 *   <li>SALARIES: os profissionais com salário mensal não recebem comissão. A percentagem base sobre o que eles
 *       facturaram forma uma única parte, que alimenta o envelope dos salários. O salário de cada um vem à parte
 *       ({@link Result#salaries()}): é pago por esse envelope e não entra na soma da receita.</li>
 *   <li>Arredondamento HALF_EVEN a 2 casas em cada linha; a diferença vai para EXPENSES, de modo que
 *       a soma das linhas é sempre igual à receita.</li>
 *   <li>Adiantamentos são descontados na linha da própria pessoa (como sócio ou como profissional).
 *       Quem tem adiantamentos mas não tem parte no mês recebe uma linha a zero, com líquido negativo.</li>
 * </ul>
 */
public final class SplitCalculator {

    private SplitCalculator() {
    }

    public record Rule(SplitDestination destination, UUID partnerId, UUID professionalId, BigDecimal percentage) {
        public Rule {
            Objects.requireNonNull(destination);
            Objects.requireNonNull(percentage);
            if ((destination == SplitDestination.PARTNER) != (partnerId != null)) {
                throw new IllegalArgumentException("partnerId é obrigatório só para PARTNER");
            }
            if (destination == SplitDestination.SALARIES) {
                throw new IllegalArgumentException("SALARIES não tem percentagem: indique os salários à parte");
            }
            if (professionalId != null && destination != SplitDestination.PROFESSIONALS) {
                throw new IllegalArgumentException("professionalId só é permitido em PROFESSIONALS");
            }
        }

        public Rule(SplitDestination destination, UUID partnerId, BigDecimal percentage) {
            this(destination, partnerId, null, percentage);
        }

        /** Percentagem própria de um profissional: fica fora da soma dos 100%. */
        public boolean isProfessionalOwn() {
            return professionalId != null;
        }
    }

    /** Adiantamentos do mês: por sócio e por profissional. */
    public record Advances(Map<UUID, BigDecimal> byPartner, Map<UUID, BigDecimal> byProfessional) {
        public static Advances none() {
            return new Advances(Map.of(), Map.of());
        }
    }

    public record Line(SplitDestination destination, UUID partnerId, UUID professionalId, BigDecimal baseAmount,
                       BigDecimal percentage, BigDecimal grossAmount, BigDecimal advances, BigDecimal netAmount) {
    }

    /**
     * @param lines    divisão da receita: a soma dos valores brutos é sempre igual à receita
     * @param salaries uma linha por profissional assalariado (bruto = salário do mês), fora da divisão
     */
    public record Result(BigDecimal revenue, List<Line> lines, List<Line> salaries) {

        public BigDecimal totalGross() {
            return lines.stream().map(Line::grossAmount).reduce(Money.ZERO, BigDecimal::add);
        }

        public BigDecimal grossOf(SplitDestination destination) {
            return lines.stream().filter(l -> l.destination() == destination).map(Line::grossAmount)
                    .reduce(Money.ZERO, BigDecimal::add);
        }

        public BigDecimal totalSalaries() {
            return salaries.stream().map(Line::grossAmount).reduce(Money.ZERO, BigDecimal::add);
        }
    }

    public static Result calculate(Map<UUID, BigDecimal> revenueByProfessional, List<Rule> rules, Advances advances) {
        return calculate(revenueByProfessional, rules, Map.of(), advances);
    }

    /** @param monthlySalaries salário mensal de cada profissional assalariado */
    public static Result calculate(Map<UUID, BigDecimal> revenueByProfessional, List<Rule> rules,
                                   Map<UUID, BigDecimal> monthlySalaries, Advances advances) {
        BigDecimal total = Money.ZERO.setScale(Money.SCALE);
        for (BigDecimal amount : revenueByProfessional.values()) {
            if (amount.signum() < 0) {
                throw new IllegalArgumentException("Receita negativa");
            }
            total = total.add(Money.normalize(amount));
        }
        List<Rule> shared = rules.stream().filter(r -> !r.isProfessionalOwn()).toList();
        BigDecimal sum = shared.stream().map(Rule::percentage).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (!shared.isEmpty() && sum.compareTo(Money.HUNDRED) != 0) {
            throw new IllegalArgumentException("As regras têm de somar 100%: " + sum);
        }
        final BigDecimal revenue = total;
        List<Line> lines = new ArrayList<>();

        // 1. Profissionais: percentagem sobre a produção individual (maior facturação primeiro)
        BigDecimal baseRate = shared.stream().filter(r -> r.destination() == SplitDestination.PROFESSIONALS)
                .map(Rule::percentage).findFirst().orElse(Money.ZERO);
        Map<UUID, BigDecimal> ownRates = new HashMap<>();
        rules.stream().filter(Rule::isProfessionalOwn).forEach(r -> ownRates.put(r.professionalId(), r.percentage()));
        // O que os profissionais com percentagem própria recebem a mais (positivo) ou a menos face à base
        BigDecimal ownDifference = Money.ZERO;
        Set<UUID> professionals = new LinkedHashSet<>();
        revenueByProfessional.entrySet().stream()
                .sorted(Map.Entry.<UUID, BigDecimal>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .forEach(e -> professionals.add(e.getKey()));
        advances.byProfessional().keySet().stream().sorted().forEach(professionals::add);
        BigDecimal salariedRevenue = Money.ZERO;
        for (UUID professionalId : professionals) {
            BigDecimal base = Money.normalize(revenueByProfessional.getOrDefault(professionalId, Money.ZERO));
            if (monthlySalaries.containsKey(professionalId)) {
                salariedRevenue = salariedRevenue.add(base);
                continue;
            }
            BigDecimal rate = ownRates.getOrDefault(professionalId, baseRate);
            if (base.signum() == 0 && !advances.byProfessional().containsKey(professionalId)) {
                continue;
            }
            Line line = line(SplitDestination.PROFESSIONALS, null, professionalId, base, rate,
                    advances.byProfessional().get(professionalId));
            lines.add(line);
            ownDifference = ownDifference.add(line.grossAmount().subtract(Money.percentage(base, baseRate)));
        }

        // 2. Salários: uma só parte, com a percentagem base sobre o que os assalariados facturaram
        if (!monthlySalaries.isEmpty()) {
            lines.add(line(SplitDestination.SALARIES, null, null, salariedRevenue, baseRate, null));
        }
        List<Line> salaries = monthlySalaries.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .map(e -> line(SplitDestination.SALARIES, null, e.getKey(), Money.normalize(e.getValue()),
                        Money.HUNDRED, advances.byProfessional().get(e.getKey())))
                .toList();

        // 3. Sócios: percentagem sobre a receita total, menos a diferença paga aos profissionais com percentagem
        // própria (os cêntimos de arredondamento vão para EXPENSES)
        BigDecimal partnersRate = shared.stream().filter(r -> r.destination() == SplitDestination.PARTNER)
                .map(Rule::percentage).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal partnersBase = partnersRate.signum() == 0 ? revenue
                : revenue.subtract(ownDifference.multiply(Money.HUNDRED).divide(partnersRate, Money.SCALE, Money.ROUNDING));
        Set<UUID> partnersWithRule = new LinkedHashSet<>();
        for (Rule rule : shared) {
            if (rule.destination() == SplitDestination.PARTNER) {
                partnersWithRule.add(rule.partnerId());
                lines.add(line(SplitDestination.PARTNER, rule.partnerId(), null, partnersBase, rule.percentage(),
                        advances.byPartner().get(rule.partnerId())));
            }
        }
        advances.byPartner().keySet().stream().filter(p -> !partnersWithRule.contains(p)).sorted()
                .forEach(p -> lines.add(line(SplitDestination.PARTNER, p, null, partnersBase, Money.ZERO,
                        advances.byPartner().get(p))));

        // 4. Renda
        shared.stream().filter(r -> r.destination() == SplitDestination.RENT).findFirst()
                .ifPresent(r -> lines.add(line(SplitDestination.RENT, null, null, revenue, r.percentage(), null)));

        // 5. Despesas, com a diferença de arredondamento
        BigDecimal expensesRate = shared.stream().filter(r -> r.destination() == SplitDestination.EXPENSES)
                .map(Rule::percentage).findFirst().orElse(Money.ZERO);
        BigDecimal expensesGross = Money.percentage(revenue, expensesRate);
        BigDecimal distributed = lines.stream().map(Line::grossAmount).reduce(Money.ZERO, BigDecimal::add)
                .add(expensesGross);
        BigDecimal roundingDifference = revenue.subtract(distributed);
        boolean hasExpensesRule = shared.stream().anyMatch(r -> r.destination() == SplitDestination.EXPENSES);
        if (hasExpensesRule || roundingDifference.signum() != 0) {
            BigDecimal gross = expensesGross.add(roundingDifference);
            lines.add(new Line(SplitDestination.EXPENSES, null, null, revenue, Money.normalize(expensesRate), gross,
                    Money.ZERO, gross));
        }

        lines.sort(Comparator.comparing(Line::destination));
        return new Result(revenue, List.copyOf(lines), salaries);
    }

    private static Line line(SplitDestination destination, UUID partnerId, UUID professionalId, BigDecimal base,
                             BigDecimal rate, BigDecimal advance) {
        BigDecimal gross = Money.percentage(base, rate);
        BigDecimal advances = Money.normalize(advance == null ? Money.ZERO : advance);
        return new Line(destination, partnerId, professionalId, base, Money.normalize(rate), gross, advances,
                gross.subtract(advances));
    }
}
