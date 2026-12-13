package ao.barbershop.closing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.time.Instant;
import java.util.UUID;

@Embeddable
public class ClosingApproval {

    @Column(name = "partner_id", nullable = false)
    private UUID partnerId;

    @Column(name = "approved_at", nullable = false)
    private Instant approvedAt;

    protected ClosingApproval() {
    }

    ClosingApproval(UUID partnerId, Instant approvedAt) {
        this.partnerId = partnerId;
        this.approvedAt = approvedAt;
    }

    public UUID getPartnerId() { return partnerId; }
    public Instant getApprovedAt() { return approvedAt; }
}
