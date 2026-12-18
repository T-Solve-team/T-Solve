package vn.tsolve.tracker.service.impl;

import static org.mockito.Mockito.mock;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.context.ApplicationContext;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.common.workspace.WorkspaceSuspension;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.repository.CountdownPauseRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.AutoCloseSettings;
import vn.tsolve.tracker.service.AutomaticCommentPoster;
import vn.tsolve.tracker.service.CountdownService;
import vn.tsolve.tracker.service.ProjectResolvers;
import vn.tsolve.tracker.service.ResolverJiraAccounts;

/**
 * Test-only factory that wires a real {@link CountdownServiceImpl} around the Spring context's real repositories and
 * {@code @Transactional} {@link CountdownTransactions} proxy so integration tests can supply a deterministic
 * {@link WorkingHours} and {@link TicketTrackerClient} without starting a second Spring context.
 */
public final class CountdownTestFactory {

    private CountdownTestFactory() {}

    public static CountdownService withRealTransactions(
            ApplicationContext context, WorkingHours workingHours, JiraAccount account, TicketTrackerClient jira) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("workingHours", workingHours);
        IssueAssistPorts ports = new IssueAssistPorts(
                beans.getBeanProvider(AutoCloseSettings.class),
                beans.getBeanProvider(ProjectResolvers.class),
                beans.getBeanProvider(ResolverJiraAccounts.class),
                beans.getBeanProvider(AutomaticCommentPoster.class),
                beans.getBeanProvider(WorkingHours.class),
                beans.getBeanProvider(WorkspaceSuspension.class),
                context.getBean(ProjectRoles.class));
        return new CountdownServiceImpl(
                context.getBean(SuggestionResultRepository.class),
                context.getBean(CountdownPauseRepository.class),
                () -> Optional.of(account),
                jira,
                ports,
                // The resume and claim tests never reach a step; Tasks 33-35 give the steps real collaborators.
                mock(CountdownStopCheck.class),
                mock(CountdownReminderStep.class),
                mock(CountdownCloseStep.class),
                context.getBean(CountdownTransactions.class),
                Clock.system(ZoneOffset.UTC));
    }
}
