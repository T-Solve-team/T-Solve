package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.console.config.ConsoleProperties;
import vn.tsolve.console.dto.SignupReview;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.console.service.SignupReviewService;

@ExtendWith(OutputCaptureExtension.class)
class ProvisioningTimeoutJobTest {
    private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");

    @Test
    @SuppressWarnings("unchecked")
    void reconcilesTimedOutSignupsAndContinuesAfterFailure_AC_004_7(CapturedOutput output) {
        var signups = mock(WorkspaceSignupRepository.class);
        var reviews = mock(SignupReviewService.class);
        var clocks = (ObjectProvider<Clock>) mock(ObjectProvider.class);
        when(clocks.getIfAvailable(any())).thenReturn(Clock.fixed(NOW, ZoneOffset.UTC));
        var settings = new ConsoleProperties(
                List.of(), 10, 5, 60, 5, 10, 30, 30, 30, 10, 0.05, 20, 24, 300, 100, 30, null, null, null, null, null,
                3, 15);
        var first = claim("alpha");
        var second = claim("beta");
        var third = claim("gamma");
        when(signups.timedOut(NOW.minus(Duration.ofMinutes(10)))).thenReturn(List.of(first, second, third));
        doThrow(new IllegalStateException("alice@beta.test")).when(reviews).reconcile(second);

        new ProvisioningTimeoutJob(signups, reviews, clocks, settings).reconcile();

        verify(signups).timedOut(NOW.minus(Duration.ofMinutes(10)));
        verify(reviews).reconcile(first);
        verify(reviews).reconcile(second);
        verify(reviews).reconcile(third);
        assertThat(output.getAll())
                .contains(second.signupId().toString(), "IllegalStateException")
                .doesNotContain("alice@beta.test");
    }

    private static SignupReview claim(String site) {
        return new SignupReview(
                UUID.randomUUID(),
                site,
                site,
                site + ".test",
                "alice@" + site + ".test",
                NOW.minus(Duration.ofMinutes(20)),
                "PROVISIONING",
                1,
                false,
                "operator@tsolve.io.vn",
                NOW.minus(Duration.ofMinutes(15)),
                null,
                null,
                null,
                null);
    }
}
