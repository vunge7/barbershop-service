package ao.barbershop.closing.api;

import ao.barbershop.closing.AdvanceService;
import ao.barbershop.closing.AdvanceService.AdvanceView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/advances")
@PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
public class AdvanceController {

    public record AdvanceRequest(
            UUID partnerId,
            UUID professionalId,
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull LocalDate advanceDate,
            @Size(max = 200) String description,
            Boolean inCash) {
    }

    private final AdvanceService service;
    private final Clock clock;

    public AdvanceController(AdvanceService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @GetMapping
    public List<AdvanceView> list(@RequestParam(required = false) YearMonth period) {
        return service.list(period == null ? YearMonth.now(clock) : period);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdvanceView create(@Valid @RequestBody AdvanceRequest request) {
        return service.create(request.partnerId(), request.professionalId(), request.amount(), request.advanceDate(),
                request.description(), Boolean.TRUE.equals(request.inCash()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }
}
