package in.dishdash.common.paging;

import java.util.List;
import java.util.function.Function;

/** The one list shape of the API. */
public record Page<T>(List<T> items, int page, int pageSize, long total) {
    public <R> Page<R> map(Function<? super T, ? extends R> f) {
        return new Page<>(items.stream().<R>map(f).toList(), page, pageSize, total);
    }

    public static <T> Page<T> of(org.springframework.data.domain.Page<T> p) {
        return new Page<>(p.getContent(), p.getNumber() + 1, p.getSize(), p.getTotalElements());
    }
}
