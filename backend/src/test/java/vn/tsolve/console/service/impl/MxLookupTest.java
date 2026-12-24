package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import javax.naming.Context;
import javax.naming.NamingException;
import javax.naming.directory.Attributes;
import javax.naming.directory.BasicAttribute;
import javax.naming.directory.BasicAttributes;
import javax.naming.directory.InitialDirContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedConstruction;

class MxLookupTest {

    @Test
    void matchesOnlyGoogleMxSuffixes_AC_001_14() {
        assertThat(MxLookup.google("10 ASPMX.L.GOOGLE.COM.")).isTrue();
        assertThat(MxLookup.google("1 smtp.google.com")).isTrue();
        assertThat(MxLookup.google("5 mx.googlemail.com.")).isTrue();
        assertThat(MxLookup.google("1 mx.fakegoogle.com.")).isFalse();
        assertThat(MxLookup.google("0 .")).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"GOOGLE, false", "OTHER, true", "ERROR, true"})
    void returnsNotGoogleFromLookupOutcome_AC_001_14(String outcome, boolean expectedNotGoogle) {
        var lookup = new MxLookup(Duration.ofSeconds(3)) {
            @Override
            boolean lookup(String domain) throws NamingException {
                return switch (outcome) {
                    case "GOOGLE" -> true;
                    case "OTHER" -> false;
                    default -> throw new NamingException("dns unreachable");
                };
            }
        };

        assertThat(lookup.notGoogle("company.test")).isEqualTo(expectedNotGoogle);
    }

    @Test
    @Timeout(20)
    void returnsTrueAndCancelsTheLookupWhenItTimesOut_AC_001_14() throws InterruptedException {
        var entered = new CountDownLatch(1);
        var cancelled = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        // The timeout is also the time the lookup thread has to start before it is cancelled.
        var lookup = new MxLookup(Duration.ofSeconds(1)) {
            @Override
            boolean lookup(String domain) {
                entered.countDown();
                try {
                    release.await();
                } catch (InterruptedException interrupted) {
                    cancelled.countDown();
                }
                return true;
            }
        };
        try {
            assertThat(lookup.notGoogle("company.test")).isTrue();
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(cancelled.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            release.countDown();
        }
    }

    @Test
    @Timeout(5)
    void returnsTrueAndRestoresInterruptWhenInterrupted_AC_001_14() {
        var release = new CountDownLatch(1);
        var lookup = new MxLookup(Duration.ofSeconds(5)) {
            @Override
            boolean lookup(String domain) {
                try {
                    release.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                return true;
            }
        };
        Thread.currentThread().interrupt();
        try {
            assertThat(lookup.notGoogle("company.test")).isTrue();
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            release.countDown();
            Thread.interrupted();
        }
    }

    static Stream<Arguments> dnsRecords() {
        var multi = new BasicAttributes();
        var mx = new BasicAttribute("MX");
        mx.add("10 mail.other.test.");
        mx.add("20 aspmx.l.google.com.");
        multi.put(mx);
        return Stream.of(
                Arguments.of(new BasicAttributes(), false),
                Arguments.of(new BasicAttributes("MX", "10 mail.other.test."), false),
                Arguments.of(multi, true));
    }

    @ParameterizedTest
    @MethodSource("dnsRecords")
    void queriesDnsMxRecordsAndClosesContext_AC_001_14(Attributes attributes, boolean expectedGoogle)
            throws NamingException {
        var capturedEnv = new AtomicReference<Map<Object, Object>>();
        MockedConstruction.MockInitializer<InitialDirContext> stub = (ctx, init) -> {
            capturedEnv.set(new HashMap<>((Hashtable<?, ?>) init.arguments().getFirst()));
            when(ctx.getAttributes("company.test.", new String[] {"MX"})).thenReturn(attributes);
        };
        try (var contexts = mockConstruction(InitialDirContext.class, stub)) {
            assertThat(new MxLookup(Duration.ofSeconds(3)).lookup("company.test"))
                    .isEqualTo(expectedGoogle);
            verify(contexts.constructed().getFirst()).close();
        }
        assertThat(capturedEnv.get())
                .containsEntry(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.dns.DnsContextFactory")
                .containsEntry("com.sun.jndi.dns.timeout.initial", "3000")
                .containsEntry("com.sun.jndi.dns.timeout.retries", "1");
    }
}
