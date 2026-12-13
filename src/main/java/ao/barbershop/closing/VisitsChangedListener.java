package ao.barbershop.closing;

import ao.barbershop.shared.error.BusinessRuleException;
import ao.barbershop.visits.VisitsChangedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Mantém o fecho do mês actualizado quando os atendimentos mudam. Corre depois do commit: uma falha no
 * recálculo nunca desfaz o atendimento (o fecho pode sempre ser recalculado à mão).
 */
@Component
class VisitsChangedListener {

    private static final Logger log = LoggerFactory.getLogger(VisitsChangedListener.class);

    private final MonthlyClosingService closings;

    VisitsChangedListener(MonthlyClosingService closings) {
        this.closings = closings;
    }

    @TransactionalEventListener
    void onVisitsChanged(VisitsChangedEvent event) {
        try {
            closings.recalculateIfOpen(event.period());
        } catch (BusinessRuleException e) {
            // Ex.: ainda não há regras de divisão em vigor; não é um erro técnico
            log.info("Fecho de {} não recalculado automaticamente: {}", event.period(), e.getMessage());
        } catch (RuntimeException e) {
            log.warn("Falha ao recalcular automaticamente o fecho de {}", event.period(), e);
        }
    }
}
