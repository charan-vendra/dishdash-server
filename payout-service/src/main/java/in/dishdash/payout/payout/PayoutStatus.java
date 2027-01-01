package in.dishdash.payout.payout;

public enum PayoutStatus {
    PROCESSING,
    PAID,
    FAILED,
    /** The bank sent the money back. */
    REVERSED
}
