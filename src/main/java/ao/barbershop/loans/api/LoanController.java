package ao.barbershop.loans.api;

import ao.barbershop.expenses.Envelope;
import ao.barbershop.loans.LoanService;
import ao.barbershop.loans.LoanService.LoanInput;
import ao.barbershop.loans.LoanService.LoanView;
import ao.barbershop.loans.LoanService.RepaymentView;
import ao.barbershop.loans.LoanStatus;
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
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/loans")
@PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
public class LoanController {

    /** Credor: partnerId (sócio) ou lenderName (terceiro), só um. Envelope por omissão: EXPENSES. */
    public record LoanRequest(
            UUID partnerId,
            @Size(max = 120) String lenderName,
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull LocalDate loanDate,
            Envelope envelope,
            @Size(max = 200) String description,
            Boolean inCash) {
    }

    public record RepaymentRequest(
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull LocalDate repaymentDate,
            @Size(max = 200) String description,
            Boolean inCash) {
    }

    private final LoanService service;

    public LoanController(LoanService service) {
        this.service = service;
    }

    @GetMapping
    public List<LoanView> list(@RequestParam(required = false) LoanStatus status) {
        return service.list(status);
    }

    @GetMapping("/{id}")
    public LoanView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LoanView create(@Valid @RequestBody LoanRequest request) {
        return service.create(new LoanInput(request.partnerId(), request.lenderName(), request.amount(),
                request.loanDate(), request.envelope(), request.description(), Boolean.TRUE.equals(request.inCash())));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    @PostMapping("/{id}/repayments")
    @ResponseStatus(HttpStatus.CREATED)
    public RepaymentView repay(@PathVariable UUID id, @Valid @RequestBody RepaymentRequest request) {
        return service.repay(id, request.amount(), request.repaymentDate(), request.description(),
                Boolean.TRUE.equals(request.inCash()));
    }

    @DeleteMapping("/{id}/repayments/{repaymentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRepayment(@PathVariable UUID id, @PathVariable UUID repaymentId) {
        service.deleteRepayment(id, repaymentId);
    }
}
