package in.dishdash.payout.payout;

import in.dishdash.common.jpa.BaseEntity;
import in.dishdash.common.money.Money;
import in.dishdash.common.time.Times;
import in.dishdash.payout.account.BeneficiaryType;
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

/** Never edited through the entity: every change is a conditional update in {@link PayoutRepository}. */
@Entity
@Table(schema = "payouts", name = "payouts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payout extends BaseEntity {
    @Enumerated(EnumType.STRING)
    private BeneficiaryType beneficiaryType;

    private UUID beneficiaryId;
    private BigDecimal amount;
    private String currency = "INR";

    @Enumerated(EnumType.STRING)
    private PayoutStatus status = PayoutStatus.PROCESSING;

    /** The provider that created it, also after the setting changes. */
    private String provider;

    private String failureReason;
    private String bankReference;
    private Instant submittedAt;
    private Instant paidAt;
    private Instant createdAt = Times.now();

    Payout(BeneficiaryType type, UUID beneficiaryId, BigDecimal amount, String provider) {
        this.beneficiaryType = type;
        this.beneficiaryId = beneficiaryId;
        this.amount = amount;
        this.provider = provider;
    }

    String amountText() {
        return Money.format(amount);
    }
}
