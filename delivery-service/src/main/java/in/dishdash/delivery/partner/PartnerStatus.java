package in.dishdash.delivery.partner;

import java.util.Optional;

public enum PartnerStatus {
    PENDING_VERIFICATION,
    ACTIVE,
    REJECTED,
    SUSPENDED;

    /** The ONLY legal changes. {@code done} names the audit action and the event. */
    public enum Action {
        APPROVE(PENDING_VERIFICATION, ACTIVE, "approved"),
        REJECT(PENDING_VERIFICATION, REJECTED, "rejected"),
        SUSPEND(ACTIVE, SUSPENDED, "suspended"),
        REACTIVATE(SUSPENDED, ACTIVE, "reactivated"),
        RESUBMIT(REJECTED, PENDING_VERIFICATION, "resubmitted");

        final PartnerStatus from;
        final PartnerStatus to;
        final String done;

        Action(PartnerStatus from, PartnerStatus to, String done) {
            this.from = from;
            this.to = to;
            this.done = done;
        }
    }

    public Optional<PartnerStatus> after(Action action) {
        return this == action.from ? Optional.of(action.to) : Optional.empty();
    }
}
