package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.console.controller.SignupController;
import vn.tsolve.console.dto.SignupAttemptState;
import vn.tsolve.console.dto.SignupCodeCheck;
import vn.tsolve.console.dto.SignupCodeRequest;
import vn.tsolve.console.dto.SignupCodeSent;
import vn.tsolve.console.dto.SignupEmailCheck;
import vn.tsolve.console.dto.SignupReceived;
import vn.tsolve.console.dto.SignupSubmit;
import vn.tsolve.console.dto.SignupVerified;
import vn.tsolve.console.dto.SiteNameAnswer;
import vn.tsolve.console.exception.SignupProblem;
import vn.tsolve.console.service.SignupCodeService;
import vn.tsolve.console.service.SignupService;

@ExtendWith(OutputCaptureExtension.class)
class SignupLogPrivacyTest {
    private final SignupCodeService service = mock(SignupCodeService.class);
    private final SignupService signups = mock(SignupService.class);
    private final org.springframework.test.web.servlet.MockMvc mvc = MockMvcBuilders.standaloneSetup(
                    new SignupController(service, signups))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    private static final String ROOT = "/api/v1/signups";

    @Test
    void returnsNullableFieldsAndDoesNotLogVerificationToken_AC_001_6_AC_001_11(CapturedOutput logs) throws Exception {
        String id = UUID.randomUUID().toString();
        String token = "private-verification-token";
        var input = new SignupCodeCheck(id, "000032");
        when(service.verify(input)).thenReturn(new SignupVerified(token, null));
        when(service.poll(id)).thenReturn(new SignupAttemptState(true, token, null));
        when(service.poll("unknown")).thenReturn(new SignupAttemptState(false, null, null));
        mvc.perform(post(ROOT + "/codes/verify")
                        .contentType("application/json")
                        .content("{\"attemptId\":\"" + id + "\",\"code\":\"000032\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationToken").value(token))
                .andExpect(jsonPath("$.existingWorkspaceSite").hasJsonPath());
        mvc.perform(get(ROOT + "/attempts/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.verificationToken").value(token));
        mvc.perform(get(ROOT + "/attempts/unknown"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(false))
                .andExpect(jsonPath("$.verificationToken").hasJsonPath())
                .andExpect(jsonPath("$.existingWorkspaceSite").hasJsonPath());
        assertThat(logs.getAll()).doesNotContain(token, id, "000032");
    }

    @Test
    void rejectsMalformedAndMissingEmail_AC_001_3(CapturedOutput logs) throws Exception {
        for (String input :
                new String[] {"{}", "{\"email\":\"secret@one.test,secret@two.test\"}", "{\"email\":\"alice\"}"}) {
            var response = mvc.perform(post(ROOT + "/codes")
                            .contentType("application/json")
                            .content(input))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("email"))
                    .andReturn()
                    .getResponse();
            assertThat(response.getContentAsString()).doesNotContain("secret@", "alice");
        }
        org.mockito.Mockito.verifyNoInteractions(service);
        assertThat(logs.getAll()).doesNotContain("secret@", "alice");
    }

