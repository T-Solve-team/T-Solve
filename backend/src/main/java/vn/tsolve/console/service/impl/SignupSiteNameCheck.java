package vn.tsolve.console.service.impl;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import vn.tsolve.console.dto.SiteNameAnswer;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.platform.service.SiteNameRule;
import vn.tsolve.platform.service.WorkspaceCatalog;

/** AC-002.3: is a site name free, and if it is taken, which near names are. */
class SignupSiteNameCheck {
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private final WorkspaceCatalog catalog;
    private final WorkspaceSignupRepository signups;
    private final Clock clock;

    SignupSiteNameCheck(WorkspaceCatalog catalog, WorkspaceSignupRepository signups, Clock clock) {
        this.catalog = catalog;
        this.signups = signups;
        this.clock = clock;
    }

    SiteNameAnswer check(String name) {
        if (!SiteNameRule.isValid(name)) return new SiteNameAnswer(false, "MSG126", List.of());
        if (SiteNameRule.isReserved(name)) return new SiteNameAnswer(false, "MSG139", List.of());
        if (isFree(name)) return new SiteNameAnswer(true, null, List.of());
        int year = LocalDate.now(clock.withZone(VIETNAM)).getYear();
        return new SiteNameAnswer(false, "MSG125", SiteNameSuggester.suggest(name, year, this::isFree));
    }

    private boolean isFree(String name) {
        return catalog.findBySiteName(name).isEmpty() && !signups.holdsSiteName(name);
    }
}
