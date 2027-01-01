package in.dishdash.notification.push;

import java.util.List;
import java.util.Map;

/** Sends notifications to phones. One call is for ONE app: a push service batch may not mix apps. */
public interface PushSender {
    record Push(String token, String title, String body, Map<String, String> data) {}

    /** {@code invalidToken}: the app was uninstalled, stop sending to it. */
    record Result(boolean ok, boolean invalidToken, String error) {
        static final Result OK = new Result(true, false, null);

        static Result failed(String error) {
            return new Result(false, false, error);
        }
    }

    /** One result per message, in the same order. */
    List<Result> send(String appKind, List<Push> messages);
}
