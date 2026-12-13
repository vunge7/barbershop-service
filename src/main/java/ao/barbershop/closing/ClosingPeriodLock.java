package ao.barbershop.closing;

import ao.barbershop.closing.domain.ClosingStatus;
import ao.barbershop.closing.infra.MonthlyClosingRepository;
import ao.barbershop.shared.error.BusinessRuleException;
import ao.barbershop.shared.period.PeriodLock;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;

/** Um mês com fecho CLOSED fica bloqueado; as regras de divisão novas só podem começar depois dele. */
@Component
class ClosingPeriodLock implements PeriodLock, SplitRuleService.PeriodGuard {

    private final MonthlyClosingRepository closings;

    ClosingPeriodLock(MonthlyClosingRepository closings) {
        this.closings = closings;
    }

    @Override
    public boolean isClosed(YearMonth period) {
        return closings.existsByPeriodAndStatus(period, ClosingStatus.CLOSED);
    }

    @Override
    public void checkRulesCanStartOn(LocalDate validFrom) {
        closings.findFirstByStatusOrderByPeriodDesc(ClosingStatus.CLOSED).ifPresent(last -> {
            if (!validFrom.isAfter(last.getPeriod().atEndOfMonth())) {
                throw new BusinessRuleException("O mês " + last.getPeriod() + " já está fechado; "
                        + "as novas regras só podem começar depois dele.");
            }
        });
    }
}
