package ao.barbershop.reports.api;

import ao.barbershop.reports.CashReport;
import ao.barbershop.reports.CashReportService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.YearMonth;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final CashReportService cash;
    private final Clock clock;

    public ReportController(CashReportService cash, Clock clock) {
        this.cash = cash;
        this.clock = clock;
    }

    /** Saldo em caixa acumulado até ao fim do mês (por omissão, o mês actual). */
    @GetMapping("/cash")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public CashReport cash(@RequestParam(required = false) YearMonth period) {
        return cash.cash(period == null ? YearMonth.now(clock) : period);
    }
}
