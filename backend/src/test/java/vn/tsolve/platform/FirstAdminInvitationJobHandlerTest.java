package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.AccountEmailLookup;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.platform.service.impl.FirstAdminInvitationJobHandler;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;
import vn.tsolve.worker.support.FixedWorkspaceCatalog;

@ExtendWith(OutputCaptureExtension.class)
class FirstAdminInvitationJobHandlerTest {

    private static final UUID WORKSPACE_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID ACCOUNT_ID = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
    private static final String ADMIN_EMAIL = "admin@bluefin-demo.io.vn";
    private static final String SITE_NAME = "bluefin-demo";
    private static final String COMPANY_NAME = "Bluefin demo";
    private static final String TEMPLATE = "https://{slug}.tsolve.test";
    private static final String SITE_ADDRESS = "https://bluefin-demo.tsolve.test";

    private final TenantContext tenantContext = new ThreadLocalTenantContext(WORKSPACE_ID::equals);
    private final RecordingOutbox outbox = new RecordingOutbox(tenantContext);
    private final List<List<UUID>> lookupCalls = new ArrayList<>();

    @Test
    @DisplayName("AC-013.17 the handler type is platform.first-admin-invitation")
    void handlerTypeIsPlatformFirstAdminInvitation_AC_013_17() {
        FirstAdminInvitationJobHandler handler = handler(emailOf(ADMIN_EMAIL), catalog(COMPANY_NAME), TEMPLATE);

        assertThat(handler.handlerType())
                .isEqualTo("platform.first-admin-invitation")
                .isEqualTo(FirstAdminInvitationJobHandler.TYPE);
    }

    @Test
    @DisplayName("AC-013.17 AC-013.18 edge 62 execute queues one email to the Admin with the exact subject and "
            + "plain-text body while the Workspace is bound, and logs only the two ids")
    void executeQueuesOneEmailToTheAdminAndLogsOnlyIds_AC_013_17_AC_013_18_edge_62(CapturedOutput output) {
        FirstAdminInvitationJobHandler handler = handler(emailOf(ADMIN_EMAIL), catalog(COMPANY_NAME), TEMPLATE);

        tenantContext.runIn(WORKSPACE_ID, () -> handler.execute(ACCOUNT_ID));

        assertThat(lookupCalls).containsExactly(List.of(WORKSPACE_ID, ACCOUNT_ID));
        assertThat(outbox.emails).hasSize(1);
        OutboundEmail email = outbox.emails.getFirst();
        assertThat(email.recipient()).isEqualTo(ADMIN_EMAIL);
        assertThat(email.subject()).isEqualTo("Your T-Solve Workspace Bluefin demo is ready");
        assertThat(email.bodyText().lines().toList())
                .containsExactly(
                        "Hello,",
                        "",
                        "The T-Solve Workspace \"Bluefin demo\" has been created for you, and you are its first"
                                + " Admin.",
                        "Open the Workspace site: " + SITE_ADDRESS,
                        "Sign in with Google, using this email address.");
        assertThat(outbox.boundWorkspaces).containsExactly(Optional.of(WORKSPACE_ID));

        assertThat(output.getOut().lines()).anySatisfy(line -> assertThat(line)
                .contains("INFO")
                .contains("FirstAdminInvitationJobHandler")
                .contains(WORKSPACE_ID.toString())
                .contains(ACCOUNT_ID.toString()));
        assertThat(output.getAll()).doesNotContain(ADMIN_EMAIL).doesNotContain("@");
    }

    @Test
    @DisplayName("AC-013.17 the HTML body has the same lines with the site address as its only link")
    void htmlBodyHasTheSameLinesWithTheSiteAddressAsItsOnlyLink_AC_013_17() {
        FirstAdminInvitationJobHandler handler = handler(emailOf(ADMIN_EMAIL), catalog(COMPANY_NAME), TEMPLATE);

        tenantContext.runIn(WORKSPACE_ID, () -> handler.execute(ACCOUNT_ID));

        OutboundEmail email = outbox.emails.getFirst();
        String html = email.bodyHtml();
        assertThat(html).isNotBlank();
        assertThat(countOccurrences(html, "<a ")).isEqualTo(1);
        assertThat(html).containsPattern("<a\\s[^>]*href=[\"']" + Pattern.quote(SITE_ADDRESS) + "[\"']");
        assertThat(htmlTextLines(html)).isEqualTo(nonBlankLines(email.bodyText()));
    }

    @Test
    @DisplayName("edge 71d the company name is HTML-escaped in the HTML body and kept as is in the subject and the "
            + "text body")
    void companyNameIsHtmlEscapedOnlyInTheHtmlBody_edge_71d() {
        String name = "Bluefin & Co <b>demo</b> \"x\"";
        FirstAdminInvitationJobHandler handler = handler(emailOf(ADMIN_EMAIL), catalog(name), TEMPLATE);

        tenantContext.runIn(WORKSPACE_ID, () -> handler.execute(ACCOUNT_ID));

        OutboundEmail email = outbox.emails.getFirst();
        assertThat(email.bodyHtml())
                .contains("Bluefin &amp; Co &lt;b&gt;demo&lt;/b&gt;")
                .doesNotContain("<b>")
                .doesNotContain("</b>")
                .doesNotContain("\"x\"");
        assertThat(htmlTextLines(email.bodyHtml())).isEqualTo(nonBlankLines(email.bodyText()));
        assertThat(email.subject()).isEqualTo("Your T-Solve Workspace " + name + " is ready");
        assertThat(email.bodyText()).contains("\"" + name + "\"");
    }

