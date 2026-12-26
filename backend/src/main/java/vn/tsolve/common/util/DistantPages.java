package vn.tsolve.common.util;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

public final class DistantPages {

    private DistantPages() {}

    public static <T> Page<T> find(Pageable requested, Function<Pageable, Page<T>> query) {
        if (requested.getOffset() <= Integer.MAX_VALUE) {
            return query.apply(requested);
        }
        // JPA accepts only int offsets. Read the same filtered total at offset zero.
        long total = query.apply(requested.first()).getTotalElements();
        return new PageImpl<>(List.of(), requested, total);
    }
}
