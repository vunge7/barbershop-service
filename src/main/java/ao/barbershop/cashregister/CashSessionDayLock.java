package ao.barbershop.cashregister;

import ao.barbershop.cashregister.domain.CashSessionStatus;
import ao.barbershop.cashregister.infra.CashSessionRepository;
import ao.barbershop.shared.period.DayLock;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/** Um dia com o caixa CLOSED fica bloqueado até ser reaberto. */
@Component
class CashSessionDayLock implements DayLock {

    private final CashSessionRepository sessions;

    CashSessionDayLock(CashSessionRepository sessions) {
        this.sessions = sessions;
    }

    @Override
    public boolean isClosed(LocalDate date) {
        return sessions.existsByBusinessDateAndStatus(date, CashSessionStatus.CLOSED);
    }
}
