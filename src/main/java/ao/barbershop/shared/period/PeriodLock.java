package ao.barbershop.shared.period;

import java.time.YearMonth;

/**
 * Diz se um mês do tenant actual já está fechado (registos bloqueados).
 * Implementado pelo módulo closing; os módulos de registo (visits, expenses) só dependem desta interface.
 */
public interface PeriodLock {

    boolean isClosed(YearMonth period);
}
