package in.dishdash.restaurant.profile;

import java.util.Optional;

public enum RestaurantStatus {
    PENDING_VERIFICATION,
    ACTIVE,
    REJECTED,
    SUSPENDED;

    /**
     * The ONLY legal changes. A rejected restaurant, for example, cannot be approved without resubmitting.
     *
     * <pre>
     * PENDING_VERIFICATION --approve--> ACTIVE        PENDING_VERIFICATION --reject--> REJECTED
     * REJECTED --resubmit (owner)--> PENDING_VERIFICATION
     * ACTIVE --suspend--> SUSPENDED --reactivate--> ACTIVE
     * </pre>
     */
    public enum Action {
        APPROVE(PENDING_VERIFICATION, ACTIVE, "approved"),
        REJECT(PENDING_VERIFICATION, REJECTED, "rejected"),
        SUSPEND(ACTIVE, SUSPENDED, "suspended"),
        REACTIVATE(SUSPENDED, ACTIVE, "reactivated"),
        RESUBMIT(REJECTED, PENDING_VERIFICATION, "resubmitted");

        final RestaurantStatus from;
        final RestaurantStatus to;
        /** Names the audit action and the event. */
        final String done;

        Action(RestaurantStatus from, RestaurantStatus to, String done) {
            this.from = from;
            this.to = to;
            this.done = done;
        }
    }

    public Optional<RestaurantStatus> after(Action action) {
        return this == action.from ? Optional.of(action.to) : Optional.empty();
    }
}
