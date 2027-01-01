package in.dishdash.restaurant.profile;

import jakarta.persistence.Embeddable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** One day of the week; 0 is Sunday. Closing before opening means past midnight (18:00-02:00). */
@Embeddable
public record OpeningHours(int dayOfWeek, String opensAt, String closesAt, boolean isClosed) {
    private static final Pattern HH_MM = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");

    public static List<String> problems(List<OpeningHours> week) {
        List<String> problems = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (OpeningHours h : week) {
            if (h.dayOfWeek < 0 || h.dayOfWeek > 6) problems.add("invalid day " + h.dayOfWeek);
            if (!seen.add(h.dayOfWeek)) problems.add("duplicate day " + h.dayOfWeek);
            if (h.isClosed) continue;
            if (!HH_MM.matcher(h.opensAt).matches() || !HH_MM.matcher(h.closesAt).matches())
                problems.add("day " + h.dayOfWeek + ": times must be HH:MM");
            else if (h.opensAt.equals(h.closesAt))
                problems.add("day " + h.dayOfWeek + ": opens and closes at the same time");
        }
        return problems;
    }
}
