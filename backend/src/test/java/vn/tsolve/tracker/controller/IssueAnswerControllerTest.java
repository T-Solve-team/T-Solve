package vn.tsolve.tracker.controller;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.tracker.dto.AnswerKind;
import vn.tsolve.tracker.dto.IssueAnswerView;
import vn.tsolve.tracker.exception.IssueAnswerException;
import vn.tsolve.tracker.service.IssueAnswerService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = IssueAnswerController.class))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class IssueAnswerControllerTest {

    private static final String TOKEN = "a".repeat(43);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private IssueAnswerService answers;

    @Test
    void recordsTheAnswerWithNoSessionAndNoCsrfToken_AC_017_1_AC_017_5() throws Exception {
        given(answers.answer(TOKEN))
                .willReturn(new IssueAnswerView("ITSUP-1", "VPN drops", AnswerKind.SOLVED, true, false));

        mvc.perform(post("/api/v1/issue-answers/{token}", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issueKey").value("ITSUP-1"))
                .andExpect(jsonPath("$.summary").value("VPN drops"))
                .andExpect(jsonPath("$.answer").value("SOLVED"))
                .andExpect(jsonPath("$.recorded").value(true))
                .andExpect(jsonPath("$.reasonAllowed").value(false));
    }

    @Test
    void showsTheEarlierAnswerOfAUsedToken_AC_017_4() throws Exception {
        given(answers.answer(TOKEN))
                .willReturn(new IssueAnswerView("ITSUP-1", "VPN drops", AnswerKind.NOT_SOLVED, false, true));

        mvc.perform(post("/api/v1/issue-answers/{token}", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("NOT_SOLVED"))
                .andExpect(jsonPath("$.recorded").value(false));
    }

    @Test
    void answers404Msg06ForAnUnknownToken_AC_017_4_E114() throws Exception {
        given(answers.answer(TOKEN)).willThrow(IssueAnswerException.notFound());

        mvc.perform(post("/api/v1/issue-answers/{token}", TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @Test
    void answers503Msg06WhenJiraCannotBeRead_E111() throws Exception {
        given(answers.answer(TOKEN)).willThrow(IssueAnswerException.unavailable());

        mvc.perform(post("/api/v1/issue-answers/{token}", TOKEN))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @Test
    void storesTheReasonWithNoSessionAndNoCsrfToken_AC_017_3() throws Exception {
        mvc.perform(post("/api/v1/issue-answers/{token}/reason", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Still drops after the update.\"}"))
                .andExpect(status().isNoContent());

        verify(answers).reason(TOKEN, "Still drops after the update.");
    }

    @Test
    void answers409ForASolvedTokenOrASecondReason_E116() throws Exception {
        willThrow(IssueAnswerException.conflict()).given(answers).reason(TOKEN, "Again.");

        mvc.perform(post("/api/v1/issue-answers/{token}/reason", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Again.\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @Test
    void answers400ForAnEmptyOrTooLongReason_AC_017_3() throws Exception {
        willThrow(IssueAnswerException.invalidReason("MSG02")).given(answers).reason(TOKEN, "x");

        mvc.perform(post("/api/v1/issue-answers/{token}/reason", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG02"));
    }

    @Test
    void opensNothingElseWithoutASession_AC_017_5() throws Exception {
        mvc.perform(get("/api/v1/issue-answers/{token}", TOKEN)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/issue-answers/{token}/other", TOKEN)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/issue-assist/ITSUP-1/duplicate")).andExpect(status().isUnauthorized());

        verifyNoInteractions(answers);
    }
}
