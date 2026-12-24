package vn.tsolve.common.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Payload;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.ExceptionTranslationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.Validator;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

class GlobalExceptionHandlerTest {

    private static final String PERSONAL_DATA = "jane.doe@example.com";

    private final Logger handlerLogger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final ListAppender<ILoggingEvent> handlerLog = new ListAppender<>();

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new FailingController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        handlerLog.start();
        handlerLogger.addAppender(handlerLog);
        handlerLogger.setLevel(Level.DEBUG);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        handlerLogger.detachAppender(handlerLog);
        handlerLogger.setLevel(null);
    }

    static Stream<Arguments> codedExceptions() {
        return Stream.of(
                Arguments.of("/test/not-found", 404, "MSG110", "ticket_id", "KAN-7"),
                Arguments.of("/test/rule", 409, "MSG49", "department_name", "IT"),
                Arguments.of("/test/message-code", 409, "MSG30", "count", 3));
    }

    @ParameterizedTest
    @MethodSource("codedExceptions")
    void answersCodedExceptionWithStatusCodeAndParams_AC_001_1_AC_001_2_AC_001_11_BUG_001(
            String path, int expectedStatus, String expectedCode, String paramKey, Object paramValue) throws Exception {
        mvc.perform(get(path))
                .andExpect(status().is(expectedStatus))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andExpect(jsonPath("$.code").value(expectedCode))
                .andExpect(jsonPath("$.params." + paramKey).value(paramValue));
    }

    @Test
    void putsTheNamedFieldInFieldErrors_AC_001_3() throws Exception {
        mvc.perform(get("/test/rule-field"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG11"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("email"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG11"))
                .andExpect(jsonPath("$.fieldErrors[0].params").isMap());
    }

    static Stream<Arguments> singleFieldValidations() {
        return Stream.of(
                Arguments.of("/test/form", "{\"name\":\"\"}", "name", "MSG01", Map.of("field_name", "name")),
                Arguments.of(
                        "/test/form",
                        "{\"name\":\"" + "a".repeat(151) + "\"}",
                        "name",
                        "MSG02",
                        Map.of("field_name", "name", "max_length", 150)),
                Arguments.of(
                        "/test/form", "{\"name\":\"Jane\",\"email\":\"not-an-email\"}", "email", "MSG03", Map.of()),
                Arguments.of(
                        "/test/form",
                        "{\"name\":\"Jane\",\"tags\":[\"a\",\"b\",\"c\"]}",
                        "tags",
                        "MSG02",
                        Map.of("field_name", "tags", "max_length", 2)),
                Arguments.of(
                        "/test/form",
                        "{\"name\":\"Jane\",\"meta\":{\"a\":\"1\",\"b\":\"2\"}}",
                        "meta",
                        "MSG02",
                        Map.of("field_name", "meta", "max_length", 1)),
                Arguments.of("/test/form", "{\"name\":\"Jane\",\"code\":\"ab\"}", "code", "MSG06", Map.of()),
                Arguments.of("/test/form", "{\"name\":\"Jane\",\"key\":\"lower\"}", "key", "MSG06", Map.of()),
                Arguments.of("/test/hand-checked", "{\"name\":\"Jane\"}", "name", "MSG06", Map.of()));
    }

    @ParameterizedTest
    @MethodSource("singleFieldValidations")
    void mapsSingleFieldValidationError_AC_001_4_AC_001_5_BUG_065(
            String path, String json, String expectedField, String expectedCode, Map<String, Object> expectedParams)
            throws Exception {
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value(expectedCode))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(expectedField))
                .andExpect(jsonPath("$.fieldErrors[0].code").value(expectedCode))
                .andExpect(jsonPath("$.fieldErrors[0].params", is(expectedParams)));
    }

    static Stream<String> multiFieldNames() {
        // "" fails @NotBlank while "email" sorts first (BUG-066); 151 spaces fail both @NotBlank and @Size on "name".
        return Stream.of("", " ".repeat(151));
    }

    @ParameterizedTest
    @MethodSource("multiFieldNames")
    void ordersFieldsAndAppliesCodePrecedence_AC_001_4_BUG_066(String invalidName) throws Exception {
        postForm("{\"name\":\"" + invalidName + "\",\"email\":\"x\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(2))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("email"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG03"))
                .andExpect(jsonPath("$.fieldErrors[1].field").value("name"))
                .andExpect(jsonPath("$.fieldErrors[1].code").value("MSG01"))
                .andExpect(jsonPath("$.code").value("MSG01"))
                .andExpect(jsonPath("$.params.field_name").value("name"));
    }

    static Stream<Arguments> methodAndServiceValidations() {
        return Stream.of(
                Arguments.of(
                        get("/test/search").param("q", "toolong"),
                        "q",
                        "MSG02",
                        Map.of("field_name", "q", "max_length", 3)),
                Arguments.of(get("/test/items/0"), "id", "MSG06", Map.of()),
                Arguments.of(get("/test/service-rule"), "title", "MSG01", Map.of("field_name", "title")),
                Arguments.of(get("/test/service-bean-rule"), "", "MSG06", Map.of()));
    }

    @ParameterizedTest
    @MethodSource("methodAndServiceValidations")
    void mapsMethodAndServiceValidationErrors_AC_001_13(
            MockHttpServletRequestBuilder request,
            String expectedField,
            String expectedCode,
            Map<String, Object> expectedParams)
            throws Exception {
        mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value(expectedCode))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(expectedField))
                .andExpect(jsonPath("$.fieldErrors[0].code").value(expectedCode))
                .andExpect(jsonPath("$.fieldErrors[0].params", is(expectedParams)));
    }

    static Stream<Arguments> legacyExceptions() {
        return Stream.of(
                Arguments.of("/test/legacy-rule", 409, "MSG06", "Cannot move solution"),
                Arguments.of("/test/legacy", 404, "MSG04", "Solution 7 not found"));
    }

    @ParameterizedTest
    @MethodSource("legacyExceptions")
    void answersMessageOnlyExceptionWithFallbackCodeAndDetail_AC_001_6_AC_001_10(
            String path, int expectedStatus, String expectedCode, String expectedDetail) throws Exception {
        mvc.perform(get(path))
                .andExpect(status().is(expectedStatus))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value(expectedCode))
                .andExpect(jsonPath("$.params").isEmpty())
                .andExpect(jsonPath("$.detail").value(expectedDetail));
    }

    @Test
    void answersAnUnknownExceptionWith500Msg06AnIdAndLogsNoPersonalDataAtError_AC_001_7() throws Exception {
        String body = mvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG06"))
                .andExpect(jsonPath("$", not(hasKey("detail"))))
                .andExpect(jsonPath("$.instance").value(matchesPattern("urn:uuid:[0-9a-f-]{36}")))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String id = JsonPath.<String>read(body, "$.instance").substring("urn:uuid:".length());

        assertThat(body).doesNotContain(PERSONAL_DATA).doesNotContain("IllegalStateException");
        ILoggingEvent error = handlerLog(Level.ERROR);
        assertThat(error.getFormattedMessage())
                .contains(IllegalStateException.class.getName())
                .contains(id)
                .doesNotContain(PERSONAL_DATA);
        assertThat(error.getThrowableProxy()).isNull();
        ILoggingEvent debug = handlerLog(Level.DEBUG);
        assertThat(debug.getFormattedMessage()).contains(id);
        assertThat(debug.getThrowableProxy().getMessage()).contains(PERSONAL_DATA);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/test/stream-closed", "/test/response-gone"})
    void answersNothingAndLogsNoErrorWhenTheClientLeft_BUG_583(String path) throws Exception {
        mvc.perform(get(path)).andExpect(content().string(""));

        assertThat(handlerLog.list).extracting(ILoggingEvent::getLevel).containsOnly(Level.DEBUG);
    }

    @Test
    void stillReportsAServersOwnIoFailure_BUG_583() throws Exception {
        mvc.perform(get("/test/io"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("MSG06"));

        assertThat(handlerLog(Level.ERROR).getFormattedMessage()).contains(IOException.class.getName());
    }

    @Test
    void reportsAnIoFailureBeforeTheStreamStarted_BUG_583() {
        var response = new MockHttpServletResponse();
        response.setContentType("text/event-stream");

        var answer = new GlobalExceptionHandler().handleIo(new IOException("Disk failure"), response);

        assertThat(answer.getStatus()).isEqualTo(500);
        assertThat(handlerLog(Level.ERROR).getFormattedMessage()).contains(IOException.class.getName());
    }

    private ILoggingEvent handlerLog(Level level) {
        return handlerLog.list.stream()
                .filter(event -> event.getLevel() == level)
                .findFirst()
                .orElseThrow();
    }

    static Stream<Arguments> mvcAndUploadErrors() {
        return Stream.of(
                Arguments.of(get("/test/too-large"), 413, "MSG28"),
                Arguments.of(
                        post("/test/form")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{not json"),
                        400,
                        "MSG06"),
                Arguments.of(delete("/test/rule"), 405, "MSG06"),
                Arguments.of(
                        post("/test/form").contentType(MediaType.TEXT_PLAIN).content("name=Jane"), 415, "MSG06"),
                Arguments.of(get("/test/param"), 400, "MSG06"),
                Arguments.of(get("/test/no-such-path"), 404, "MSG06"));
    }

    @ParameterizedTest
    @MethodSource("mvcAndUploadErrors")
    void answersMvcAndUploadErrorsWithProblemDetail_AC_001_8_AC_001_12(
            MockHttpServletRequestBuilder request, int expectedStatus, String expectedCode) throws Exception {
        mvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value(expectedCode));
    }

    @Test
    void keepsTheBaseExceptionsInCommonExceptionWithTheirMessageOnlyConstructors_AC_001_9() {
        assertThat(List.of(NotFoundException.class, BusinessRuleException.class, MessageCodeException.class))
                .extracting(Class::getPackageName)
                .containsOnly("vn.tsolve.common.exception");
        assertThat(new BusinessRuleException("Cannot move solution").getMessage())
                .isEqualTo("Cannot move solution");
        for (String name : List.of(
                "NotFoundException", "BusinessRuleException", "MessageCodeException", "GlobalExceptionHandler")) {
            assertThatThrownBy(() -> Class.forName("vn.tsolve.common.error." + name))
                    .isInstanceOf(ClassNotFoundException.class);
        }
    }

    static Stream<Authentication> deniedAuthentications() {
        return Stream.of(
                null,
                UsernamePasswordAuthenticationToken.authenticated(
                        "jane", null, AuthorityUtils.createAuthorityList("ROLE_EMPLOYEE")));
    }

    @ParameterizedTest
    @MethodSource("deniedAuthentications")
    void answersAccessDeniedWith403Msg08_AC_002_5(Authentication authentication) throws Exception {
        SecurityContextHolder.getContext().setAuthentication(authentication);

        securedMvc()
                .perform(get("/test/denied"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG08"));
    }

    static Stream<Arguments> unauthenticatedPaths() {
        return Stream.of(
                Arguments.of("/test/no-authentication", null),
                Arguments.of(
                        "/test/denied",
                        new AnonymousAuthenticationToken(
                                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"))));
    }

    @ParameterizedTest
    @MethodSource("unauthenticatedPaths")
    void letsUnauthenticatedErrorsReachTheEntryPoint_AC_002_4_BUG_063_BUG_064(
            String path, Authentication authentication) throws Exception {
        SecurityContextHolder.getContext().setAuthentication(authentication);

        securedMvc().perform(get(path)).andExpect(status().isUnauthorized());
    }

    @Test
    void answersNullConstraintViolationsWith400Msg06() {
        ProblemDetail problem =
                new GlobalExceptionHandler().handleConstraintViolation(new ConstraintViolationException("none", null));

        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(problem.getProperties())
                .containsEntry("code", ProblemDetails.UNEXPECTED_ERROR)
                .containsEntry("params", Map.of())
                .containsEntry("fieldErrors", List.of());
    }

    @Test
    void leavesNonProblemDetailBodyUnchangedInCreateResponseEntity() {
        ResponseEntity<Object> response = new GlobalExceptionHandler()
                .createResponseEntity("plain", HttpHeaders.EMPTY, HttpStatus.BAD_REQUEST, mock(WebRequest.class));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isEqualTo("plain");
    }

    @Test
    void addsMsg06WhenProblemDetailHasOtherPropertiesWithoutCode() {
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
        problem.setProperty("extra", "value");

        ResponseEntity<Object> response = new GlobalExceptionHandler()
                .createResponseEntity(problem, HttpHeaders.EMPTY, HttpStatus.BAD_REQUEST, mock(WebRequest.class));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(problem.getProperties())
                .containsEntry("extra", "value")
                .containsEntry("code", ProblemDetails.UNEXPECTED_ERROR)
                .containsEntry("params", Map.of());
    }

    static Stream<Arguments> methodValidationEdgeCases() {
        return Stream.of(
                Arguments.of(new DefaultMessageSourceResolvable((String[]) null, null, "msg"), "x"),
                Arguments.of(new DefaultMessageSourceResolvable(new String[0], null, "msg"), "x"),
                Arguments.of(new DefaultMessageSourceResolvable(new String[] {"Size"}, null, "msg"), "x"),
                Arguments.of(new DefaultMessageSourceResolvable(new String[] {"Size"}, new Object[] {"q"}, "msg"), "x"),
                Arguments.of(
                        new DefaultMessageSourceResolvable(new String[] {"Size"}, new Object[] {"q", "not-int"}, "msg"),
                        "x"),
                Arguments.of(
                        new DefaultMessageSourceResolvable(new String[] {"Size"}, new Object[] {"q", 3}, "msg"), null));
    }

    @ParameterizedTest
    @MethodSource("methodValidationEdgeCases")
    void mapsMethodValidationEdgeCasesToMsg06(MessageSourceResolvable resolvable, Object argument) {
        MethodParameter param = mock(MethodParameter.class);
        when(param.getParameterName()).thenReturn("q");
        ParameterValidationResult result = mock(ParameterValidationResult.class);
        when(result.getMethodParameter()).thenReturn(param);
        when(result.getResolvableErrors()).thenReturn(List.of(resolvable));
        when(result.getArgument()).thenReturn(argument);
        HandlerMethodValidationException ex = mock(HandlerMethodValidationException.class);
        when(ex.getAllValidationResults()).thenReturn(List.of(result));
        when(ex.getBody()).thenReturn(ProblemDetail.forStatus(HttpStatus.BAD_REQUEST));

        ResponseEntity<Object> response = new GlobalExceptionHandler()
                .handleHandlerMethodValidationException(
                        ex, HttpHeaders.EMPTY, HttpStatus.BAD_REQUEST, mock(WebRequest.class));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        ProblemDetail body = (ProblemDetail) response.getBody();
        assertThat(body.getProperties())
                .containsEntry("code", ProblemDetails.UNEXPECTED_ERROR)
                .containsEntry("params", Map.of())
                .containsEntry(
                        "fieldErrors",
                        List.of(new ProblemDetails.FieldError("q", ProblemDetails.UNEXPECTED_ERROR, Map.of())));
    }

    // Spring Security's ExceptionTranslationFilter in front, as in the application, so the advice's interplay with it
    // is tested: what the filter would send to sign-in must get past the advice.
    private MockMvc securedMvc() {
        return MockMvcBuilders.standaloneSetup(new FailingController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new ExceptionTranslationFilter(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .build();
    }

    private ResultActions postForm(String json) throws Exception {
        return mvc.perform(
                post("/test/form").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    @Constraint(validatedBy = AlwaysInvalidValidator.class)
    @interface AlwaysInvalid {
        String message() default "invalid";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};
    }

    public static class AlwaysInvalidValidator implements ConstraintValidator<AlwaysInvalid, Object> {
        @Override
        public boolean isValid(Object value, ConstraintValidatorContext context) {
            return false;
        }
    }

    @AlwaysInvalid
    record InvalidBean(String value) {}

    record TestForm(
            @NotBlank @Size(max = 150) String name,
            @Email String email,
            @Pattern(regexp = "[A-Z]+") String key,
            @Size(max = 2) String[] tags,
            @Size(max = 1) Map<String, String> meta,
            @Size(min = 3, max = 10) String code) {}

    record HandCheckedForm(String name) {}

    record ServiceInput(@NotBlank String title) {}

    @RestController
    static class FailingController {

        private static final jakarta.validation.Validator BEAN_VALIDATOR =
                Validation.buildDefaultValidatorFactory().getValidator();

        @GetMapping("/test/search")
        void search(@RequestParam @Size(max = 3) String q) {}

        @GetMapping("/test/items/{id}")
        void item(@PathVariable @Min(1) long id) {}

        // What a @Validated service throws when its argument fails a constraint.
        @GetMapping("/test/service-rule")
        void serviceRule() {
            throw new ConstraintViolationException(BEAN_VALIDATOR.validate(new ServiceInput("")));
        }

        // A class-level Bean Validation constraint has a path node whose name is null.
        @GetMapping("/test/service-bean-rule")
        void serviceBeanRule() {
            throw new ConstraintViolationException(BEAN_VALIDATOR.validate(new InvalidBean("x")));
        }

        // A Spring Validator, not Bean Validation, rejects "name" with the code "Size" and no constraint behind it.
        @InitBinder("handCheckedForm")
        void checkByHand(WebDataBinder binder) {
            binder.addValidators(Validator.forInstanceOf(
                    HandCheckedForm.class, (form, errors) -> errors.rejectValue("name", "Size")));
        }

        @PostMapping("/test/hand-checked")
        void handChecked(@Valid @RequestBody HandCheckedForm form) {}

        @GetMapping("/test/not-found")
        void notFound() {
            throw new NotFoundException("MSG110", Map.of("ticket_id", "KAN-7"));
        }

        @GetMapping("/test/rule")
        void rule() {
            throw new BusinessRuleException("MSG49", Map.of("department_name", "IT"));
        }

        @GetMapping("/test/rule-field")
        void ruleWithField() {
            throw new BusinessRuleException("MSG11", Map.of(), "email");
        }

        @PostMapping("/test/form")
        void form(@Valid @RequestBody TestForm form) {}

        @GetMapping("/test/legacy")
        void legacy() {
            throw new NotFoundException("Solution 7 not found");
        }

        @GetMapping("/test/legacy-rule")
        void legacyRule() {
            throw new BusinessRuleException("Cannot move solution");
        }

        @GetMapping("/test/message-code")
        void messageCode() {
            throw new MessageCodeException(HttpStatus.CONFLICT, "MSG30", Map.of("count", 3)) {};
        }

        @GetMapping("/test/too-large")
        void tooLarge() {
            throw new MaxUploadSizeExceededException(10L * 1024 * 1024);
        }

        @GetMapping("/test/boom")
        void boom() {
            throw new IllegalStateException("Lookup failed for " + PERSONAL_DATA);
        }

        @GetMapping("/test/stream-closed")
        void streamClosed(HttpServletResponse response) throws IOException {
            response.setContentType("text/event-stream;charset=UTF-8");
            response.flushBuffer();
            throw new IOException("Broken pipe");
        }

        @GetMapping("/test/response-gone")
        void responseGone() throws IOException {
            throw new AsyncRequestNotUsableException("Response not usable after response errors.");
        }

        @GetMapping("/test/io")
        void io() throws IOException {
            throw new IOException("Disk failure");
        }

        @GetMapping("/test/param")
        void param(@RequestParam String required) {}

        @GetMapping("/test/denied")
        void denied() {
            throw new AccessDeniedException("Access Denied");
        }

        // What method security throws when the security context holds no Authentication at all.
        @GetMapping("/test/no-authentication")
        void noAuthentication() {
            throw new AuthenticationCredentialsNotFoundException("No Authentication");
        }
    }
}
