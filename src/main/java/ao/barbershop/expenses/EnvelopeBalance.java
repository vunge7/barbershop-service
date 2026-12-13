package ao.barbershop.expenses;

import java.math.BigDecimal;
import java.time.YearMonth;

/** Saldo de um envelope num mês: saldo inicial + entradas - saídas = saldo final. Alerta se negativo. */
public record EnvelopeBalance(Envelope envelope, YearMonth period, BigDecimal openingBalance, BigDecimal ins,
                              BigDecimal outs, BigDecimal balance, boolean negative) {
}
