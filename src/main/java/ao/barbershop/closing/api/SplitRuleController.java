package ao.barbershop.closing.api;

import ao.barbershop.closing.SplitRuleService;
import ao.barbershop.closing.SplitRuleService.RuleInput;
import ao.barbershop.closing.SplitRuleService.RuleSet;
import ao.barbershop.closing.domain.SplitDestination;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/split-rules")
@PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
public class SplitRuleController {

    /** percentage em todos os destinos, excepto SALARIES, que leva amount (salário mensal); valida o serviço. */
    public record RuleRequest(
            @NotNull SplitDestination destination,
            UUID partnerId,
            UUID professionalId,
            @DecimalMin(value = "0.00", inclusive = false) @DecimalMax("100.00")
            @Digits(integer = 3, fraction = 2) BigDecimal percentage,
            @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 12, fraction = 2) BigDecimal amount) {
    }

    public record RuleSetRequest(@NotNull LocalDate validFrom, @NotEmpty List<@Valid @NotNull RuleRequest> rules) {
    }

    private final SplitRuleService service;
    private final Clock clock;

    public SplitRuleController(SplitRuleService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    /** Regras em vigor na data indicada (por omissão, hoje). */
    @GetMapping
    public RuleSet inForce(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.inForce(date == null ? LocalDate.now(clock) : date);
    }

    @GetMapping("/history")
    public List<RuleSet> history() {
        return service.history();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RuleSet create(@Valid @RequestBody RuleSetRequest request) {
        return service.createRuleSet(request.validFrom(), request.rules().stream()
                .map(r -> new RuleInput(r.destination(), r.partnerId(), r.professionalId(), r.percentage(), r.amount()))
                .toList());
    }
}
