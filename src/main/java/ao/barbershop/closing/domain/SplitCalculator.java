package ao.barbershop.closing.domain;

import ao.barbershop.shared.money.Money;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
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
 *   <li>PROFESSIONALS: cada profissional recebe a percentagem sobre o que ele próprio facturou.</li>
 *   <li>PARTNER, EXPENSES, RENT: percentagem sobre a receita total.</li>
 *   <li>Arredondamento HALF_EVEN a 2 casas em cada linha; a diferença vai para EXPENSES, de modo que
 *       a soma das linhas é sempre igual à receita.</li>
 *   <li>Adiantamentos são descontados na linha da própria pessoa (como sócio ou como profissional).
 *       Quem tem adiantamentos mas não tem parte no mês recebe uma linha a zero, com líquido negativo.</li>
 * </ul>
 */
public final class SplitCalculator {

    private SplitCalculator() {
    }

    public record Rule(SplitDestination destination, UUID partnerId, BigDecimal percentage) {
        public Rule {
            Objects.requireNonNull(destination);
            Objects.requireNonNull(percentage);
            if ((destination == SplitDestination.PARTNER) != (partnerId != null)) {
                throw new IllegalArgumentException("partnerId é obrigatório só para PARTNER");
            }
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

    public record Result(BigDecimal revenue, List<Line> lines) {

        public BigDecimal totalGross() {
            return lines.stream().map(Line::grossAmount).reduce(Money.ZERO, BigDecimal::add);
        }

        public BigDecimal grossOf(SplitDestination destination) {
            return lines.stream().filter(l -> l.destination() == destination).map(Line::grossAmount)
                    .reduce(Money.ZERO, BigDecimal::add);
        }
    }

    public static Result calculate(Map<UUID, BigDecimal> revenueByProfessional, List<Rule> rules, Advances advances) {
        BigDecimal total = Money.ZERO.setScale(Money.SCALE);
        for (BigDecimal amount : revenueByProfessional.values()) {
            if (amount.signum() < 0) {
                throw new IllegalArgumentException("Receita negativa");
            }
            total = total.add(Money.normalize(amount));
        }
        BigDecimal sum = rules.stream().map(Rule::percentage).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (!rules.isEmpty() && sum.compareTo(Money.HUNDRED) != 0) {
            throw new IllegalArgumentException("As regras têm de somar 100%: " + sum);
        }
        final BigDecimal revenue = total;
        List<Line> lines = new ArrayList<>();

        // 1. Profissionais: percentagem sobre a produção individual (maior facturação primeiro)
        BigDecimal professionalsRate = rules.stream().filter(r -> r.destination() == SplitDestination.PROFESSIONALS)
                .map(Rule::percentage).findFirst().orElse(null);
        Set<UUID> professionals = new LinkedHashSet<>();
        revenueByProfessional.entrySet().stream()
                .sorted(Map.Entry.<UUID, BigDecimal>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .forEach(e -> professionals.add(e.getKey()));
        advances.byProfessional().keySet().stream().sorted().forEach(professionals::add);
        for (UUID professionalId : professionals) {
            BigDecimal base = Money.normalize(revenueByProfessional.getOrDefault(professionalId, Money.ZERO));
            BigDecimal rate = professionalsRate == null ? Money.ZERO : professionalsRate;
            if (base.signum() == 0 && !advances.byProfessional().containsKey(professionalId)) {
                continue;
            }
            lines.add(line(SplitDestination.PROFESSIONALS, null, professionalId, base, rate,
                    advances.byProfessional().get(professionalId)));
        }

        // 2. Sócios: percentagem sobre a receita total
        Set<UUID> partnersWithRule = new LinkedHashSet<>();
        for (Rule rule : rules) {
            if (rule.destination() == SplitDestination.PARTNER) {
                partnersWithRule.add(rule.partnerId());
                lines.add(line(SplitDestination.PARTNER, rule.partnerId(), null, revenue, rule.percentage(),
                        advances.byPartner().get(rule.partnerId())));
            }
        }
        advances.byPartner().keySet().stream().filter(p -> !partnersWithRule.contains(p)).sorted()
                .forEach(p -> lines.add(line(SplitDestination.PARTNER, p, null, revenue, Money.ZERO,
                        advances.byPartner().get(p))));

        // 3. Renda
        rules.stream().filter(r -> r.destination() == SplitDestination.RENT).findFirst()
                .ifPresent(r -> lines.add(line(SplitDestination.RENT, null, null, revenue, r.percentage(), null)));

        // 4. Despesas, com a diferença de arredondamento
        BigDecimal expensesRate = rules.stream().filter(r -> r.destination() == SplitDestination.EXPENSES)
                .map(Rule::percentage).findFirst().orElse(Money.ZERO);
        BigDecimal expensesGross = Money.percentage(revenue, expensesRate);
        BigDecimal distributed = lines.stream().map(Line::grossAmount).reduce(Money.ZERO, BigDecimal::add)
                .add(expensesGross);
        BigDecimal roundingDifference = revenue.subtract(distributed);
        boolean hasExpensesRule = rules.stream().anyMatch(r -> r.destination() == SplitDestination.EXPENSES);
        if (hasExpensesRule || roundingDifference.signum() != 0) {
            BigDecimal gross = expensesGross.add(roundingDifference);
            lines.add(new Line(SplitDestination.EXPENSES, null, null, revenue, Money.normalize(expensesRate), gross,
                    Money.ZERO, gross));
        }

        lines.sort(Comparator.comparing(Line::destination));
        return new Result(revenue, List.copyOf(lines));
    }

    private static Line line(SplitDestination destination, UUID partnerId, UUID professionalId, BigDecimal base,
                             BigDecimal rate, BigDecimal advance) {
        BigDecimal gross = Money.percentage(base, rate);
        BigDecimal advances = Money.normalize(advance == null ? Money.ZERO : advance);
        return new Line(destination, partnerId, professionalId, base, Money.normalize(rate), gross, advances,
                gross.subtract(advances));
    }
}
