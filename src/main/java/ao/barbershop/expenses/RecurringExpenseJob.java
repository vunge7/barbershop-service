package ao.barbershop.expenses;

import ao.barbershop.company.UserService;
import ao.barbershop.shared.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.YearMonth;
import java.util.UUID;

/**
 * Gera as despesas recorrentes do mês, para todos os tenants activos. Corre todos os dias (é idempotente):
 * as que ficaram por gerar por falta de saldo são criadas assim que o envelope tiver saldo.
 * Também corre no arranque (recupera o mês se o servidor estava parado).
 */
@Component
class RecurringExpenseJob {

    private static final Logger log = LoggerFactory.getLogger(RecurringExpenseJob.class);

    private final RecurringExpenseService service;
    private final UserService users;
    private final Clock clock;
    private final boolean runOnStartup;

    RecurringExpenseJob(RecurringExpenseService service, UserService users, Clock clock,
                        @Value("${app.recurring-expenses.run-on-startup:true}") boolean runOnStartup) {
        this.service = service;
        this.users = users;
        this.clock = clock;
        this.runOnStartup = runOnStartup;
    }

    @EventListener(ApplicationReadyEvent.class)
    void onStartup() {
        if (runOnStartup) {
            run();
        }
    }

    @Scheduled(cron = "${app.recurring-expenses.cron:0 5 0 * * *}", zone = "${app.zone}")
    void run() {
        YearMonth period = YearMonth.now(clock);
        for (UUID tenantId : users.activeTenantIds()) {
            try {
                RecurringExpenseService.GenerateResult result = TenantContext.callAs(tenantId, () -> service.generate(period));
                if (result.created() > 0) {
                    log.info("Tenant {}: {} despesa(s) recorrente(s) criada(s) para {}", tenantId, result.created(), period);
                }
                if (result.skipped() > 0) {
                    log.info("Tenant {}: {} despesa(s) recorrente(s) por gerar em {} por falta de saldo", tenantId,
                            result.skipped(), period);
                }
            } catch (RuntimeException e) {
                log.error("Falha ao gerar despesas recorrentes do tenant {} para {}", tenantId, period, e);
            }
        }
    }
}
