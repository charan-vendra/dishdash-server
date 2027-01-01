package in.dishdash.payout;

import static in.dishdash.common.testing.Api.body;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import in.dishdash.common.Ids;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.clients.OrderClient;
import in.dishdash.common.clients.RestaurantClient;
import in.dishdash.common.testing.ServiceTest;
import in.dishdash.common.testing.TestAuth;
import in.dishdash.payout.payout.PayoutService;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** One restaurant, one delivery partner, and the admins. */
@Import(TestAuth.class)
abstract class PayoutTest extends ServiceTest {
    static final String RESTAURANT = "/api/v1/restaurant/payouts", COURIER = "/api/v1/delivery/payouts",
            ADMIN = "/api/v1/admin/payouts";
    static final Map<String, Object> BANK = body(
            "holderName", "Kalyani Biryani House", "method", "BANK", "accountNumber", "123456789012", "ifsc",
            "sbin0001234");
    static final Map<String, Object> UPI =
            body("holderName", "Suresh Kumar", "method", "UPI", "upiId", "suresh@okhdfc");

    final UUID ownerId = UUID.randomUUID(), restaurantId = UUID.randomUUID(), courierId = UUID.randomUUID();
    final UUID financeId = UUID.randomUUID();
    final String owner = TestAuth.token(ownerId, UserType.RESTAURANT_STAFF);
    final String courier = TestAuth.token(courierId, UserType.DELIVERY_PARTNER);
    final String finance = TestAuth.admin(financeId, "FINANCE_ADMIN");
    final String ops = TestAuth.admin("DELIVERY_OPERATIONS_ADMIN");

    @MockitoBean
    OrderClient orders;

    @MockitoBean
    RestaurantClient restaurants;

    @Autowired
    PayoutService payouts;

    @BeforeEach
    void world() {
        when(restaurants.ownedBy(any())).thenReturn(new RestaurantClient.Ref(restaurantId, ownerId));
    }

    /** Straight into the ledger, so a minimum can be crossed cheaply. */
    void earn(String type, String net) {
        db.sql("""
                        INSERT INTO payouts.earnings
                          (id, order_id, order_number, beneficiary_type, beneficiary_id, gross, commission_percent, commission, net)
                        VALUES (:id, :order, 9000, :type, :who, :net, 0, 0, :net)""")
                .param("id", Ids.next())
                .param("order", UUID.randomUUID())
                .param("type", type)
                .param("who", type.equals("RESTAURANT") ? restaurantId : courierId)
                .param("net", new BigDecimal(net))
                .update();
    }

    String save(String base, Map<String, Object> account) {
        return api.as(base.equals(RESTAURANT) ? owner : courier)
                .put(base + "/account", account).expect(200).json().path("id").asString();
    }

    String verified(String base, Map<String, Object> account) {
        String id = save(base, account);
        api.as(finance).post(ADMIN + "/accounts/" + id + "/verify").expect(200);
        return id;
    }

    static Map<String, Object> changed(Map<String, Object> m, String key, Object value) {
        Map<String, Object> c = new java.util.LinkedHashMap<>(m);
        c.put(key, value);
        return c;
    }

    /** One column of the only payout. */
    String payout(String column) {
        return db.sql("SELECT " + column + "::text FROM payouts.payouts").query(String.class).optional().orElse(null);
    }

    long count(String table, String where) {
        return count("payouts." + table + " WHERE " + where);
    }
}
