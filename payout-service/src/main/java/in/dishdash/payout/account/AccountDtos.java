package in.dishdash.payout.account;

import in.dishdash.common.paging.PageQuery;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class AccountDtos {
    private AccountDtos() {}

    /** BANK needs an account number and IFSC, UPI needs a UPI id. */
    public record AccountInput(
            @NotNull @Size(min = 2, max = 80) String holderName,
            @NotNull PayoutMethod method,
            @Size(max = 30) String accountNumber,
            @Size(max = 20) String ifsc,
            @Size(max = 80) String upiId) {}

    public record Reason(@NotNull @Size(min = 5, max = 300) String reason) {}

    public static class AdminQuery extends PageQuery {
        public AccountStatus status;
    }

    public record AccountView(
            UUID id,
            BeneficiaryType beneficiaryType,
            UUID beneficiaryId,
            String holderName,
            PayoutMethod method,
            String accountLast4,
            String ifsc,
            String upiId,
            AccountStatus status,
            String statusReason,
            Instant createdAt) {
        static AccountView of(PayoutAccount a) {
            return new AccountView(
                    a.getId(),
                    a.getBeneficiaryType(),
                    a.getBeneficiaryId(),
                    a.getHolderName(),
                    a.getMethod(),
                    a.getAccountLast4(),
                    a.getIfsc(),
                    a.getUpiId(),
                    a.getStatus(),
                    a.getStatusReason(),
                    a.getCreatedAt());
        }
    }
}