    @Test
    @DisplayName("edge 71e a company name with line breaks or control characters gives a one-line subject and the "
            + "text body keeps the name")
    void companyNameWithControlCharactersGivesAOneLineSubject_edge_71e() {
        String name = "Blue\nfin\r\n\tdemo\u0007 Co";
        FirstAdminInvitationJobHandler handler = handler(emailOf(ADMIN_EMAIL), catalog(name), TEMPLATE);

        tenantContext.runIn(WORKSPACE_ID, () -> handler.execute(ACCOUNT_ID));

        OutboundEmail email = outbox.emails.getFirst();
        assertThat(email.subject()).isEqualTo("Your T-Solve Workspace Blue fin demo Co is ready");
        assertThat(email.bodyText()).contains("\"" + name + "\"");
    }

    @Test
    @DisplayName("edge 71e a company name so long that the subject would pass 255 characters is cut so the whole "
            + "subject is at most 255 characters")
    void longCompanyNameKeepsTheSubjectWithinTheOutboxLimit_edge_71e() {
        String astral = "😀".repeat(200);
        String ascii = "A".repeat(200);
        for (String name : List.of(astral, ascii)) {
            FirstAdminInvitationJobHandler handler = handler(emailOf(ADMIN_EMAIL), catalog(name), TEMPLATE);

            tenantContext.runIn(WORKSPACE_ID, () -> handler.execute(ACCOUNT_ID));
        }

        assertThat(outbox.emails).hasSize(2);
        for (OutboundEmail email : outbox.emails) {
            assertThat(email.subject().length()).isLessThanOrEqualTo(255);
            assertThat(email.subject()).startsWith("Your T-Solve Workspace ").endsWith(" is ready");
        }
        OutboundEmail cut = outbox.emails.get(0);
        assertThat(cut.subject()).isNotEqualTo("Your T-Solve Workspace " + astral + " is ready");
        // no half of a surrogate pair is left at the cut
        assertThat(new String(cut.subject().getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8))
                .isEqualTo(cut.subject());
        assertThat(cut.bodyText()).contains(astral);
        assertThat(outbox.emails.get(1).subject()).isEqualTo("Your T-Solve Workspace " + ascii + " is ready");
    }

    @Test
    @DisplayName("AC-013.18 edge 71c a failed email lookup fails the job, queues nothing and logs only the ids")
    void failedEmailLookupFailsTheJobAndQueuesNothing_AC_013_18_edge_71c(CapturedOutput output) {
        AccountEmailLookup failing = (workspaceId, accountId) -> {
            throw new IllegalStateException("no such Account in the Workspace");
        };
        FirstAdminInvitationJobHandler handler = handler(failing, catalog(COMPANY_NAME), TEMPLATE);

        assertThatThrownBy(() -> tenantContext.runIn(WORKSPACE_ID, () -> handler.execute(ACCOUNT_ID)))
                .isInstanceOf(RuntimeException.class);

        assertThat(outbox.attempts.get()).isZero();
        assertThat(outbox.emails).isEmpty();
        assertThat(output.getAll()).doesNotContain("@");
    }

    @Test
    @DisplayName("AC-013.18 edge 62 edge 70 when the outbox cannot store the row the job fails and no thrown message "
            + "or log holds the address")
    void outboxFailureFailsTheJobWithoutLeakingTheAddress_AC_013_18_edge_62_edge_70(CapturedOutput output) {
        outbox.failure = new IllegalStateException("Failing row contains (" + ADMIN_EMAIL + ")");
        FirstAdminInvitationJobHandler handler = handler(emailOf(ADMIN_EMAIL), catalog(COMPANY_NAME), TEMPLATE);

        Throwable thrown = catchThrowable(() -> tenantContext.runIn(WORKSPACE_ID, () -> handler.execute(ACCOUNT_ID)));

        assertThat(thrown).isInstanceOf(FirstAdminInvitationJobHandler.InvitationNotQueuedException.class);
        assertThat(thrown.getCause()).isNull();
        assertThat(outbox.attempts.get()).isEqualTo(1);
        assertThat(describe(thrown)).doesNotContain(ADMIN_EMAIL);
        assertThat(output.getAll()).doesNotContain(ADMIN_EMAIL);
    }

