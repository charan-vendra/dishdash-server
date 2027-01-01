package in.dishdash.common.auth;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Catalogue of admin permissions. Granular on purpose: roles are just named bundles of these. */
public final class Permissions {
    public static final Map<String, String> ALL;

    public record RoleDefinition(String key, String name, String description, List<String> permissions) {}

    /** System roles seeded on every start. Only SUPER_ADMIN holds everything. */
    public static final List<RoleDefinition> SYSTEM_ROLES;

    private Permissions() {}

    static {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("customers.view", "View customer profiles and order history");
        p.put("customers.suspend", "Suspend and reactivate customer accounts");
        p.put("restaurants.view", "View restaurants and applications");
        p.put("restaurants.verify", "Review documents and approve/reject restaurants");
        p.put("restaurants.suspend", "Suspend and reactivate restaurants");
        p.put("restaurants.commission.manage", "Set restaurant-specific commission");
        p.put("delivery_partners.view", "View delivery partners and applications");
        p.put("delivery_partners.verify", "Review documents and approve/reject delivery partners");
        p.put("delivery_partners.suspend", "Suspend and reactivate delivery partners");
        p.put("orders.view", "View platform orders");
        p.put("orders.intervene", "Manually intervene in orders (reassign, cancel, change status)");
        p.put("refunds.request", "Raise refund requests");
        p.put("refunds.approve", "Approve and initiate refunds");
        p.put("ops.live.view", "View live operations and real-time order monitoring");
        p.put("ops.alerts.manage", "Acknowledge and resolve operational alerts");
        p.put("commission.view", "View commission configuration and history");
        p.put("commission.manage", "Change platform commission, delivery and platform fees");
        p.put("payments.view", "View payment transactions and failures");
        p.put("payments.reconcile", "Run and resolve payment reconciliation");
        p.put("settlements.view", "View settlements and payouts");
        p.put("settlements.process", "Approve and process settlements and payouts");
        p.put("promotions.view", "View coupons and campaigns");
        p.put("promotions.manage", "Create and edit coupons and campaigns");
        p.put("analytics.view", "View operational analytics");
        p.put("analytics.financial.view", "View revenue and financial reports");
        p.put("support.view", "View support tickets and disputes");
        p.put("support.manage", "Assign, update and resolve support tickets");
        p.put("support.disputes.resolve", "Resolve refund and payment disputes");
        p.put("config.view", "View platform configuration");
        p.put("config.manage", "Edit serviceable areas, fees, taxes and operational settings");
        p.put("config.feature_flags.manage", "Toggle feature flags");
        p.put("admin_staff.view", "View admin staff");
        p.put("admin_staff.manage", "Create, edit and deactivate admin staff");
        p.put("roles.manage", "Edit roles and permission assignments");
        p.put("audit.view", "View audit logs");
        ALL = java.util.Collections.unmodifiableMap(p);
        SYSTEM_ROLES = List.of(
                new RoleDefinition(
                        "SUPER_ADMIN",
                        "Super Admin",
                        "Full access, including staff and role management",
                        List.copyOf(p.keySet())),
                new RoleDefinition(
                        "OPERATIONS_ADMIN",
                        "Operations Admin",
                        "Day-to-day platform operations",
                        List.of("customers.view", "restaurants.view", "delivery_partners.view", "orders.view", "orders.intervene", "ops.live.view", "ops.alerts.manage", "analytics.view", "config.view", "support.view")),
                new RoleDefinition(
                        "RESTAURANT_VERIFICATION_ADMIN",
                        "Restaurant Verification Admin",
                        "Reviews and approves restaurant applications",
                        List.of("restaurants.view", "restaurants.verify", "restaurants.suspend")),
                new RoleDefinition(
                        "DELIVERY_OPERATIONS_ADMIN",
                        "Delivery Operations Admin",
                        "Delivery partner onboarding and live delivery operations",
                        List.of("delivery_partners.view", "delivery_partners.verify", "delivery_partners.suspend", "orders.view", "ops.live.view", "ops.alerts.manage")),
                new RoleDefinition(
                        "FINANCE_ADMIN",
                        "Finance Admin",
                        "Commission, payments, refunds and settlements",
                        List.of("commission.view", "commission.manage", "restaurants.view", "restaurants.commission.manage", "orders.view", "refunds.approve", "payments.view", "payments.reconcile", "settlements.view", "settlements.process", "analytics.view", "analytics.financial.view")),
                new RoleDefinition(
                        "CUSTOMER_SUPPORT_ADMIN",
                        "Customer Support Admin",
                        "Handles customer, restaurant and partner complaints",
                        List.of("customers.view", "customers.suspend", "orders.view", "refunds.request", "support.view", "support.manage", "support.disputes.resolve")),
                new RoleDefinition(
                        "MARKETING_ADMIN",
                        "Marketing Admin",
                        "Coupons, campaigns and promotions",
                        List.of("promotions.view", "promotions.manage", "analytics.view", "customers.view")));
    }
}
