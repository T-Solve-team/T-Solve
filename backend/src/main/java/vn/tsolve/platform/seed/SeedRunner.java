package vn.tsolve.platform.seed;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.IntConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.platform.dto.SeedWorkspace;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.exception.WorkspaceCreationFailedException;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.service.DemoSeedContributor;
import vn.tsolve.platform.service.SiteNameRule;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.platform.service.WorkspaceProvisioning;

@Component
@Profile("seed")
public class SeedRunner implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(SeedRunner.class);
    private static final String REFUSED = "Seeding requires TSOLVE_ENVIRONMENT to be dev or staging.";

    private final WorkspaceProvisioning provisioning;
    private final WorkspaceCatalog catalog;
    private final ObjectMapper json;
    private final Environment environment;
    private final TenantContext tenants;
    private final List<DemoSeedContributor> contributors;
    private final IntConsumer exit;

    @Autowired
    public SeedRunner(
            WorkspaceProvisioning provisioning,
            WorkspaceCatalog catalog,
            ObjectMapper json,
            Environment environment,
            TenantContext tenants,
            ObjectProvider<DemoSeedContributor> contributors,
            ConfigurableApplicationContext context) {
        this(
                provisioning,
                catalog,
                json,
                environment,
                tenants,
                contributors.stream().toList(),
                code -> System.exit(SpringApplication.exit(context, () -> code)));
    }

    public SeedRunner(
            WorkspaceProvisioning provisioning,
            WorkspaceCatalog catalog,
            ObjectMapper json,
            Environment environment,
            TenantContext tenants,
            List<DemoSeedContributor> contributors,
            IntConsumer exit) {
        this.provisioning = provisioning;
        this.catalog = catalog;
        this.json = json;
        this.environment = environment;
        this.tenants = tenants;
        this.contributors = contributors;
        this.exit = exit;
    }

    // ApplicationRunner runs after the Registry pool and its Liquibase bean have been initialized.
    @Bean
    static BeanFactoryPostProcessor seedEnvironmentGuard(Environment environment) {
        return factory -> {
            if (!allowed(environment)) {
                throw new IllegalStateException(REFUSED);
            }
        };
    }

    private static boolean allowed(Environment environment) {
        String name = environment.getProperty("TSOLVE_ENVIRONMENT");
        return "dev".equals(name) || "staging".equals(name);
    }

    @Override
    public void run(ApplicationArguments args) {
        exit.accept(execute());
    }

    private int execute() {
        if (!allowed(environment)) {
            LOG.error(REFUSED);
            return 1;
        }
        SeedData data;
        try {
            File file = new File(environment.getRequiredProperty("TSOLVE_SEED_FILE"));
            data = json.readValue(file, SeedData.class);
            if (data == null
                    || data.workspaces() == null
                    || data.workspaces().isEmpty()
                    || data.workspaces().stream().anyMatch(Objects::isNull)) {
                LOG.error("TSOLVE_SEED_FILE must contain Workspace entries.");
                return 1;
            }
        } catch (IOException | RuntimeException failure) {
            LOG.error("Cannot read TSOLVE_SEED_FILE.");
            return 1;
        }

        for (SeedData.Workspace workspace : data.workspaces()) {
            String site = workspace.siteName() == null
                    ? ""
                    : workspace.siteName().trim().toLowerCase(Locale.ROOT);
            String label = SiteNameRule.isValid(site) ? site : "<invalid site name>";
            try {
                if (catalog.findBySiteName(site).isPresent()) {
                    LOG.info("Workspace {} already exists, skipped", label);
                    continue;
                }
                WorkspaceSummary created = provisioning.create(
                        workspace.siteName(),
                        workspace.adminEmail(),
                        workspace.googleDomain(),
                        workspace.companyName());
                LOG.info("Workspace {} created", label);
                if (!seedModules(created, label, workspace.modules())) {
                    return 1;
                }
            } catch (WorkspaceRuleException refusal) {
                LOG.error("Workspace {} refused: {}", label, refusal.getRule());
                return 1;
            } catch (WorkspaceCreationFailedException failure) {
                LOG.error("Provisioning failed for Workspace {} at step {}.", label, failure.step());
                return 1;
            } catch (RuntimeException failure) {
                LOG.error(
                        "Provisioning failed for Workspace {}: {}",
                        label,
                        failure.getClass().getSimpleName());
                return 1;
            }
        }
        return 0;
    }

    private boolean seedModules(WorkspaceSummary created, String site, JsonNode modules) {
        if (modules == null) {
            return true;
        }
        record Step(int order, DemoSeedContributor contributor, JsonNode data) {}

        List<Step> steps = new ArrayList<>();
        String name = "";
        try {
            for (DemoSeedContributor contributor : contributors) {
                Class<?> type = AopUtils.getTargetClass(contributor);
                name = type.getSimpleName();
                String module =
                        type.getPackageName().substring("vn.tsolve.".length()).split("\\.", 2)[0];
                JsonNode data = modules.get(module);
                if (data != null && !data.isNull()) {
                    steps.add(new Step(contributor.order(), contributor, data));
                }
            }
            steps.sort(Comparator.comparingInt(Step::order));
            for (Step step : steps) {
                name = AopUtils.getTargetClass(step.contributor()).getSimpleName();
                var workspace = new SeedWorkspace(created.id(), site, step.data());
                tenants.runIn(created.id(), () -> step.contributor().seed(workspace));
            }
        } catch (RuntimeException failure) {
            LOG.error("Workspace {} failed in contributor {}.", site, name);
            return false;
        }
        return true;
    }
}
