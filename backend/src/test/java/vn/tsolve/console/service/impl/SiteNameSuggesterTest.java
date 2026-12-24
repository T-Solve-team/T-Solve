package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

class SiteNameSuggesterTest {
    private static final Predicate<String> ALL_FREE = name -> true;

    @Test
    void suggestsVnYearAndUnhyphenatedFreeNames_AC_002_3() {
        assertThat(SiteNameSuggester.suggest("acme-co", 2026, ALL_FREE))
                .containsExactly("acme-co-vn", "acme-co2026", "acmeco");
        assertThat(SiteNameSuggester.suggest("acme-co", 2027, ALL_FREE)).contains("acme-co2027");
        // The unhyphenated form equals the name, so only two forms are left.
        assertThat(SiteNameSuggester.suggest("acme", 2026, ALL_FREE)).containsExactly("acme-vn", "acme2026");
        // A taken form is left out; it never fills a place with a different name.
        assertThat(SiteNameSuggester.suggest("acme-co", 2026, name -> !name.equals("acme-co-vn")))
                .containsExactly("acme-co2026", "acmeco");
        assertThat(SiteNameSuggester.suggest("acme-co", 2026, name -> false)).isEmpty();
        // A reserved name is never suggested (ad-min without its hyphen is admin).
        assertThat(SiteNameSuggester.suggest("ad-min", 2026, ALL_FREE)).containsExactly("ad-min-vn", "ad-min2026");
        // Forms over 63 characters break the rule: 61 gives neither -vn nor a year, 60 gives -vn only.
        assertThat(SiteNameSuggester.suggest("a".repeat(61), 2026, ALL_FREE)).isEmpty();
        assertThat(SiteNameSuggester.suggest("a".repeat(60), 2026, ALL_FREE)).containsExactly("a".repeat(60) + "-vn");
        assertThat(SiteNameSuggester.suggest("abc-".repeat(15) + "a", 2026, ALL_FREE))
                .containsExactly("abc".repeat(15) + "a");
        assertThat(SiteNameSuggester.suggest("acme-co", 2026, ALL_FREE)).hasSizeLessThanOrEqualTo(3);
    }
}
