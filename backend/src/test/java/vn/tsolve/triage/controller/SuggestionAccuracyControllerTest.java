package vn.tsolve.triage.controller;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.triage.dto.SuggestionAccuracy;
import vn.tsolve.triage.service.SuggestionAccuracyService;

@WebMvcTest(SuggestionAccuracyController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {"tsolve.cors.allowed-origins=http://localhost:5173", "server.port=0"})
class SuggestionAccuracyControllerTest {

    private static final String MANAGER = "00000000-0000-0000-0000-000000000001";
    private static final String PROJECT_ID = "00000000-0000-0000-0000-000000000003";
    private static final String URL = "/api/v1/projects/" + PROJECT_ID + "/suggestion-accuracy";

    @Autowired
    private MockMvc mvc;

    @MockBean
    private SuggestionAccuracyService accuracy;

    @Test
    @WithTSolveUser(id = MANAGER, roles = Role.PROJECT_MANAGER)
    void AC_010_2_returnsNoFiguresForInsufficientData() throws Exception {
        given(accuracy.getSuggestionAccuracy(MANAGER, UUID.fromString(PROJECT_ID)))
                .willReturn(new SuggestionAccuracy(false, List.of()));

        mvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enoughData").value(false))
                .andExpect(jsonPath("$.points").isEmpty());
    }

    @Test
    @WithTSolveUser
    void AC_010_3_refusesCallersWithoutTheProjectManagerRole() throws Exception {
        mvc.perform(get(URL))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(accuracy);
    }
}
