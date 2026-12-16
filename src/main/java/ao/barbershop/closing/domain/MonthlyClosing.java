package ao.barbershop.closing.domain;

import ao.barbershop.shared.error.BusinessRuleException;
import ao.barbershop.shared.error.ConflictException;
import ao.barbershop.shared.money.Money;
import ao.barbershop.shared.tenant.TenantEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/** Fecho de um mês: OPEN -> PENDING_APPROVAL -> CLOSED. */
@Entity
@Table(name = "monthly_closing")
public class MonthlyClosing extends TenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private YearMonth period;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal revenue = Money.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ClosingStatus status = ClosingStatus.OPEN;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "rules_snapshot")
    private String rulesSnapshot;

    @Column(name = "calculated_at")
    private Instant calculatedAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Version
    private int version;

    @OneToMany(mappedBy = "closing", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ClosingLine> lines = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "closing_approval", joinColumns = @JoinColumn(name = "closing_id"))
    private List<ClosingApproval> approvals = new ArrayList<>();

    protected MonthlyClosing() {
    }

    public MonthlyClosing(YearMonth period) {
        this.period = period;
    }

    /** (Re)calcula: substitui as linhas sem duplicar. Num fecho pendente, volta a OPEN e limpa as aprovações. */
    public void applyCalculation(SplitCalculator.Result result, String rulesSnapshot, Instant now) {
        ensureNotClosed();
        lines.clear();
        allLines(result).forEach(line -> lines.add(new ClosingLine(this, line)));
        this.revenue = result.revenue();
        this.rulesSnapshot = rulesSnapshot;
        this.calculatedAt = now;
        if (status == ClosingStatus.PENDING_APPROVAL) {
            status = ClosingStatus.OPEN;
            submittedAt = null;
            approvals.clear();
        }
    }

    public void submit(Instant now) {
        if (status != ClosingStatus.OPEN) {
            throw new BusinessRuleException("Só um fecho em aberto pode ser submetido para aprovação.");
        }
        if (calculatedAt == null) {
            throw new BusinessRuleException("Calcule o fecho antes de o submeter.");
        }
        status = ClosingStatus.PENDING_APPROVAL;
        submittedAt = now;
    }

    /** Regista a aprovação do sócio; fecha o mês quando todos os sócios indicados aprovaram. */
    public void approve(UUID partnerId, Set<UUID> requiredPartners, Instant now) {
        if (status != ClosingStatus.PENDING_APPROVAL) {
            throw new BusinessRuleException("Este fecho não está à espera de aprovação.");
        }
        if (hasApproved(partnerId)) {
            throw new ConflictException("Já aprovou este fecho.");
        }
        approvals.add(new ClosingApproval(partnerId, now));
        if (approvals.stream().map(ClosingApproval::getPartnerId).toList().containsAll(requiredPartners)) {
            status = ClosingStatus.CLOSED;
            closedAt = now;
        }
    }

    public boolean hasApproved(UUID partnerId) {
        return approvals.stream().anyMatch(a -> a.getPartnerId().equals(partnerId));
    }

    /** Verdadeiro se as linhas gravadas coincidem com um novo cálculo. */
    public boolean matches(SplitCalculator.Result result) {
        List<SplitCalculator.Line> calculated = allLines(result);
        if (result.revenue().compareTo(revenue) != 0 || calculated.size() != lines.size()) {
            return false;
        }
        List<ClosingLine> remaining = new ArrayList<>(lines);
        for (SplitCalculator.Line line : calculated) {
            ClosingLine match = remaining.stream().filter(l -> l.sameAs(line)).findFirst().orElse(null);
            if (match == null) {
                return false;
            }
            remaining.remove(match);
        }
        return true;
    }

    /** As linhas da divisão e, a seguir, os salários por pessoa. */
    private static List<SplitCalculator.Line> allLines(SplitCalculator.Result result) {
        return Stream.concat(result.lines().stream(), result.salaries().stream()).toList();
    }

    private void ensureNotClosed() {
        if (status == ClosingStatus.CLOSED) {
            throw new BusinessRuleException("O mês " + period + " já está fechado e não pode ser recalculado.");
        }
    }

    public UUID getId() { return id; }
    public YearMonth getPeriod() { return period; }
    public BigDecimal getRevenue() { return revenue; }
    public ClosingStatus getStatus() { return status; }
    public String getRulesSnapshot() { return rulesSnapshot; }
    public Instant getCalculatedAt() { return calculatedAt; }
    public Instant getSubmittedAt() { return submittedAt; }
    public Instant getClosedAt() { return closedAt; }
    public List<ClosingLine> getLines() { return List.copyOf(lines); }
    public List<ClosingApproval> getApprovals() { return List.copyOf(approvals); }
}
