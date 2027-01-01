package in.dishdash.payout.account;

import static in.dishdash.common.audit.AuditEntry.fields;

import in.dishdash.common.audit.Audit;
import in.dishdash.common.audit.AuditEntry;
import in.dishdash.common.crypto.Encryptor;
import in.dishdash.common.error.AppException;
import in.dishdash.common.paging.Page;
import in.dishdash.common.time.Times;
import in.dishdash.common.web.RequestContext;
import in.dishdash.payout.account.AccountDtos.AccountInput;
import in.dishdash.payout.account.AccountDtos.AccountView;
import in.dishdash.payout.account.AccountDtos.AdminQuery;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Payout accounts are stored encrypted, and an admin verifies each one before any money moves. */
@Service
@Transactional
@RequiredArgsConstructor
public class AccountService {
    private static final Pattern IFSC = Pattern.compile("[A-Z]{4}0[A-Z0-9]{6}");
    private static final Pattern ACCOUNT_NUMBER = Pattern.compile("[0-9]{9,18}");
    private static final Pattern UPI_ID = Pattern.compile("[a-zA-Z0-9._-]{2,64}@[a-zA-Z][a-zA-Z0-9]{1,31}");

    private final AccountRepository accounts;
    private final Encryptor encryptor;
    private final Audit audit;
    private final Clock clock;

    @Transactional(readOnly = true)
    public AccountView get(BeneficiaryType type, UUID beneficiaryId) {
        return accounts.findByBeneficiaryTypeAndBeneficiaryId(type, beneficiaryId)
                .map(AccountView::of)
                .orElseThrow(() -> AppException.notFound(
                        "PAYOUT_ACCOUNT_NOT_FOUND", "No payout account has been added yet"));
    }

    /** Saving always sends the account back to PENDING_VERIFICATION. */
    public AccountView save(BeneficiaryType type, UUID beneficiaryId, AccountInput in) {
        String holder = in.holderName().trim();
        if (holder.length() < 2) throw invalid("Enter the account holder name");
        PayoutAccount a =
                accounts.lock(type, beneficiaryId).orElseGet(() -> new PayoutAccount(type, beneficiaryId));
        if (in.method() == PayoutMethod.BANK) {
            String number = text(in.accountNumber()).replaceAll("\\s", "");
            String ifsc = text(in.ifsc()).toUpperCase(Locale.ROOT);
            if (!ACCOUNT_NUMBER.matcher(number).matches())
                throw invalid("Enter a valid bank account number (9 to 18 digits)");
            if (!IFSC.matcher(ifsc).matches()) throw invalid("Enter a valid IFSC code");
            a.useBank(holder, encryptor.encrypt(number), number.substring(number.length() - 4), ifsc);
        } else {
            String upiId = text(in.upiId());
            if (!UPI_ID.matcher(upiId).matches()) throw invalid("Enter a valid UPI ID");
            a.useUpi(holder, upiId);
        }
        return AccountView.of(accounts.saveAndFlush(a));
    }

    @Transactional(readOnly = true)
    public Page<AccountView> list(AdminQuery q) {
        Pageable page = q.pageable(Sort.by(Sort.Direction.DESC, "createdAt"));
        return Page.of((q.status == null ? accounts.findAll(page) : accounts.findByStatus(q.status, page))
                .map(AccountView::of));
    }

    /** VERIFIED or REJECTED. */
    public AccountView review(UUID id, AccountStatus to, String reason, UUID adminId, RequestContext ctx) {
        AccountStatus before = find(id).getStatus();
        if (accounts.review(id, to, reason, adminId, Times.now(clock)) == 0)
            throw AppException.conflict(
                    "INVALID_STATE", "Only an account waiting for verification can be reviewed");
        audit.record(AuditEntry.admin(
                        adminId, "payout_account." + to.name().toLowerCase(Locale.ROOT), ctx)
                .target("payout_account", id)
                .before(fields("status", before))
                .after(fields("status", to, "reason", reason)));
        return AccountView.of(find(id));
    }

    private PayoutAccount find(UUID id) {
        return accounts.findById(id)
                .orElseThrow(
                        () -> AppException.notFound("PAYOUT_ACCOUNT_NOT_FOUND", "Payout account not found"));
    }

    private static String text(String s) {
        return s == null ? "" : s.trim();
    }

    private static AppException invalid(String message) {
        return AppException.badRequest("INVALID_PAYOUT_ACCOUNT", message);
    }
}
