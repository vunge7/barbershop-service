package ao.barbershop.shared.period;

import java.time.LocalDate;

/**
 * Diz se um dia do tenant actual já tem o caixa fechado (registos desse dia bloqueados).
 * Implementado pelo módulo cashregister; os módulos de registo só dependem desta interface.
 */
public interface DayLock {

    boolean isClosed(LocalDate date);
}
