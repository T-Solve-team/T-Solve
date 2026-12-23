package vn.tsolve.chatbot.source.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.chatbot.source.service.WikiSources;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters =
                @ComponentScan.Filter(type = FilterType.REGEX, pattern = "vn.tsolve.chatbot.source.controller.*"))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class UnavailableDocumentsControllerTest {
    private static final String PATH = "/api/v1/chatbot/unavailable-documents";
    private static final String PARAM = "wikiDocumentIds";
    private static final UUID A = UUID.fromString("80000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("80000000-0000-0000-0000-00000000000b");
    private static final UUID C = UUID.fromString("80000000-0000-0000-0000-00000000000c");
    private static final UUID NOT_GIVEN = UUID.fromString("80000000-0000-0000-0000-0000000000ff");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private WikiSources wiki;

    static Stream<Arguments> validRequests() {
        List<String> fifty = fiftyIds();
        String[] fiftyPlusDup =
                Stream.concat(fifty.stream(), Stream.of(fifty.getFirst())).toArray(String[]::new);
        List<UUID> fiftyUuids = fifty.stream().map(UUID::fromString).toList();
        return Stream.of(
                Arguments.of(
                        new String[] {C.toString(), A.toString(), B.toString(), A.toString()},
                        Set.of(C, A, NOT_GIVEN),
                        List.of(C, A, B),
                        List.of(C.toString(), A.toString())),
                Arguments.of(fiftyPlusDup, Set.of(), fiftyUuids, List.of()));
    }

    @ParameterizedTest
    @MethodSource("validRequests")
    @SuppressWarnings("unchecked")
    void returnsUnavailableDistinctIdsInRequestOrder_AC_006_5_AC_006_6(
            String[] paramValues, Set<UUID> portReturns, List<UUID> expectedAsked, List<String> expectedReturned)
            throws Exception {
        TSolveUser user = new TSolveUser(UUID.randomUUID(), "asker@example.test", "Asker", Set.of());
        when(wiki.unavailable(eq(user), any())).thenReturn(portReturns);

        var result = mvc.perform(get(PATH)
                        .param(PARAM, paramValues)
                        .with(authentication(new UsernamePasswordAuthenticationToken(user, null, user.authorities()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.wikiDocumentIds.length()").value(expectedReturned.size()));
        for (int index = 0; index < expectedReturned.size(); index++) {
            result.andExpect(jsonPath("$.wikiDocumentIds[" + index + "]").value(expectedReturned.get(index)));
        }

        ArgumentCaptor<Set<UUID>> asked = ArgumentCaptor.forClass(Set.class);
        verify(wiki).unavailable(eq(user), asked.capture());
        assertThat(asked.getValue()).containsExactlyElementsOf(expectedAsked);
    }

    @ParameterizedTest
    @MethodSource("invalidRequests")
    @WithTSolveUser
    void rejectsMissingTooManyOrBadIds_AC_006_6(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
        verifyNoInteractions(wiki);
    }

    @Test
    void answers401WithoutSession_AC_006_6() throws Exception {
        mvc.perform(get(PATH).param(PARAM, A.toString()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        verifyNoInteractions(wiki);
    }

    static Stream<Arguments> invalidRequests() {
        List<String> tooMany = Stream.concat(fiftyIds().stream(), Stream.of(NOT_GIVEN.toString()))
                .toList();
        return Stream.of(
                Arguments.of(get(PATH)),
                Arguments.of(get(PATH).param(PARAM, "")),
                Arguments.of(get(PATH).param(PARAM, tooMany.toArray(String[]::new))),
                Arguments.of(get(PATH).param(PARAM, A.toString(), "not-a-uuid")),
                Arguments.of(get(PATH).param(PARAM, "1-1-1-1-1")),
                Arguments.of(get(PATH).param(PARAM, A.toString(), "")));
    }

    private static List<String> fiftyIds() {
        return IntStream.rangeClosed(1, 50)
                .mapToObj(n -> String.format("90000000-0000-0000-0000-%012d", n))
                .toList();
    }
}