    @Test
    @DisplayName("AC-013.18 edge 71c edge 62 a Workspace missing from the catalog fails the job, queues nothing and "
            + "leaks no address")
    void workspaceMissingFromTheCatalogFailsTheJobWithoutLeakingTheAddress_AC_013_18_edge_71c_edge_62(
            CapturedOutput output) {
        WorkspaceCatalog empty = new FixedWorkspaceCatalog(Map.of());
        FirstAdminInvitationJobHandler handler = handler(emailOf(ADMIN_EMAIL), empty, TEMPLATE);

        Throwable thrown = catchThrowable(() -> tenantContext.runIn(WORKSPACE_ID, () -> handler.execute(ACCOUNT_ID)));

        assertThat(thrown).isInstanceOf(RuntimeException.class);
        assertThat(outbox.attempts.get()).isZero();
        assertThat(outbox.emails).isEmpty();
        assertThat(describe(thrown)).doesNotContain(ADMIN_EMAIL);
        assertThat(output.getAll()).doesNotContain(ADMIN_EMAIL);
    }

    @Test
    @DisplayName("AC-013.17 edge 71c a blank site template fails the job, names TSOLVE_SITE_ORIGIN_TEMPLATE and "
            + "queues nothing")
    void blankSiteTemplateFailsTheJobAndNamesTheVariable_AC_013_17_edge_71c(CapturedOutput output) {
        for (String blank : List.of("", "   ")) {
            FirstAdminInvitationJobHandler handler = handler(emailOf(ADMIN_EMAIL), catalog(COMPANY_NAME), blank);

            Throwable thrown =
                    catchThrowable(() -> tenantContext.runIn(WORKSPACE_ID, () -> handler.execute(ACCOUNT_ID)));

            assertThat(thrown).isInstanceOf(RuntimeException.class);
            assertThat(describe(thrown)).contains("TSOLVE_SITE_ORIGIN_TEMPLATE").doesNotContain(ADMIN_EMAIL);
        }
        assertThat(outbox.attempts.get()).isZero();
        assertThat(outbox.emails).isEmpty();
        assertThat(output.getAll()).doesNotContain(ADMIN_EMAIL);
    }

    private FirstAdminInvitationJobHandler handler(
            AccountEmailLookup lookup, WorkspaceCatalog catalog, String siteOriginTemplate) {
        AccountEmailLookup recording = (workspaceId, accountId) -> {
            lookupCalls.add(List.of(workspaceId, accountId));
            return lookup.emailOf(workspaceId, accountId);
        };
        return new FirstAdminInvitationJobHandler(tenantContext, recording, catalog, outbox, siteOriginTemplate);
    }

    private static AccountEmailLookup emailOf(String email) {
        return (workspaceId, accountId) -> email;
    }

    /** The Workspace {@code WORKSPACE_ID} with site name bluefin-demo and the given company name. */
    private static WorkspaceCatalog catalog(String companyName) {
        return new FixedWorkspaceCatalog(Map.of(WORKSPACE_ID, WorkspaceStatus.ACTIVE)) {
            @Override
            public Optional<WorkspaceSummary> findById(UUID workspaceId) {
                return super.findById(workspaceId)
                        .map(base -> new WorkspaceSummary(
                                base.id(),
                                SITE_NAME,
                                companyName,
                                base.status(),
                                base.googleDomain(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty()));
            }
        };
    }

    /** The text of the exception and of every cause and suppressed exception. */
    private static String describe(Throwable thrown) {
        StringBuilder text = new StringBuilder();
        for (Throwable current = thrown; current != null; current = current.getCause()) {
            text.append(current).append('\n');
            for (Throwable suppressed : current.getSuppressed()) {
                text.append(suppressed).append('\n');
            }
        }
        return text.toString();
    }

    private static int countOccurrences(String text, String part) {
        int count = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            count++;
        }
        return count;
    }

    private static List<String> nonBlankLines(String text) {
        return text.lines().map(String::strip).filter(line -> !line.isEmpty()).toList();
    }

    /** The visible lines of an HTML body: block tags end a line, other tags vanish, entities are decoded. */
    private static List<String> htmlTextLines(String html) {
        String text = html.replaceAll("(?i)</?(p|div|br|li|ul|ol|h[1-6]|table|tr|td|body|html|head)\\b[^>]*>", "\n")
                .replaceAll("<[^>]+>", "")
                .replace("&quot;", "\"")
                .replace("&#34;", "\"")
                .replace("&#x22;", "\"")
                .replace("&#39;", "'")
                .replace("&#x27;", "'")
                .replace("&apos;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&");
        return nonBlankLines(text);
    }

    /** Records each queued email and the Workspace bound at that moment; can be told to fail. */
    private static final class RecordingOutbox implements EmailOutboxService {
        final List<OutboundEmail> emails = new ArrayList<>();
        final List<Optional<UUID>> boundWorkspaces = new ArrayList<>();
        final AtomicInteger attempts = new AtomicInteger();
        private final TenantContext tenantContext;
        RuntimeException failure;

        RecordingOutbox(TenantContext tenantContext) {
            this.tenantContext = tenantContext;
        }

        @Override
        public UUID queue(OutboundEmail email) {
            attempts.incrementAndGet();
            boundWorkspaces.add(tenantContext.currentWorkspaceId());
            if (failure != null) {
                throw failure;
            }
            emails.add(email);
            return UUID.randomUUID();
        }
    }
}
