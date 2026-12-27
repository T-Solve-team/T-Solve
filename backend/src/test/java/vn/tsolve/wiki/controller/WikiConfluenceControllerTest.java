package vn.tsolve.wiki.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.wiki.dto.ChooseWikiConfluencePagesRequest;
import vn.tsolve.wiki.dto.LinkWikiConfluenceRequest;
import vn.tsolve.wiki.dto.ReplaceWikiConfluenceCredentialRequest;
import vn.tsolve.wiki.dto.WikiConfluenceLink;
import vn.tsolve.wiki.dto.WikiConfluencePageMark;
import vn.tsolve.wiki.dto.WikiConfluencePages;
import vn.tsolve.wiki.exception.ConfluenceException;
import vn.tsolve.wiki.service.WikiConfluenceService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = WikiConfluenceController.class))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class WikiConfluenceControllerTest {
    private static final UUID SPACE = UUID.randomUUID();
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private WikiConfluenceService service;

    @ParameterizedTest
    @ValueSource(strings = {"LINK", "CREDENTIAL"})
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void answersTheLinkWithoutTheToken_AC_009_2_AC_009_13(String operation) throws Exception {
        var link = new LinkWikiConfluenceRequest("SUP", "bot@acme.test", "secret-token");
        var credential = new ReplaceWikiConfluenceCredentialRequest("bot@acme.test", "secret-token");
        assertThat(link.toString()).contains("SUP", "bot@acme.test").doesNotContain("secret-token");
        assertThat(credential.toString()).contains("bot@acme.test").doesNotContain("secret-token");
        var answer = new WikiConfluenceLink(
                "SUP", "bot@acme.test", Instant.parse("2026-12-17T00:00:00Z"), "Manager", true, null, null, null);
        when(service.link(USER, SPACE, link)).thenReturn(answer);
        when(service.replaceCredential(USER, SPACE, credential)).thenReturn(answer);

        mvc.perform(request(operation)
                        .content("{\"spaceKey\":\"SUP\",\"email\":\"bot@acme.test\",\"apiToken\":\"secret-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spaceKey").value("SUP"))
                .andExpect(jsonPath("$.linkedBy").value("Manager"))
                .andExpect(jsonPath("$.pagesChosen").value(true))
                .andExpect(jsonPath("$.lastSyncResult").isEmpty())
                .andExpect(content()
                        .string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("secret-token"))));
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void answersTheFieldMessageForABlankOrTooLongField_AC_009_3_AC_009_22_AC_009_29(
            String operation, String body, Map<String, Object> expected) throws Exception {
        var response = mvc.perform(request(operation).content(body)).andExpect(status().isBadRequest());

        for (var entry : expected.entrySet()) {
            response.andExpect(jsonPath("$.fieldErrors[0]." + entry.getKey()).value(entry.getValue()));
        }
        verifyNoInteractions(service);
    }

    private static Stream<Arguments> invalidBodies() {
        return Stream.of(
                Arguments.of(
                        "LINK",
                        "{\"spaceKey\":\" \",\"email\":\"bot@acme.test\",\"apiToken\":\"t\"}",
                        Map.of("field", "spaceKey", "code", "MSG01")),
                Arguments.of(
                        "CREDENTIAL",
                        "{\"email\":\"bot@acme.test\",\"apiToken\":\"" + "t".repeat(1001) + "\"}",
                        Map.of("field", "apiToken", "code", "MSG02", "params.max_length", 1000)),
                Arguments.of("CHOOSE", "{\"marks\":[]}", Map.of("field", "defaultSelected", "code", "MSG01")),
                Arguments.of("CHOOSE", "{\"defaultSelected\":true}", Map.of("field", "marks", "code", "MSG01")),
                Arguments.of(
                        "CHOOSE",
                        "{\"defaultSelected\":true,\"marks\":[" + "{},".repeat(5000) + "{}]}",
                        Map.of("field", "marks", "code", "MSG02", "params.max_length", 5000)));
    }

    @Test
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void mapsAConfluenceRefusalToMsg50_AC_009_3() throws Exception {
        when(service.link(any(), any(), any())).thenThrow(new ConfluenceException("UNAUTHORIZED", 401));

        mvc.perform(request("LINK").content("{\"spaceKey\":\"SUP\",\"email\":\"bot@acme.test\",\"apiToken\":\"t\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("MSG50"));
    }

    @Test
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void answersThePageTreeAndSavesTheSelection_AC_009_26_AC_009_27() throws Exception {
        when(service.listPages(USER, SPACE))
                .thenReturn(new WikiConfluencePages(
                        true,
                        List.of(new WikiConfluencePageMark("2", false)),
                        List.of(new WikiConfluencePages.Item("2", "1", "page", "Guide"))));

        mvc.perform(request("PAGES"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultSelected").value(true))
                .andExpect(jsonPath("$.marks[0].selected").value(false))
                .andExpect(jsonPath("$.items[0].parentId").value("1"));
        mvc.perform(request("CHOOSE")
                        .content("{\"defaultSelected\":true,\"marks\":[{\"contentId\":\"2\",\"selected\":false}]}"))
                .andExpect(status().isNoContent());

        verify(service)
                .choosePages(
                        USER,
                        SPACE,
                        new ChooseWikiConfluencePagesRequest(true, List.of(new WikiConfluencePageMark("2", false))));
    }

    @ParameterizedTest
    @CsvSource({"UNLINK, 204, 1, 0", "SYNC, 202, 0, 1"})
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void unlinksOrAcceptsSyncNowWithoutABody_AC_009_5_AC_009_15(
            String operation, int httpStatus, int unlinks, int syncs) throws Exception {
        mvc.perform(request(operation))
                .andExpect(status().is(httpStatus))
                .andExpect(content().string(""));

        verify(service, times(unlinks)).unlink(USER, SPACE);
        verify(service, times(syncs)).requestSync(USER, SPACE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"LINK", "CREDENTIAL", "UNLINK", "SYNC", "PAGES", "CHOOSE"})
    @WithTSolveUser(roles = {Role.EMPLOYEE, Role.ADMIN})
    void deniesNonManagersOnEveryEndpoint_AC_009_17(String operation) throws Exception {
        mvc.perform(request(operation)
                        .content("{\"spaceKey\":\"SUP\",\"email\":\"bot@acme.test\",\"apiToken\":\"t\","
                                + "\"defaultSelected\":true,\"marks\":[]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(service);
    }

    private MockHttpServletRequestBuilder request(String operation) {
        var request =
                switch (operation) {
                    case "LINK" -> put("/api/v1/wiki/spaces/{id}/confluence-link", SPACE);
                    case "CREDENTIAL" -> put("/api/v1/wiki/spaces/{id}/confluence-link/credential", SPACE);
                    case "UNLINK" -> delete("/api/v1/wiki/spaces/{id}/confluence-link", SPACE);
                    case "PAGES" -> get("/api/v1/wiki/spaces/{id}/confluence-pages", SPACE);
                    case "CHOOSE" -> put("/api/v1/wiki/spaces/{id}/confluence-pages", SPACE);
                    case "SYNC" -> post("/api/v1/wiki/spaces/{id}/confluence-sync", SPACE);
                    default -> throw new IllegalArgumentException(operation);
                };
        return request.with(csrf()).contentType(MediaType.APPLICATION_JSON);
    }
}
