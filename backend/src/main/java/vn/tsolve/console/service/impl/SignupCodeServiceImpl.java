package vn.tsolve.console.service.impl;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.UriComponentsBuilder;
import vn.tsolve.console.config.ConsoleProperties;
import vn.tsolve.console.dto.SignupAttemptState;
import vn.tsolve.console.dto.SignupCodeCheck;
import vn.tsolve.console.dto.SignupCodeSent;
import vn.tsolve.console.dto.SignupEmailCheck;
import vn.tsolve.console.dto.SignupVerified;
import vn.tsolve.console.entity.SignupEmailCode;
import vn.tsolve.console.exception.SignupProblem;
import vn.tsolve.console.repository.SignupEmailCodeRepository;
import vn.tsolve.console.service.SignupCodeService;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.worker.service.EmailOutboxService;

public class SignupCodeServiceImpl implements SignupCodeService {
    private static final SignupAttemptState PENDING = new SignupAttemptState(false, null, null);
    private final ConsoleProperties settings;
    private final SignupEmailCodeRepository codes;
    private final WorkspaceCatalog catalog;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final MxLookup mx;
    private final SignupRateLimiter limits;
    private final EmailOutboxService outbox;
    private final String origin;

    public SignupCodeServiceImpl(
            ConsoleProperties settings,
            SignupEmailCodeRepository codes,
            WorkspaceCatalog catalog,
            TransactionTemplate transaction,
            Clock clock,
            MxLookup mx,
            SignupRateLimiter limits,
            EmailOutboxService outbox,
            String origin) {
        this.settings = settings;
        this.codes = codes;
        this.catalog = catalog;
        this.transaction = transaction;
        this.clock = clock;
        this.mx = mx;
        this.limits = limits;
        this.outbox = outbox;
        this.origin = origin;
    }

    @Override
    public SignupEmailCheck check(String email, String ip) {
        limits.emailCheck(ip);
        String domain = domain(normalize(email));
        return new SignupEmailCheck(free(domain), mx.notGoogle(domain));
    }

    @Override
    public SignupCodeSent request(String email, String ip) {
        String address = normalize(email);
        String domain = domain(address);
        if (free(domain)) throw SignupProblem.freeMail();
        limits.code(address, ip);
        boolean notGoogle = mx.notGoogle(domain);
        String code = SignupTokens.code();
        String link = SignupTokens.link();
        var mail = SignupCodeEmail.create(address, code, link, origin);
        UUID id = UUID.randomUUID();
        Instant now = now();
        var row = new SignupEmailCode(
                id,
                address,
                SignupTokens.hash(code),
                SignupTokens.hash(link),
                null,
                0,
                now,
                now.plus(settings.signupCodeTtlMinutes(), ChronoUnit.MINUTES),
                "SENT",
                null,
                notGoogle);
        transaction.executeWithoutResult(status -> codes.replaceAndInsert(row));
        outbox.queuePlatform(mail);
        return new SignupCodeSent(id, mask(address));
    }

    @Override
    public SignupVerified verify(SignupCodeCheck check) {
        // Return a wrong-guess result through commit. Throwing from the callback would roll back its counter.
        Verification result = transaction.execute(status -> {
            var row = parse(check.attemptId())
                    .flatMap(codes::lockAttempt)
                    .orElseThrow(() -> SignupProblem.refused("EXPIRED"));
            Instant now = now();
            String reason = refusal(row, now);
            if (reason != null) throw SignupProblem.refused(reason);
            if (check.code() == null || !SignupTokens.matches(check.code(), row.codeHash())) {
                int left = settings.signupCodeMaxAttempts() - row.wrongTries() - 1;
                codes.wrong(row.attemptId(), left <= 0, now);
                return new Verification(null, left <= 0 ? SignupProblem.refused("LOCKED") : SignupProblem.wrong(left));
            }
            return new Verification(finish(row, now), null);
        });
        if (result.problem() != null) throw result.problem();
        return result.verified();
    }

    private record Verification(SignupVerified verified, SignupProblem problem) {}

    @Override
    public URI link(String token) {
        return transaction.execute(status -> {
            var locked = codes.lockLink(SignupTokens.hash(token));
            if (locked.isEmpty()) return URI.create("/signup/link?reason=unknown");
            var row = locked.get();
            Instant now = now();
            String reason = refusal(row, now);
            if (reason == null) {
                var verified = finish(row, now);
                if (verified.verificationToken() != null) {
                    return URI.create("/signup/company#token=" + verified.verificationToken());
                }
                // An existing site consumes the link. The requesting browser gets the site via polling.
                reason = "USED";
            }
            return UriComponentsBuilder.fromPath("/signup/link")
                    .queryParam("reason", reason.toLowerCase(Locale.ROOT))
                    .queryParam("email", mask(row.email()))
                    .build()
                    .encode()
                    .toUri();
        });
    }

    private static String refusal(SignupEmailCode row, Instant now) {
        return switch (row.state()) {
            case "VERIFIED", "CONSUMED" -> "USED";
            case "SENT" -> now.isBefore(row.expiresAt()) ? null : "EXPIRED";
            default -> row.state();
        };
    }

    private SignupVerified finish(SignupEmailCode row, Instant now) {
        UUID id = row.attemptId();
        var existing = site(row.email());
        if (existing.isPresent()) {
            codes.consume(id, now);
            return new SignupVerified(null, existing.get());
        }
        // now() is already at microseconds, so this is exactly the value polling will read back.
        Instant until = now.plus(settings.signupVerifiedMinutes(), ChronoUnit.MINUTES);
        String token = SignupTokens.verification(settings.signupTokenSecret(), id, until);
        codes.verified(id, now, until, SignupTokens.hash(token));
        return new SignupVerified(token, null);
    }

    @Override
    public SignupAttemptState poll(String attemptId) {
        var attempt = parse(attemptId).flatMap(codes::find);
        if (attempt.isEmpty()) return PENDING;
        var row = attempt.get();
        if ("CONSUMED".equals(row.state()) && row.verificationTokenHash() == null) {
            return site(row.email())
                    .map(url -> new SignupAttemptState(true, null, url))
                    .orElse(PENDING);
        }
        if (!"VERIFIED".equals(row.state()) || !now().isBefore(row.verifiedUntil())) return PENDING;
        String token = SignupTokens.verification(settings.signupTokenSecret(), row.attemptId(), row.verifiedUntil());
        return SignupTokens.matches(token, row.verificationTokenHash())
                ? new SignupAttemptState(true, token, null)
                : PENDING;
    }

    private Optional<String> site(String email) {
        String domain = domain(email);
        return catalog.findAll().stream()
                .filter(w -> domain.equalsIgnoreCase(w.googleDomain()))
                .map(w -> origin.replace("{slug}", w.siteName()))
                .findFirst();
    }

    // PostgreSQL timestamptz rounds to microseconds; compare at the precision the rows are stored with.
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static Optional<UUID> parse(String value) {
        try {
            UUID id = UUID.fromString(value);
            return id.toString().equalsIgnoreCase(value) ? Optional.of(id) : Optional.empty();
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    private boolean free(String domain) {
        return settings.signupFreeEmailDomains().stream().anyMatch(domain::equalsIgnoreCase);
    }

    private static String domain(String email) {
        return email.substring(email.lastIndexOf('@') + 1);
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private static String mask(String email) {
        return email.substring(0, email.offsetByCodePoints(0, 1)) + "***@" + domain(email);
    }
}
