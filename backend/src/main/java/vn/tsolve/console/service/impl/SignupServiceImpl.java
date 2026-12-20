package vn.tsolve.console.service.impl;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import vn.tsolve.console.dto.SiteNameAnswer;
import vn.tsolve.console.exception.SignupProblem;
import vn.tsolve.console.repository.SignupEmailCodeRepository;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.console.service.SignupService;
import vn.tsolve.platform.service.WorkspaceCatalog;

public class SignupServiceImpl implements SignupService {
    private final SignupEmailCodeRepository codes;
    private final SignupRateLimiter limits;
    private final SignupSiteNameCheck siteNames;
    private final Clock clock;

    public SignupServiceImpl(
            SignupEmailCodeRepository codes,
            WorkspaceSignupRepository signups,
            WorkspaceCatalog catalog,
            SignupRateLimiter limits,
            Clock clock) {
        this.codes = codes;
        this.limits = limits;
        this.siteNames = new SignupSiteNameCheck(catalog, signups, clock);
        this.clock = clock;
    }

    @Override
    public SiteNameAnswer checkSiteName(String verificationToken, String siteName) {
        if (verificationToken == null) throw SignupProblem.verifyAgain();
        String hash = SignupTokens.hash(verificationToken);
        // Rows hold microseconds, so compare at that precision.
        if (!codes.hasLiveToken(hash, clock.instant().truncatedTo(ChronoUnit.MICROS))) {
            throw SignupProblem.verifyAgain();
        }
        limits.siteCheck(hash);
        return siteNames.check(siteName);
    }
}