    @Test
    void redactsProblemsAndLogs_AC_001_4_AC_001_7_AC_001_10(CapturedOutput logs) throws Exception {
        String id = UUID.randomUUID().toString();
        String address = "private@gmail.com";
        String code = "852049";
        String token = "private-verification-token";
        String link = "secret-link-token";
        when(service.request(address, "127.0.0.1")).thenThrow(SignupProblem.freeMail());
        when(service.verify(new SignupCodeCheck(id, code))).thenThrow(SignupProblem.wrong(4));
        when(service.link(link)).thenReturn(java.net.URI.create("/signup/company#token=" + token));
        var mail = mvc.perform(post(ROOT + "/codes")
                        .contentType("application/json")
                        .content("{\"email\":\"" + address + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.params.reason").value("FREE_MAIL"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("email"))
                .andReturn()
                .getResponse();
        var wrong = mvc.perform(post(ROOT + "/codes/verify")
                        .contentType("application/json")
                        .content("{\"attemptId\":\"" + id + "\",\"code\":\"" + code + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.params.reason").value("WRONG_CODE"))
                .andExpect(jsonPath("$.params.triesLeft").value(4))
                .andReturn()
                .getResponse();
        mvc.perform(get(ROOT + "/links/" + link))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "/signup/company#token=" + token));
        assertThat(logs.getAll() + mail.getContentAsString() + wrong.getContentAsString())
                .doesNotContain(address, code, id, token, link);
    }

    @Test
    void returnsRetryHeaderAndParams_AC_001_5_AC_001_19() throws Exception {
        String email = "alice@company.test";
        when(service.request(email, "127.0.0.1")).thenThrow(SignupProblem.limited(52));
        when(service.check(email, "127.0.0.1")).thenThrow(SignupProblem.limited(52));
        for (var request : java.util.List.of(
                get(ROOT + "/email-checks").param("email", email),
                post(ROOT + "/codes").contentType("application/json").content("{\"email\":\"" + email + "\"}"))) {
            mvc.perform(request)
                    .andExpect(status().isTooManyRequests())
                    .andExpect(header().string("Retry-After", "52"))
                    .andExpect(jsonPath("$.params.retryAfterSeconds").value(52));
        }
    }

    static Stream<Arguments> signupRoutes() {
        UUID attemptId = UUID.randomUUID();
        return Stream.of(
                route(
                        (codes, signups) -> when(signups.checkSiteName("tok", "acme"))
                                .thenReturn(new SiteNameAnswer(true, null, List.of())),
                        get(ROOT + "/site-names/acme").header("X-Signup-Token", "tok"),
                        200,
                        "$.available",
                        true,
                        (codes, signups) -> verify(signups).checkSiteName("tok", "acme")),
                route(
                        (codes, signups) -> when(signups.submit("tok", new SignupSubmit("Acme", "acme")))
                                .thenReturn(new SignupReceived("alice@acme.test")),
                        post(ROOT)
                                .header("X-Signup-Token", "tok")
                                .contentType("application/json")
                                .content("{\"companyName\":\"Acme\",\"siteName\":\"acme\"}"),
                        201,
                        "$.email",
                        "alice@acme.test",
                        (codes, signups) -> verify(signups).submit("tok", new SignupSubmit("Acme", "acme"))),
                route(
                        (codes, signups) -> when(codes.check("alice@acme.test", "127.0.0.1"))
                                .thenReturn(new SignupEmailCheck(false, true)),
                        get(ROOT + "/email-checks").param("email", "alice@acme.test"),
                        200,
                        "$.mxNotGoogle",
                        true,
                        (codes, signups) -> verify(codes).check("alice@acme.test", "127.0.0.1")),
                route(
                        (codes, signups) -> when(codes.request("alice@acme.test", "127.0.0.1"))
                                .thenReturn(new SignupCodeSent(attemptId, "a***@acme.test")),
                        post(ROOT + "/codes")
                                .contentType("application/json")
                                .content("{\"email\":\"alice@acme.test\"}"),
                        202,
                        "$.maskedEmail",
                        "a***@acme.test",
                        (codes, signups) -> verify(codes).request("alice@acme.test", "127.0.0.1")));
    }

    private static Arguments route(
            BiConsumer<SignupCodeService, SignupService> stub,
            MockHttpServletRequestBuilder request,
            int status,
            String fieldPath,
            Object expectedValue,
            BiConsumer<SignupCodeService, SignupService> verifyCall) {
        return Arguments.of(stub, request, status, fieldPath, expectedValue, verifyCall);
    }

    @ParameterizedTest
    @MethodSource("signupRoutes")
    void routesSignupRequests_AC_001_1_AC_001_14_AC_002_3_AC_002_7(
            BiConsumer<SignupCodeService, SignupService> stub,
            MockHttpServletRequestBuilder request,
            int expectedStatus,
            String fieldPath,
            Object expectedValue,
            BiConsumer<SignupCodeService, SignupService> verifyCall)
            throws Exception {
        stub.accept(service, signups);

        mvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath(fieldPath).value(expectedValue));

        verifyCall.accept(service, signups);
    }

    static Stream<Arguments> redactedDtos() {
        return Stream.of(
                Arguments.of(new SignupCodeRequest("secret@acme.test"), "SignupCodeRequest[redacted]", "secret@"),
                Arguments.of(new SignupCodeCheck("attempt-1", "123456"), "SignupCodeCheck[redacted]", "123456"),
                Arguments.of(
                        new SignupCodeSent(UUID.randomUUID(), "s***@acme.test"),
                        "SignupCodeSent[redacted]",
                        "s***@acme.test"),
                Arguments.of(new SignupEmailCheck(true, false), "SignupEmailCheck[redacted]", "true"),
                Arguments.of(new SignupVerified("secret-token", null), "SignupVerified[redacted]", "secret-token"),
                Arguments.of(
                        new SignupAttemptState(true, "secret-token", null),
                        "SignupAttemptState[redacted]",
                        "secret-token"));
    }

    @ParameterizedTest
    @MethodSource("redactedDtos")
    void redactsToStringOfSignupDtos_AC_001_10(Object dto, String expected, String forbidden) {
        assertThat(dto.toString()).isEqualTo(expected).doesNotContain(forbidden);
    }
}
