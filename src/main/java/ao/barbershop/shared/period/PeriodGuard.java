package ao.barbershop.shared.period;

import ao.barbershop.shared.error.BusinessRuleException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Converte datas em períodos (YYYY-MM, fuso do negócio) e recusa alterações em meses fechados
 * e em dias com o caixa fechado.
 */
@Component
public class PeriodGuard {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final List<PeriodLock> locks;
    private final List<DayLock> dayLocks;
    private final ZoneId zone;

    public PeriodGuard(List<PeriodLock> locks, List<DayLock> dayLocks, @Value("${app.zone}") String zone) {
        this.locks = locks;
        this.dayLocks = dayLocks;
        this.zone = ZoneId.of(zone);
    }

    public ZoneId zone() {
        return zone;
    }

    public YearMonth periodOf(Instant instant) {
        return YearMonth.from(instant.atZone(zone));
    }

    public LocalDate dateOf(Instant instant) {
        return instant.atZone(zone).toLocalDate();
    }

    public Instant startOf(YearMonth period) {
        return period.atDay(1).atStartOfDay(zone).toInstant();
    }

    public Instant startOf(LocalDate date) {
        return date.atStartOfDay(zone).toInstant();
    }

    public boolean isClosed(YearMonth period) {
        return locks.stream().anyMatch(lock -> lock.isClosed(period));
    }

    public boolean isClosed(LocalDate date) {
        return dayLocks.stream().anyMatch(lock -> lock.isClosed(date));
    }

    public void checkOpen(YearMonth period) {
        if (isClosed(period)) {
            throw new BusinessRuleException("O mês " + period + " já está fechado. "
                    + "Correcções entram como ajuste no mês seguinte.");
        }
    }

    /** Mês e dia (caixa) do instante têm de estar abertos. */
    public void checkOpen(Instant instant) {
        checkOpen(dateOf(instant));
    }

    /** Mês e dia (caixa) da data têm de estar abertos. */
    public void checkOpen(LocalDate date) {
        checkOpen(YearMonth.from(date));
        checkDayOpen(date);
    }

    public void checkDayOpen(LocalDate date) {
        if (isClosed(date)) {
            throw new BusinessRuleException("O caixa do dia " + DAY.format(date) + " já está fechado. "
                    + "Peça a um gerente ou sócio para o reabrir.");
        }
    }
}
