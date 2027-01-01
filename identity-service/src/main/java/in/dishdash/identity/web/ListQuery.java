package in.dishdash.identity.web;

import in.dishdash.common.paging.PageQuery;
import in.dishdash.identity.user.UserStatus;
import jakarta.validation.constraints.Size;

/** Filters of the staff and customer lists. */
public class ListQuery extends PageQuery {
    /** Only what an admin can set; a DISABLED account is not a filter the API offers. */
    public enum Status {
        ACTIVE,
        SUSPENDED
    }

    public Status status;

    @Size(max = 100)
    public String search;

    UserStatus userStatus() {
        return status == null ? null : UserStatus.valueOf(status.name());
    }
}
