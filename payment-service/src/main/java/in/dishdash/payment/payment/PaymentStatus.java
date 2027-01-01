package in.dishdash.payment.payment;

public enum PaymentStatus {
    CREATED,
    SUCCEEDED,
    FAILED,
    /** Money was taken but the order cannot be fulfilled; a refund must be sent. */
    REFUND_REQUIRED,
    /** The gateway accepted our refund request. */
    REFUND_REQUESTED,
    /** The gateway reports the refund as completed. */
    REFUNDED,
    /** Every refund attempt failed at the gateway; needs a person. */
    REFUND_FAILED
}
