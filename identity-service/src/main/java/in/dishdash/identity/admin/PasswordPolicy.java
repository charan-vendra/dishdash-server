package in.dishdash.identity.admin;

import java.util.ArrayList;
import java.util.List;

public final class PasswordPolicy {
    private PasswordPolicy() {}

    /** What is wrong with it; empty means acceptable. */
    public static List<String> problems(String password) {
        List<String> p = new ArrayList<>();
        if (password.length() < 12) p.add("must be at least 12 characters");
        if (password.length() > 128) p.add("must be at most 128 characters");
        if (password.chars().noneMatch(c -> (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')))
            p.add("must contain a letter");
        if (password.chars().noneMatch(c -> c >= '0' && c <= '9')) p.add("must contain a digit");
        return p;
    }
}
