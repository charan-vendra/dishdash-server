package in.dishdash.payout.account;

import in.dishdash.common.jpa.BaseEntity;
import in.dishdash.common.time.Times;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Where a restaurant or delivery partner is paid. */
@Entity
@Table(schema = "payouts", name = "payout_accounts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayoutAccount extends BaseEntity {
    @Enumerated(EnumType.STRING)
    private BeneficiaryType beneficiaryType;

    private UUID beneficiaryId;
    private String holderName;

    @Enumerated(EnumType.STRING)
    private PayoutMethod method;

    /** Encrypted. The API shows only {@code accountLast4}. */
    private String accountNumberEnc;

    @Column(name = "account_last4")
    private String accountLast4;

    private String ifsc;
    private String upiId;

    @Enumerated(EnumType.STRING)
    private AccountStatus status;

    private String statusReason;
    private UUID reviewedBy;
    private Instant reviewedAt;
    private Instant createdAt = Times.now();

    PayoutAccount(BeneficiaryType type, UUID beneficiaryId) {
        this.beneficiaryType = type;
        this.beneficiaryId = beneficiaryId;
    }

    void useBank(String holderName, String accountNumberEnc, String last4, String ifsc) {
        use(holderName, PayoutMethod.BANK, accountNumberEnc, last4, ifsc, null);
    }

    void useUpi(String holderName, String upiId) {
        use(holderName, PayoutMethod.UPI, null, null, null, upiId);
    }

    /** Always back to PENDING_VERIFICATION, so a changed number is never paid unchecked. */
    private void use(String holder, PayoutMethod method, String enc, String last4, String ifsc, String upiId) {
        this.holderName = holder;
        this.method = method;
        this.accountNumberEnc = enc;
        this.accountLast4 = last4;
        this.ifsc = ifsc;
        this.upiId = upiId;
        this.status = AccountStatus.PENDING_VERIFICATION;
        this.statusReason = null;
        this.reviewedBy = null;
        this.reviewedAt = null;
    }

    public boolean isVerified() {
        return status == AccountStatus.VERIFIED;
    }
}
