package ao.barbershop.cashregister.infra;

import ao.barbershop.cashregister.domain.CashSession;
import ao.barbershop.cashregister.domain.CashSessionStatus;
import ao.barbershop.shared.persistence.TenantRepository;

import java.time.LocalDate;
import java.util.Optional;

public interface CashSessionRepository extends TenantRepository<CashSession> {

    Optional<CashSession> findByBusinessDate(LocalDate businessDate);

    boolean existsByBusinessDateAndStatus(LocalDate businessDate, CashSessionStatus status);

    /** O último caixa fechado antes de uma data: a sua contagem sugere o fundo de troco seguinte. */
    Optional<CashSession> findFirstByStatusAndBusinessDateBeforeOrderByBusinessDateDesc(CashSessionStatus status,
                                                                                       LocalDate date);
}
