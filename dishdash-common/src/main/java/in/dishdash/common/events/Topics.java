package in.dishdash.common.events;

/** One Kafka topic per service that publishes. Messages are keyed by aggregate id, so one order's events stay in order. */
public final class Topics {
    public static final String IDENTITY = "dishdash.identity";
    public static final String RESTAURANTS = "dishdash.restaurants";
    public static final String ORDERS = "dishdash.orders";
    public static final String PAYMENTS = "dishdash.payments";
    public static final String DELIVERY = "dishdash.delivery";
    public static final String AUDIT = "dishdash.audit";

    private Topics() {}
}
