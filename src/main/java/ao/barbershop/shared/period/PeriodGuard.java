package ao.barbershop.shared.period;

import ao.barbershop.shared.error.BusinessRuleException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

/** Converte datas em períodos (YYYY-MM, fuso do negócio) e recusa alterações em meses fechados. */
@Component
public class PeriodGuard {

    private final List<PeriodLock> locks;
    private final ZoneId zone;

    public PeriodGuard(List<PeriodLock> locks, @Value("${app.zone}") String zone) {
        this.locks = locks;
        this.zone = ZoneId.of(zone);
    }

    public ZoneId zone() {
        return zone;
    }

    public YearMonth periodOf(Instant instant) {
        return YearMonth.from(instant.atZone(zone));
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

    public void checkOpen(YearMonth period) {
        if (isClosed(period)) {
            throw new BusinessRuleException("O mês " + period + " já está fechado. "
                    + "Correcções entram como ajuste no mês seguinte.");
        }
    }

    public void checkOpen(Instant instant) {
        checkOpen(periodOf(instant));
    }

    public void checkOpen(LocalDate date) {
        checkOpen(YearMonth.from(date));
    }
}
