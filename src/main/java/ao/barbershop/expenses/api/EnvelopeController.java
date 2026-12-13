package ao.barbershop.expenses.api;

import ao.barbershop.expenses.EnvelopeBalance;
import ao.barbershop.expenses.EnvelopeService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.YearMonth;
import java.util.List;

@RestController
@RequestMapping("/api/v1/envelopes")
@PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
public class EnvelopeController {

    private final EnvelopeService service;
    private final Clock clock;

    public EnvelopeController(EnvelopeService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    /** Saldo de cada envelope no mês: inicial, entradas, saídas e final (negative = alerta). */
    @GetMapping
    public List<EnvelopeBalance> balances(@RequestParam(required = false) YearMonth period) {
        return service.balances(period == null ? YearMonth.now(clock) : period);
    }
}
