package ao.barbershop.cashregister.domain;

import ao.barbershop.shared.error.BusinessRuleException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CashSessionTest {

    private final UUID user = UUID.randomUUID();
    private final Instant now = Instant.parse("2026-04-15T19:00:00Z");

    private CashSession opened(String openingFloat) {
        return new CashSession(LocalDate.of(2026, 4, 15), new BigDecimal(openingFloat), user, now);
    }

    @Test
    void closingWithoutDifferenceNeedsNoNotes() {
        CashSession session = opened("5000");
        session.close(new BigDecimal("12000"), new BigDecimal("12000.00"), " ", user, now);

        assertThat(session.getStatus()).isEqualTo(CashSessionStatus.CLOSED);
        assertThat(session.getDifference()).isEqualByComparingTo("0.00");
        assertThat(session.getClosingNotes()).isNull();
    }

    @Test
    void shortageAndSurplusNeedNotes() {
        CashSession shortage = opened("0");
        assertThatThrownBy(() -> shortage.close(new BigDecimal("900"), new BigDecimal("1000"), null, user, now))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("-100,00");
        shortage.close(new BigDecimal("900"), new BigDecimal("1000"), "Troco dado a mais", user, now);
        assertThat(shortage.getDifference()).isEqualByComparingTo("-100.00");

        CashSession surplus = opened("0");
        surplus.close(new BigDecimal("1000.50"), new BigDecimal("1000"), "Gorjeta", user, now);
        assertThat(surplus.getDifference()).isEqualByComparingTo("0.50");
        assertThat(surplus.getDifference().scale()).isEqualTo(2);
    }

    @Test
    void closeOnlyOnceAndReopenClearsTheCount() {
        CashSession session = opened("100");
        session.close(new BigDecimal("100"), new BigDecimal("100"), null, user, now);
        assertThatThrownBy(() -> session.close(new BigDecimal("100"), new BigDecimal("100"), null, user, now))
                .isInstanceOf(BusinessRuleException.class);

        session.reopen();
        assertThat(session.getStatus()).isEqualTo(CashSessionStatus.OPEN);
        assertThat(session.getCountedCash()).isNull();
        assertThat(session.getExpectedCash()).isNull();
        assertThat(session.getDifference()).isNull();
        assertThat(session.getClosedAt()).isNull();
        assertThat(session.getOpeningFloat()).isEqualByComparingTo("100.00");
        assertThatThrownBy(session::reopen).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void openingFloatCannotBeNegative() {
        assertThatThrownBy(() -> opened("-1")).isInstanceOf(BusinessRuleException.class);
    }
}
