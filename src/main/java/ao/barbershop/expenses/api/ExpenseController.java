package ao.barbershop.expenses.api;

import ao.barbershop.expenses.Envelope;
import ao.barbershop.expenses.ExpenseService;
import ao.barbershop.expenses.ExpenseService.ExpenseInput;
import ao.barbershop.expenses.ExpenseView;
import ao.barbershop.shared.storage.ReceiptLink;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/expenses")
@PreAuthorize("hasAnyRole('PARTNER', 'MANAGER')")
public class ExpenseController {

    public record ExpenseRequest(
            @NotNull UUID categoryId,
            @NotBlank @Size(max = 200) String description,
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull LocalDate expenseDate,
            Envelope envelope,
            Boolean inCash) {

        ExpenseInput toInput() {
            return new ExpenseInput(categoryId, description, amount, expenseDate, envelope, Boolean.TRUE.equals(inCash));
        }
    }

    public record ReceiptUrlResponse(String url, long expiresInSeconds) {
    }

    private final ExpenseService service;
    private final Clock clock;

    public ExpenseController(ExpenseService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    /** Por omissão, as despesas do mês actual. */
    @GetMapping
    public List<ExpenseView> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) Envelope envelope) {
        YearMonth month = YearMonth.now(clock);
        return service.list(from == null ? month.atDay(1) : from, to == null ? month.atEndOfMonth() : to,
                categoryId, envelope);
    }

    @GetMapping("/{id}")
    public ExpenseView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseView create(@Valid @RequestBody ExpenseRequest request) {
        return service.create(request.toInput());
    }

    @PutMapping("/{id}")
    public ExpenseView update(@PathVariable UUID id, @Valid @RequestBody ExpenseRequest request) {
        return service.update(id, request.toInput());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    @PostMapping(path = "/{id}/receipt", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ExpenseView uploadReceipt(@PathVariable UUID id, @RequestPart("file") MultipartFile file) throws IOException {
        try (InputStream content = file.getInputStream()) {
            return service.attachReceipt(id, file.getOriginalFilename(), file.getContentType(), file.getSize(), content);
        }
    }

    /** URL pré-assinado (válido por poucos minutos) para ver o recibo. */
    @GetMapping("/{id}/receipt")
    public ReceiptUrlResponse receipt(@PathVariable UUID id) {
        ReceiptLink link = service.receiptLink(id);
        return new ReceiptUrlResponse(link.url(), link.validity().toSeconds());
    }
}
