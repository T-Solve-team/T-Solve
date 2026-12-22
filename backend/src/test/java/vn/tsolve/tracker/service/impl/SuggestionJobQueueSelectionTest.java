package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import vn.tsolve.tracker.service.SuggestionJobQueue;
import vn.tsolve.tracker.service.SuggestionJobService;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;
import vn.tsolve.worker.service.WorkerTenantService;

/**
 * Which queue the app wires: the worker's when it is enabled, the web one that queues for the worker process when web
 * jobs are enabled (AC-011.10), the in-process one otherwise (AC-011.9).
 */
class SuggestionJobQueueSelectionTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(SuggestionJobService.class, () -> mock(SuggestionJobService.class))
            .withBean(TenantJobService.class, () -> mock(TenantJobService.class))
            .withBean(WorkerTenantService.class, () -> mock(WorkerTenantService.class))
            .withBean(WebJobQueue.class, () -> mock(WebJobQueue.class))
            .withUserConfiguration(
                    InProcessSuggestionJobQueue.class, WorkerSuggestionJobQueue.class, WebSuggestionJobQueue.class);

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            nullValues = "NONE",
            value = {
                "NONE | NONE | InProcessSuggestionJobQueue",
                "tsolve.worker.enabled=false | NONE | InProcessSuggestionJobQueue",
                "tsolve.worker.enabled=true | NONE | WorkerSuggestionJobQueue",
                "tsolve.worker.web-jobs-enabled=true | NONE | WebSuggestionJobQueue",
                "tsolve.worker.web-jobs-enabled=true | tsolve.worker.enabled=true | WorkerSuggestionJobQueue"
            })
    void selectsTheQueueFromTheWorkerSettings_AC_011_1_AC_011_9_AC_011_10_BUG_342(
            String first, String second, String expected) {
        String[] properties = java.util.stream.Stream.of(first, second)
                .filter(java.util.Objects::nonNull)
                .toArray(String[]::new);

        runner.withPropertyValues(properties).run(context -> assertThat(
                        context.getBean(SuggestionJobQueue.class).getClass().getSimpleName())
                .isEqualTo(expected));
    }
}
