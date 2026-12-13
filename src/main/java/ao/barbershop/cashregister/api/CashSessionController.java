package ao.barbershop.cashregister.api;

import ao.barbershop.cashregister.CashDayView;
import ao.barbershop.cashregister.CashRegisterService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Caixa diário: o relatório do dia, a abertura, o fecho e a reabertura (só gerente ou sócio). */
@RestController
@RequestMapping("/api/v1/cash-sessions")
@PreAuthorize("hasAnyRole('PARTNER', 'MANAGER', 'CASHIER')")
public class CashSessionController {

    public record OpenRequest(
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal openingFloat) {
    }

    public record CloseRequest(
            @NotNull @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal countedCash,
            @Size(max = 500) String notes) {
    }

    public record ReopenRequest(@NotBlank @Size(max = 500) String reason) {
    }

    private final CashRegisterService service;

    public CashSessionController(CashRegisterService service) {
        this.service = service;
    }

    @GetMapping("/{date}")
    public CashDayView day(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.day(date);
    }

    @PostMapping("/{date}/open")
    public CashDayView open(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                            @Valid @RequestBody OpenRequest request) {
        return service.open(date, request.openingFloat());
    }

    @PostMapping("/{date}/close")
    public CashDayView close(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                             @Valid @RequestBody CloseRequest request) {
        return service.close(date, request.countedCash(), request.notes());
    }

    @PostMapping("/{date}/reopen")
    @PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
    public CashDayView reopen(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                              @Valid @RequestBody ReopenRequest request) {
        return service.reopen(date, request.reason());
    }
}
