package in.dishdash.common.web;

import java.sql.SQLException;

public final class DbErrors {
    private DbErrors() {}

    /** Postgres 23505: a unique index refused the row. */
    public static boolean isUniqueViolation(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause())
            if (t instanceof SQLException s && "23505".equals(s.getSQLState())) return true;
        return false;
    }
}
