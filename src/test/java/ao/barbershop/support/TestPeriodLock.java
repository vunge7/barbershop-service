package ao.barbershop.support;

import ao.barbershop.shared.period.PeriodLock;
import ao.barbershop.shared.tenant.TenantContext;

import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** PeriodLock controlado pelos testes: permite marcar um mês de um tenant como fechado. */
public class TestPeriodLock implements PeriodLock {

    private final Set<String> closed = ConcurrentHashMap.newKeySet();

    public void close(UUID tenantId, YearMonth period) {
        closed.add(tenantId + "/" + period);
    }

    @Override
    public boolean isClosed(YearMonth period) {
        return TenantContext.current().map(t -> closed.contains(t + "/" + period)).orElse(false);
    }
}
