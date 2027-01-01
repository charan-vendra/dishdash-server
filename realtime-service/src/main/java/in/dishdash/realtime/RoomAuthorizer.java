package in.dishdash.realtime;

import in.dishdash.common.auth.AuthenticatedUser;

/** Decides who may join the rooms of one kind, for example "order" for order:123. A kind without one is closed to all. */
public interface RoomAuthorizer {
    String kind();

    boolean canJoin(AuthenticatedUser user, String id);
}
