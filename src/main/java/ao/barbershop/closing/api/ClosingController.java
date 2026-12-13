package ao.barbershop.closing.api;

import ao.barbershop.closing.ClosingView;
import ao.barbershop.closing.MonthlyClosingService;
import ao.barbershop.closing.MonthlyClosingService.ClosingSummary;
import ao.barbershop.closing.StatementView;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/closings")
public class ClosingController {

    private final MonthlyClosingService service;

    public ClosingController(MonthlyClosingService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public List<ClosingSummary> list() {
        return service.list();
    }

    /** Fecho do mês; se ainda não foi calculado devolve uma pré-visualização (provisional = true). */
    @GetMapping("/{period}")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public ClosingView get(@PathVariable YearMonth period) {
        return service.get(period);
    }

    @PostMapping("/{period}/calculate")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public ClosingView calculate(@PathVariable YearMonth period) {
        return service.calculate(period);
    }

    @PostMapping("/{period}/submit")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public ClosingView submit(@PathVariable YearMonth period) {
        return service.submit(period);
    }

    @PostMapping("/{period}/approve")
    @PreAuthorize("hasRole('PARTNER')")
    public ClosingView approve(@PathVariable YearMonth period) {
        return service.approve(period);
    }

    @PostMapping("/{period}/lines/{lineId}/pay")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public ClosingView pay(@PathVariable YearMonth period, @PathVariable UUID lineId) {
        return service.markLinePaid(period, lineId);
    }

    /** O que cada sócio e profissional recebe no mês. */
    @GetMapping("/{period}/statement")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public StatementView statement(@PathVariable YearMonth period) {
        return service.statement(period, false);
    }

    /** Só as linhas do utilizador autenticado (qualquer papel). */
    @GetMapping("/{period}/my-statement")
    public StatementView myStatement(@PathVariable YearMonth period) {
        return service.statement(period, true);
    }
}
