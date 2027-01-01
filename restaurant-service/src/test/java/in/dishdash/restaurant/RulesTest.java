package in.dishdash.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.restaurant.menu.MenuRules;
import in.dishdash.restaurant.profile.OpeningHours;
import in.dishdash.restaurant.profile.RestaurantStatus;
import in.dishdash.restaurant.profile.RestaurantStatus.Action;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RulesTest {
    @Test
    void onlyTheFiveLegalStatusChangesExist() {
        Map<Action, List<RestaurantStatus>> legal = Map.of(
                Action.APPROVE, List.of(RestaurantStatus.PENDING_VERIFICATION, RestaurantStatus.ACTIVE),
                Action.REJECT, List.of(RestaurantStatus.PENDING_VERIFICATION, RestaurantStatus.REJECTED),
                Action.RESUBMIT, List.of(RestaurantStatus.REJECTED, RestaurantStatus.PENDING_VERIFICATION),
                Action.SUSPEND, List.of(RestaurantStatus.ACTIVE, RestaurantStatus.SUSPENDED),
                Action.REACTIVATE, List.of(RestaurantStatus.SUSPENDED, RestaurantStatus.ACTIVE));
        for (Action a : Action.values())
            for (RestaurantStatus s : RestaurantStatus.values()) {
                if (legal.get(a).get(0) == s) assertThat(s.after(a)).contains(legal.get(a).get(1));
                else assertThat(s.after(a)).as("%s %s", s, a).isEmpty();
            }
    }

    private static OpeningHours day(int d, String from, String to) {
        return new OpeningHours(d, from, to, false);
    }

    @Test
    void hoursMayPassMidnightAndDaysMayBeClosed() {
        assertThat(OpeningHours.problems(List.of(
                        day(0, "10:00", "22:00"),
                        day(1, "18:00", "02:00"),
                        new OpeningHours(2, "00:00", "00:00", true))))
                .isEmpty();
    }

    @Test
    void impossibleHoursAreRefused() {
        assertThat(OpeningHours.problems(List.of(day(7, "10:00", "22:00")))).hasSize(1);
        assertThat(OpeningHours.problems(List.of(day(1, "10:00", "22:00"), day(1, "10:00", "22:00"))))
                .contains("duplicate day 1");
        assertThat(OpeningHours.problems(List.of(day(1, "25:00", "22:00"))).getFirst()).contains("HH:MM");
        assertThat(OpeningHours.problems(List.of(day(1, "9:00", "22:00"))).getFirst()).contains("HH:MM");
        assertThat(OpeningHours.problems(List.of(day(1, "10:00", "10:00"))).getFirst()).contains("same time");
    }

    @Test
    void acceptsNormalPrices() {
        for (String ok : List.of("249", "249.5", "100000")) assertThat(MenuRules.priceProblem(ok, false)).isEmpty();
        assertThat(MenuRules.priceProblem("0", false).orElseThrow()).contains("greater than zero");
        assertThat(MenuRules.priceProblem("0.00", true)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"-5", "1.999", "abc", "", "1e3", "100000.01", "999999"})
    void refusesOtherPrices(String price) {
        assertThat(MenuRules.priceProblem(price, false)).isPresent();
    }

    @Test
    void photosAreHttpsExceptFromDevelopmentStorage() {
        assertThat(MenuRules.imageProblem("https://files.example.com/menu-image/a.jpg", false)).isEmpty();
        assertThat(MenuRules.imageProblem("http://10.0.2.2:3000/files/a.jpg", true)).isEmpty();
        assertThat(MenuRules.imageProblem("http://insecure.example/x.jpg", false)).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "data:image/png;base64,AAAA", "file:///etc/passwd", "not a url", ""})
    void otherPhotoAddressesAreAlwaysRefused(String url) {
        assertThat(MenuRules.imageProblem(url, true)).isPresent();
    }
}
