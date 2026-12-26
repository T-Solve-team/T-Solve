package vn.tsolve.common.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class DistantPagesTest {

    @ParameterizedTest
    @ValueSource(ints = {Integer.MAX_VALUE - 1, Integer.MAX_VALUE})
    void queriesRequestedPageThroughMaxOffset_BUG_649(int number) {
        var requested = PageRequest.of(number, 1);
        var rows = new PageImpl<>(List.of("row"), requested, requested.getOffset() + 1);
        var calls = new ArrayList<Pageable>();

        var result = DistantPages.find(requested, page -> {
            calls.add(page);
            return rows;
        });

        assertThat(calls).containsExactly(requested);
        assertThat(result).isSameAs(rows);
    }

    @ParameterizedTest
    @CsvSource({"1073741824,2", "200000000,20"})
    void returnsEmptyPageWithRealTotalBeyondMaxOffset_BUG_649(int number, int size) {
        var sort = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));
        var requested = PageRequest.of(number, size, sort);
        var calls = new ArrayList<Pageable>();

        var result = DistantPages.find(requested, page -> {
            calls.add(page);
            return new PageImpl<>(List.of("first"), page, 57);
        });

        assertThat(calls).containsExactly(PageRequest.of(0, size, sort));
        assertThat(result.getContent()).isEmpty();
        assertThat(result.getPageable()).isEqualTo(requested);
        assertThat(result.getTotalElements()).isEqualTo(57);
    }
}
