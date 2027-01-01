package in.dishdash.common.jpa;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import java.util.Locale;

/** Case-insensitive "contains". What the user typed is matched literally, including % and _. */
public final class Like {
    private Like() {}

    public static Predicate contains(CriteriaBuilder cb, Expression<String> field, String text) {
        return cb.like(cb.lower(field), pattern(text), '\\');
    }

    public static String pattern(String text) {
        return "%"
                + text.toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_")
                + "%";
    }
}
