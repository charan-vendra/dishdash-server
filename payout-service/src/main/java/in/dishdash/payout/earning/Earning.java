package in.dishdash.payout.earning;

import in.dishdash.common.jpa.BaseEntity;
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

/** One side's share of one delivered order. {@code payoutId} is null while it is still owed. */
@Entity
@Table(schema = "payouts", name = "earnings")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Earning extends BaseEntity {
    private UUID orderId;
    private int orderNumber;

    @Enumerated(EnumType.STRING)
    private BeneficiaryType beneficiaryType;

    private UUID beneficiaryId;
    private BigDecimal gross;
    private BigDecimal commissionPercent;
    private BigDecimal commission;
    private BigDecimal net;
    private UUID payoutId;
    private Instant createdAt = Times.now();

    Earning(UUID orderId, int orderNumber, BeneficiaryType type, UUID beneficiaryId, BigDecimal percent, Split split) {
        this.orderId = orderId;
        this.orderNumber = orderNumber;
        this.beneficiaryType = type;
        this.beneficiaryId = beneficiaryId;
        this.commissionPercent = percent;
        this.gross = split.gross();
        this.commission = split.commission();
        this.net = split.net();
    }
}
