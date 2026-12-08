package vn.tsolve.identity.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.dto.JiraSyncRunResponse;
import vn.tsolve.identity.service.JiraSyncService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = JiraSyncController.class))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class JiraSyncControllerTest {
    private static final String PATH = "/api/v1/identity/jira-sync";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private JiraSyncService service;

    @Test
    @WithTSolveUser
    void rejectsAnonymousAndNonAdminWithoutQueueOrResult_AC_013_22() throws Exception {
        mvc.perform(get(PATH).with(anonymous()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        mvc.perform(post(PATH).with(anonymous()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        mvc.perform(get(PATH))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        mvc.perform(post(PATH).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void acceptsOnlyCsrfProtectedAdminPosts_AC_013_2() throws Exception {
        mvc.perform(post(PATH)).andExpect(status().isForbidden());
        verifyNoInteractions(service);
        mvc.perform(post(PATH).with(csrf())).andExpect(status().isAccepted());
        verify(service).queueRun();
    }

    @Test
    @WithTSolveUser(roles = Role.ADMIN)
    void returnsExplicitNullFieldsBeforeTheFirstRun_AC_013_19() throws Exception {
        when(service.getLatestRun())
                .thenReturn(new JiraSyncRunResponse(null, null, null, 0, 0, 0, 0, List.of(), List.of()));

        mvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(nullValue()))
                .andExpect(jsonPath("$.startedAt").value(nullValue()))
                .andExpect(jsonPath("$.finishedAt").value(nullValue()))
                .andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.updated").value(0))
                .andExpect(jsonPath("$.deactivated").value(0))
                .andExpect(jsonPath("$.reactivated").value(0))
                .andExpect(jsonPath("$.skipped").isEmpty())
                .andExpect(jsonPath("$.warnings").isEmpty());
    }
}
