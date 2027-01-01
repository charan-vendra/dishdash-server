package in.dishdash.payment.payment;

import in.dishdash.common.jpa.BaseEntity;
import in.dishdash.common.money.Money;
import in.dishdash.common.time.Times;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Never edited through the entity: every change is a conditional update in {@link PaymentRepository}. */
@Entity
@Table(schema = "payments", name = "payments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment extends BaseEntity {
    private UUID orderId;
    private UUID customerId;
    private BigDecimal amount;
    private String currency = "INR";
    private String provider;
    /** Our transaction reference at the gateway. */
    private String providerRef;

    @Enumerated(EnumType.STRING)
    private PaymentStatus status = PaymentStatus.CREATED;

    private String failureReason;
    private String gatewayPaymentId;
    private String intentUri;
    private String refundToken;
    private Instant refundRequestedAt;
    private Instant settledAt;
    private Instant createdAt = Times.now();

    @Column(insertable = false, updatable = false)
    private Instant updatedAt;

    public Payment(
            UUID orderId, UUID customerId, String amount, String provider, String providerRef, String intentUri) {
        this.orderId = orderId;
        this.customerId = customerId;
        this.amount = new BigDecimal(amount);
        this.provider = provider;
        this.providerRef = providerRef;
        this.intentUri = intentUri;
    }

    public String amountText() {
        return Money.format(amount);
    }
}
