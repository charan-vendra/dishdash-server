package in.dishdash.realtime;

import java.util.UUID;

/** Who hears what. The server decides; a phone never picks a room freely. */
final class Rooms {
    static final String ADMIN_OPS = "admin:ops";

    private Rooms() {}

    static String user(UUID id) {
        return "user:" + id;
    }
}
