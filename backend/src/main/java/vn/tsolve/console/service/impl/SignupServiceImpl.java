package vn.tsolve.console.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.exception.ProblemDetails;
import vn.tsolve.console.dto.SignupReceived;
import vn.tsolve.console.dto.SignupSubmit;
import vn.tsolve.console.dto.SiteNameAnswer;
import vn.tsolve.console.exception.SignupProblem;
import vn.tsolve.console.repository.SignupEmailCodeRepository;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.console.service.SignupService;
import vn.tsolve.platform.service.SiteNameRule;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;

public class SignupServiceImpl implements SignupService {
    private static final int COMPANY_NAME_MAX = 200;

    private final SignupEmailCodeRepository codes;
    private final SignupRateLimiter limits;
    private final SignupSiteNameCheck siteNames;
    private final WorkspaceSignupRepository signups;
    private final WorkspaceCatalog catalog;
    private final TransactionTemplate transaction;
    private final EmailOutboxService outbox;
    private final Clock clock;

    public SignupServiceImpl(
            SignupEmailCodeRepository codes,
            WorkspaceSignupRepository signups,
            WorkspaceCatalog catalog,
            SignupRateLimiter limits,
            TransactionTemplate transaction,
            EmailOutboxService outbox,
            Clock clock) {
        this.codes = codes;
        this.signups = signups;
        this.catalog = catalog;
        this.limits = limits;
        this.siteNames = new SignupSiteNameCheck(catalog, signups, clock);
        this.transaction = transaction;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Override
    public SignupReceived submit(String verificationToken, SignupSubmit body) {
        if (verificationToken == null) throw SignupProblem.verifyAgain();
        String hash = SignupTokens.hash(verificationToken);
        String email = transaction.execute(status -> store(hash, body));
        // After commit: a mail that cannot be queued must not undo a stored Sign-up. Task 11 swaps in its template.
        outbox.queuePlatform(new OutboundEmail(
                email,
                "We received your T-Solve sign-up",
                "We received your sign-up for " + body.siteName() + ". An operator will review it.",
                null));
        return new SignupReceived(email);
    }

    /** One transaction: the lock on the token row is held to commit, so a second submit of it finds nothing. */
    private String store(String tokenHash, SignupSubmit body) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var code = codes.lockVerified(tokenHash, now).orElseThrow(SignupProblem::verifyAgain);
        String company = trimSpaces(body.companyName());
        if (company.isEmpty()) throw refused("companyName", "MSG01", Map.of());
        if (company.codePointCount(0, company.length()) > COMPANY_NAME_MAX) {
            throw refused("companyName", ProblemDetails.UNEXPECTED_ERROR, Map.of("reason", "COMPANY_NAME_TOO_LONG"));
        }
        String site = body.siteName() == null ? "" : body.siteName();
        if (!SiteNameRule.isValid(site)) throw refused("siteName", "MSG126", Map.of());
        if (SiteNameRule.isReserved(site)) throw refused("siteName", "MSG139", Map.of());

        String email = code.email().toLowerCase(Locale.ROOT);
        String domain = email.substring(email.lastIndexOf('@') + 1);
        signups.lockEmail(email);
        if (signups.hasProvisioning(email)) throw SignupProblem.provisioning();
        // Replace first: this address's own PENDING holds nothing, and a refusal below rolls the replace back.
        signups.replacePending(email);
        if (catalog.findBySiteName(site).isPresent() || signups.holdsSiteName(site)) throw taken("siteName", "MSG125");
        if (signups.holdsDomain(domain)
                || catalog.findAll().stream().anyMatch(w -> domain.equalsIgnoreCase(w.googleDomain()))) {
            throw taken("email", "MSG138");
        }
        try {
            signups.insertPending(company, site, domain, email, code.mxNotGoogle(), now);
        } catch (DuplicateKeyException race) {
            // Another submit got in between the checks and the insert; the unique index decides.
            if (race.getMostSpecificCause() instanceof org.postgresql.util.PSQLException cause
                    && cause.getServerErrorMessage() != null) {
                String constraint = String.valueOf(cause.getServerErrorMessage().getConstraint());
                if (constraint.equals("ux_workspace_signup_open_site")) throw taken("siteName", "MSG125");
                if (constraint.equals("ux_workspace_signup_open_domain")) throw taken("email", "MSG138");
            }
            throw race;
        }
        codes.consume(code.attemptId(), now);
        return email;
    }

    private static SignupProblem refused(String field, String code, Map<String, Object> params) {
        return SignupProblem.field(HttpStatus.BAD_REQUEST, field, code, params);
    }

    private static SignupProblem taken(String field, String code) {
        return SignupProblem.field(HttpStatus.CONFLICT, field, code, Map.of());
    }

    /** ASCII spaces only: the spec does not say which other Unicode spaces count. */
    private static String trimSpaces(String value) {
        if (value == null) return "";
        int from = 0;
        int to = value.length();
        while (from < to && value.charAt(from) == ' ') from++;
        while (to > from && value.charAt(to - 1) == ' ') to--;
        return value.substring(from, to);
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
