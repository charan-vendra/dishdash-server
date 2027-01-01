package in.dishdash.common.paging;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/** ?page=1&pageSize=20. Request types that add filters extend this. */
public class PageQuery {
    @Min(1)
    public int page = 1;

    @Min(1)
    @Max(100)
    public int pageSize = 20;

    public static PageQuery of(int page, int pageSize) {
        PageQuery q = new PageQuery();
        q.page = page;
        q.pageSize = pageSize;
        return q;
    }

    public PageRequest pageable(Sort sort) {
        return PageRequest.of(page - 1, pageSize, sort);
    }
}
