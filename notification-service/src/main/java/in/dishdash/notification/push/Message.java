package in.dishdash.notification.push;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Everything we ever push, in both languages. The Telugu is a draft until a native speaker reviews it (D-20). {number} and
 * {courier} are filled in when it is sent.
 */
public enum Message {
    RESTAURANT_NEW_ORDER(
            "New order #{number}",
            "A paid order is waiting. Open the app to accept it.",
            "కొత్త ఆర్డర్ #{number}",
            "చెల్లించిన ఆర్డర్ వేచి ఉంది. అంగీకరించడానికి యాప్ తెరవండి."),
    RESTAURANT_COURIER_ASSIGNED(
            "Delivery partner assigned",
            "{courier} is coming to pick up order #{number}.",
            "డెలివరీ పార్టనర్ కేటాయించబడ్డారు",
            "ఆర్డర్ #{number} ను తీసుకోవడానికి {courier} వస్తున్నారు."),
    CUSTOMER_ACCEPTED(
            "Order accepted",
            "The restaurant is getting order #{number} ready.",
            "ఆర్డర్ అంగీకరించబడింది",
            "రెస్టారెంట్ ఆర్డర్ #{number} ను సిద్ధం చేస్తోంది."),
    CUSTOMER_COURIER_ASSIGNED(
            "Delivery partner assigned",
            "{courier} will bring order #{number}.",
            "డెలివరీ పార్టనర్ కేటాయించబడ్డారు",
            "ఆర్డర్ #{number} ను {courier} తీసుకువస్తారు."),
    CUSTOMER_READY(
            "Order is ready",
            "Order #{number} is ready and waiting for pickup.",
            "ఆర్డర్ సిద్ధంగా ఉంది",
            "ఆర్డర్ #{number} సిద్ధంగా ఉంది, పికప్ కోసం వేచి ఉంది."),
    CUSTOMER_PICKED_UP(
            "On the way",
            "Order #{number} has been picked up and is on its way.",
            "మార్గంలో ఉంది",
            "ఆర్డర్ #{number} ను తీసుకున్నారు, మీ వద్దకు వస్తోంది."),
    CUSTOMER_DELIVERED(
            "Delivered",
            "Order #{number} was delivered. Enjoy your meal!",
            "డెలివరీ అయింది",
            "ఆర్డర్ #{number} డెలివరీ అయింది. భోజనం ఆస్వాదించండి!"),
    CUSTOMER_REJECTED(
            "Order could not be accepted",
            "The restaurant could not take order #{number}. Your payment is being refunded automatically.",
            "ఆర్డర్ అంగీకరించబడలేదు",
            "రెస్టారెంట్ ఆర్డర్ #{number} ను తీసుకోలేకపోయింది. మీ చెల్లింపు ఆటోమేటిక్‌గా రీఫండ్ అవుతుంది."),
    CUSTOMER_PAYMENT_FAILED(
            "Payment failed",
            "Your payment did not go through, so the order was not placed. You were not charged.",
            "చెల్లింపు విఫలమైంది",
            "మీ చెల్లింపు పూర్తి కాలేదు, కాబట్టి ఆర్డర్ పెట్టబడలేదు. మీ నుండి డబ్బు తీసుకోలేదు."),
    DELIVERY_NEW_JOB(
            "New order near you",
            "Order #{number} is ready to take. Open the app to claim it.",
            "మీ దగ్గర కొత్త ఆర్డర్",
            "ఆర్డర్ #{number} తీసుకోవడానికి సిద్ధంగా ఉంది. తీసుకోవడానికి యాప్ తెరవండి."),
    DELIVERY_READY(
            "Order is ready for pickup",
            "Order #{number} is ready at the restaurant.",
            "ఆర్డర్ పికప్‌కు సిద్ధం",
            "ఆర్డర్ #{number} రెస్టారెంట్‌లో సిద్ధంగా ఉంది.");

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\w+)}");

    private final String titleEn;
    private final String bodyEn;
    private final String titleTe;
    private final String bodyTe;

    Message(String titleEn, String bodyEn, String titleTe, String bodyTe) {
        this.titleEn = titleEn;
        this.bodyEn = bodyEn;
        this.titleTe = titleTe;
        this.bodyTe = bodyTe;
    }

    public record Text(String title, String body) {}

    /** English for any language we do not have. */
    public Text render(String locale, Map<String, ?> params) {
        return "te".equals(locale)
                ? new Text(fill(titleTe, params), fill(bodyTe, params))
                : new Text(fill(titleEn, params), fill(bodyEn, params));
    }

    private static String fill(String text, Map<String, ?> params) {
        return PLACEHOLDER.matcher(text).replaceAll(m -> {
            Object v = params.get(m.group(1));
            return v == null ? "" : Matcher.quoteReplacement(v.toString());
        });
    }
}
