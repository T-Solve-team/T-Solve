package vn.tsolve.console.service.impl;

import java.util.List;
import java.util.function.Predicate;
import vn.tsolve.platform.service.SiteNameRule;

final class SiteNameSuggester {
    private static final int MAX = 3;

    private SiteNameSuggester() {}

    /** Up to 3 alternatives to a taken name, each valid, not reserved, not the name itself, and free. */
    static List<String> suggest(String name, int year, Predicate<String> isFree) {
        return List.of(name + "-vn", name + year, name.replace("-", "")).stream()
                .distinct()
                .filter(form -> !form.equals(name) && SiteNameRule.isValid(form) && !SiteNameRule.isReserved(form))
                .filter(isFree)
                .limit(MAX)
                .toList();
    }
}
