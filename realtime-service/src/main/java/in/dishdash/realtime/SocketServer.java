package in.dishdash.realtime;

import com.corundumstudio.socketio.AckRequest;
import com.corundumstudio.socketio.AuthTokenResult;
import com.corundumstudio.socketio.Configuration;
import com.corundumstudio.socketio.SocketIOClient;
import com.corundumstudio.socketio.SocketIONamespace;
import com.corundumstudio.socketio.SocketIOServer;
import com.corundumstudio.socketio.Transport;
import com.corundumstudio.socketio.transport.NamespaceClient;
import in.dishdash.common.auth.AdminAccess;
import in.dishdash.common.auth.AdminAccessResolver;
import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.DishDashAuthentication;
import in.dishdash.common.auth.JwtToUserConverter;
import in.dishdash.common.auth.UserType;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

/**
 * The Socket.IO server: namespace /realtime, WebSocket only (so no sticky sessions). A connection must bring a valid access
 * token, and is then put in its own user's room.
 *
 * <p>The library keeps a refused client in the namespace, and does not ask at all when the client sends no token. So being
 * connected proves nothing here: every handler looks for the {@link #USER} that only a valid token sets.
 */
@Slf4j
@Component
public class SocketServer implements SmartLifecycle {
    private static final String USER = "user";
    private static final Pattern ROOM = Pattern.compile("([^:]+):([\\w-]{1,64})");
    private static final AuthTokenResult REFUSED = new AuthTokenResult(false, Map.of("message", "UNAUTHORIZED"));

    private final JwtToUserConverter toUser = new JwtToUserConverter();
    private final Executor background = Executors.newVirtualThreadPerTaskExecutor();
    private final JwtDecoder tokens;
    private final AdminAccessResolver admins;
    private final List<RoomAuthorizer> authorizers;
    private final SocketIOServer server;
    private final SocketIONamespace namespace;
    private volatile boolean running;

    SocketServer(
            JwtDecoder tokens,
            AdminAccessResolver admins,
            List<RoomAuthorizer> authorizers,
            @Value("${dishdash.realtime.socket-port}") int port) {
        this.tokens = tokens;
        this.admins = admins;
        this.authorizers = authorizers;
        Configuration c = new Configuration();
        c.setPort(port);
        c.setTransports(Transport.WEBSOCKET);
        c.setRandomSession(true); // otherwise a client may choose its own session id, even someone else's
        c.setPingInterval(25_000);
        c.setPingTimeout(20_000);
        c.setAddVersionHeader(false);
        c.getSocketConfig().setReuseAddress(true);
        server = new SocketIOServer(c);
        namespace = server.addNamespace("/realtime");
        namespace.addAuthTokenListener(this::authenticate);
        namespace.addConnectListener(this::connected);
        namespace.addEventListener("subscribe", Object.class, this::subscribe);
        namespace.addEventListener("unsubscribe", Object.class, this::unsubscribe);
    }

    /** Sends to every phone in the room that is connected to this replica. */
    public void emit(String room, String event, Object payload) {
        namespace.getRoomOperations(room).sendEvent(event, payload);
    }

    // ── connecting

    private AuthTokenResult authenticate(Object auth, SocketIOClient client) {
        try {
            if (auth instanceof Map<?, ?> m && m.get("token") instanceof String token) {
                client.set(USER, ((DishDashAuthentication) toUser.convert(tokens.decode(token))).getPrincipal());
                return AuthTokenResult.AuthTokenResultSuccess;
            }
        } catch (JwtException | AuthenticationException e) {
            log.debug("Refused a socket: {}", e.getMessage());
        }
        // Give the refusal time to arrive, then hang up.
        CompletableFuture.delayedExecutor(2, TimeUnit.SECONDS, background).execute(() -> hangUp(client));
        return REFUSED;
    }

    private void connected(SocketIOClient client) {
        AuthenticatedUser user = client.get(USER);
        if (user == null) {
            hangUp(client);
            return;
        }
        client.joinRoom(Rooms.user(user.id()));
        // This asks identity-service, so not on the network thread.
        if (user.type() == UserType.ADMIN) background.execute(() -> joinOps(client, user));
    }

    private void joinOps(SocketIOClient client, AuthenticatedUser user) {
        try {
            AdminAccess access = admins.get(user.id());
            if (access.active() && access.permissions().contains("ops.live.view")) client.joinRoom(Rooms.ADMIN_OPS);
        } catch (RuntimeException e) {
            log.warn("Could not check what admin {} may see: {}", user.id(), e.getMessage());
        }
    }

    private static void hangUp(SocketIOClient client) {
        // client.disconnect() only asks politely; this also closes the connection.
        if (client instanceof NamespaceClient n) n.getBaseClient().disconnect();
        else client.disconnect();
    }

    // ── rooms (always answered through the acknowledgement, or the app would wait for ever)

    private void subscribe(SocketIOClient client, Object body, AckRequest ack) {
        AuthenticatedUser user = client.get(USER);
        String room = room(body);
        if (user == null || room == null) ack.sendAckData(refusal("INVALID_REQUEST"));
        else if (!canJoin(user, room)) ack.sendAckData(refusal("FORBIDDEN"));
        else {
            client.joinRoom(room);
            ack.sendAckData(Map.of("ok", true, "room", room));
        }
    }

    private void unsubscribe(SocketIOClient client, Object body, AckRequest ack) {
        String room = room(body);
        if (room == null) {
            ack.sendAckData(refusal("INVALID_REQUEST"));
            return;
        }
        // Nobody leaves their own private room, or live operations, this way.
        if (!room.startsWith("user:") && !room.equals(Rooms.ADMIN_OPS)) client.leaveRoom(room);
        ack.sendAckData(Map.of("ok", true));
    }

    private boolean canJoin(AuthenticatedUser user, String room) {
        var m = ROOM.matcher(room);
        return m.matches()
                && authorizers.stream().anyMatch(a -> a.kind().equals(m.group(1)) && a.canJoin(user, m.group(2)));
    }

    private static String room(Object body) {
        return body instanceof Map<?, ?> m && m.get("room") instanceof String s ? s : null;
    }

    private static Map<String, Object> refusal(String error) {
        return Map.of("ok", false, "error", error);
    }

    // ── lifecycle

    @Override
    public void start() {
        server.start();
        running = true;
    }

    @Override
    public void stop() {
        running = false;
        server.stop();
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
