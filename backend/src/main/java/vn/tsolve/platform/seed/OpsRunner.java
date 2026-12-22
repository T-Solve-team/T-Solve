package vn.tsolve.platform.seed;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.service.OperatorAuditTrail;
import vn.tsolve.platform.service.WorkspaceProvisioning;

/**
 * The operations runner of the {@code ops} profile (STORY-013): {@code create}, {@code suspend}, {@code reactivate} and
 * {@code resend-invitation} for {@code workspace.sh}, and the two restore steps of {@code restore-workspace.sh}
 * (STORY-017), which the usage leaves out: that script is the only way to restore. It prints the address or the rule that refused, never a password or an
 * email, and asks for exactly one exit code.
 */
@Component
@Profile("ops")
public class OpsRunner implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(OpsRunner.class);
    private static final Pattern STEP = Pattern.compile("failed at step (\\d+)");
    private static final String SITE = "--site";
    private static final String ADMIN_EMAIL = "--admin-email";
    private static final String GOOGLE_DOMAIN = "--google-domain";
    private static final String COMPANY_NAME = "--company-name";
    private static final String SNAPSHOT_TIME = "--snapshot-time";
    private static final String CONSENT_REF = "--consent-ref";
    private static final Map<String, List<String>> OPTIONS = Map.of(
            "create", List.of(SITE, ADMIN_EMAIL, GOOGLE_DOMAIN, COMPANY_NAME),
            "suspend", List.of(SITE),
            "reactivate", List.of(SITE),
            "resend-invitation", List.of(SITE),
            "restore-preflight", List.of(SITE),
            "restore-finish", List.of(SITE, SNAPSHOT_TIME, CONSENT_REF));
    private static final String USAGE = "Usage: create --site <name> --admin-email <email> --google-domain <domain> "
            + "--company-name <name> | suspend --site <name> | reactivate --site <name> "
            + "| resend-invitation --site <name>";
    private static final int EXIT_FAILED = 1;
    private static final int EXIT_USAGE = 2;

    private final WorkspaceProvisioning provisioning;
    private final RestoreOpsCommands restore;
    private final OpsAuditRecorder audit;
    private final Environment environment;
    private final IntConsumer exit;

    @Autowired
    public OpsRunner(
            WorkspaceProvisioning provisioning,
            RestoreOpsCommands restore,
            OperatorAuditTrail trail,
            Environment environment,
            ConfigurableApplicationContext context) {
        this(
                provisioning,
                restore,
                trail,
                environment,
                code -> System.exit(SpringApplication.exit(context, () -> code)));
    }

    OpsRunner(
            WorkspaceProvisioning provisioning,
            RestoreOpsCommands restore,
            OperatorAuditTrail trail,
            Environment environment,
            IntConsumer exit) {
        this.provisioning = provisioning;
        this.restore = restore;
        this.audit = new OpsAuditRecorder(trail);
        this.environment = environment;
        this.exit = exit;
    }

    @Override
    public void run(ApplicationArguments args) {
        exit.accept(execute(args.getSourceArgs()));
    }

    private int execute(String[] args) {
        Map<String, String> options = args.length == 0 ? null : parse(args);
        if (options == null) {
            return usage();
        }
        String command = args[0];
        if (!"create".equals(command) && !options.containsKey(SITE)) {
            return usage();
        }
        String user = environment.getProperty("TSOLVE_OPS_ACTOR", "");
        if (user.isBlank()) {
            LOG.error("TSOLVE_OPS_ACTOR is missing or blank: run the command through infra/ops/workspace.sh.");
            return EXIT_FAILED;
        }
        String result = "DONE";
        int code = 0;
        try {
            switch (command) {
                case "create" -> {
                    // A missing option goes on as null: the service refuses it with the rule of that field.
                    WorkspaceSummary created = provisioning.create(
                            options.get(SITE),
                            options.get(ADMIN_EMAIL),
                            options.get(GOOGLE_DOMAIN),
                            options.get(COMPANY_NAME));
                    LOG.info("Workspace created: {}", address(created.siteName()));
                }
                case "suspend" -> {
                    provisioning.suspend(options.get(SITE));
                    LOG.info("Workspace suspended.");
                }
                case "reactivate" -> {
                    provisioning.reactivate(options.get(SITE));
                    LOG.info("Workspace reactivated.");
                }
                case "resend-invitation" -> {
                    provisioning.resendFirstAdminInvitation(options.get(SITE));
                    LOG.info("Invitation queued.");
                }
                case "restore-preflight" -> {
                    var target = restore.preflight(options.get(SITE));
                    // The script reads this line.
                    LOG.info("RESTORE_TARGET {} {} {}", target.workspaceId(), target.dbName(), target.dbUser());
                    return 0; // nothing happened yet: restore-finish records the restore
                }
                case "restore-finish" -> {
                    restore.finish(
                            options.get(SITE),
                            options.get(SNAPSHOT_TIME),
                            options.get(CONSENT_REF),
                            "ops-script:" + user);
                    LOG.info("Workspace restored. It is still Suspended.");
                }
                default -> throw new IllegalStateException("unhandled command");
            }
        } catch (WorkspaceRuleException refusal) {
            LOG.error("Refused: {}{}", refusal.getRule(), undoNote(refusal, ""));
            result = "REFUSED: " + refusal.getRule();
            code = EXIT_FAILED;
        } catch (RestoreOpsCommands.RestoreFailedException failure) {
            LOG.error(
                    "{} ({})",
                    failure.getMessage(),
                    failure.getCause().getClass().getSimpleName());
            result = "FAILED: " + command;
            code = EXIT_FAILED;
        } catch (RuntimeException failure) {
            code = EXIT_FAILED;
            result = "FAILED: " + command;
            String step = "unknown";
            if (failure instanceof IllegalStateException && "create".equals(command)) {
                // Only the step: the message and cause of a failed step can name an email or a connection.
                Matcher matcher = STEP.matcher(String.valueOf(failure.getMessage()));
                step = matcher.find() ? matcher.group(1) : step;
                LOG.error("Provisioning failed at step {}.{}", step, undoNote(failure, " Everything was undone."));
            } else {
                LOG.error("The command failed: {}", failure.getClass().getSimpleName());
            }
            if ("create".equals(command)) {
                result = "FAILED: step " + step;
            }
        }
        return audit.record(user, command, options.get(SITE), result) ? code : EXIT_FAILED;
    }

    /** The options of the command, or null for an unknown command, an unknown or repeated option or a missing value. */
    private static Map<String, String> parse(String[] args) {
        List<String> allowed = OPTIONS.get(args[0]);
        if (allowed == null || args.length % 2 == 0) {
            return null;
        }
        Map<String, String> options = new HashMap<>();
        for (int i = 1; i < args.length; i += 2) {
            if (!allowed.contains(args[i]) || options.put(args[i], args[i + 1]) != null) {
                return null;
            }
        }
        return options;
    }

    /** The note for an undo that failed too (suppressed exceptions), else {@code whenClean}. Fixed text only. */
    private static String undoNote(Throwable failure, String whenClean) {
        return failure.getSuppressed().length == 0
                ? whenClean
                : " The undo also failed: look for a database that is not in the Registry.";
    }

    private int usage() {
        LOG.error(USAGE);
        return EXIT_USAGE;
    }

    private String address(String siteName) {
        String template = environment.getProperty("TSOLVE_SITE_ORIGIN_TEMPLATE", "");
        return template.contains("{slug}") ? template.replace("{slug}", siteName) : siteName;
    }
}
