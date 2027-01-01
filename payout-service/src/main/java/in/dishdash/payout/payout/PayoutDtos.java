package in.dishdash.payout.payout;

import com.fasterxml.jackson.annotation.JsonInclude;
import in.dishdash.common.paging.PageQuery;
import in.dishdash.payout.account.BeneficiaryType;
import in.dishdash.payout.account.PayoutMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PayoutDtos {
    private PayoutDtos() {}

    public static class AdminQuery extends PageQuery {
        public PayoutStatus status;
        public BeneficiaryType type;
    }

    public record PayoutView(
            UUID id,
            BeneficiaryType beneficiaryType,
            UUID beneficiaryId,
            String amount,
            PayoutStatus status,
            String provider,
            String failureReason,
            String bankReference,
            Instant paidAt,
            Instant createdAt) {
        static PayoutView of(Payout p) {
            return new PayoutView(
                    p.getId(),
                    p.getBeneficiaryType(),
                    p.getBeneficiaryId(),
                    p.amountText(),
                    p.getStatus(),
                    p.getProvider(),
                    p.getFailureReason(),
                    p.getBankReference(),
                    p.getPaidAt(),
                    p.getCreatedAt());
        }
    }

    /**
     * {@code owed}: from delivered orders, not yet in a payout. {@code inPayout}: on its way. Daily payouts start once
     * {@code owed} reaches {@code minimumPayout}.
     */
    public record Summary(String owed, String inPayout, String paid, String minimumPayout) {}

    /** {@code skipped}: owed enough, but the account is not verified (or an earlier manual payout is still waiting). */
    public record RunResult(int started, int skipped) {}

    // ── payouts an admin pays by hand

    /**
     * Where the money goes, never with the full account number. {@code accountVerified} is false when the account was edited
     * after the payout started: it has to be verified again before paying.
     */
    public record ManualPayout(
            PayoutView payout,
            String holderName,
            PayoutMethod method,
            String accountLast4,
            String ifsc,
            String upiId,
            boolean accountVerified,
            long orderCount) {}

    public record ManualQueue(List<ManualPayout> items, int count, String total) {}

    /** {@code reference}: the bank or UPI transaction reference of the transfer you made. */
    public record PaidItem(
            @NotNull UUID payoutId,
            @NotNull @Size(min = 4, max = 64) @Pattern(
                            regexp = "^[A-Za-z0-9._/-]+$",
                            message = "may contain letters, digits and . _ / - only")
                    String reference) {}

    public record MarkPaid(@NotNull @Size(min = 1, max = 100) List<@NotNull @Valid PaidItem> items) {}

    /** {@code code} says why it was not marked: NOT_AWAITING_PAYMENT or ACCOUNT_NOT_VERIFIED. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaidResult(UUID payoutId, boolean ok, String code) {}

    public record PaidResults(List<PaidResult> results) {}
}
