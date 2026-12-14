package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;

@ExtendWith(OutputCaptureExtension.class)
class AnswerLinkBuilderTest {

    private static final UUID WORKSPACE = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final String TOKEN = "a".repeat(AnswerTokens.TOKEN_LENGTH);

    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
    private final TenantContext tenants = mock(TenantContext.class);

    @Test
    void buildsTheAnswerLinkOnTheBoundWorkspacesSite_TR3() {
        bound("acme");

        assertThat(builder("https://{slug}.tsolve.io.vn/").link(TOKEN))
                .isEqualTo("https://acme.tsolve.io.vn/answer/" + TOKEN);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"https://tsolve.io.vn"})
    void failsWithAConfigurationErrorLoggedOnceWhenTheTemplateIsMissing_E119(String template, CapturedOutput output) {
        AnswerLinkBuilder builder = builder(template);

        assertThatThrownBy(() -> builder.link(TOKEN))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TSOLVE_SITE_ORIGIN_TEMPLATE")
                .hasMessageNotContaining(TOKEN);
        assertThatThrownBy(() -> builder.link(TOKEN)).isInstanceOf(IllegalStateException.class);
        assertThat(output.getOut().split("TSOLVE_SITE_ORIGIN_TEMPLATE", -1)).hasSize(2);
        assertThat(output).doesNotContain(TOKEN);
    }

    @Test
    void failsWithoutTheTokenInTheMessageWithNoSiteOrNoCatalog_E113() {
        given(tenants.requireWorkspaceId()).willReturn(WORKSPACE);
        given(catalog.findById(WORKSPACE))
                .willReturn(
                        Optional.empty(),
                        Optional.of(new WorkspaceSummary(
                                WORKSPACE,
                                " ",
                                "Acme",
                                null,
                                null,
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty())));
        AnswerLinkBuilder noCatalog = new AnswerLinkBuilder(
                new StaticListableBeanFactory().getBeanProvider(WorkspaceCatalog.class), tenants, "https://{slug}.t");

        for (AnswerLinkBuilder builder :
                List.of(builder("https://{slug}.tsolve.io.vn"), builder("https://{slug}.t"), noCatalog)) {
            assertThatThrownBy(() -> builder.link(TOKEN))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageNotContaining(TOKEN);
        }
    }

    private void bound(String siteName) {
        WorkspaceSummary workspace = new WorkspaceSummary(
                WORKSPACE, siteName, "Acme", null, null, Optional.empty(), Optional.empty(), Optional.empty());
        given(tenants.requireWorkspaceId()).willReturn(WORKSPACE);
        given(catalog.findById(WORKSPACE)).willReturn(Optional.of(workspace));
    }

    private AnswerLinkBuilder builder(String template) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory(Map.of("workspaceCatalog", catalog));
        return new AnswerLinkBuilder(beans.getBeanProvider(WorkspaceCatalog.class), tenants, template);
    }
}
