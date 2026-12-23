package vn.tsolve.workspace.controller;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.common.security.JiraAppAuthentication;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.JiraAppSecurityConfig;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.workspace.exception.JiraAppSiteNotRegisteredException;
import vn.tsolve.workspace.exception.JiraAppTokenRejectedException;
import vn.tsolve.workspace.service.JiraAppTokenService;

@WebMvcTest(JiraAppTokenController.class)
@Import({JiraAppSecurityConfig.class, SecurityConfig.class})
class JiraAppTokenControllerTest {
    private static final String URL = "/api/v1/jira-app/app-token";
    private static final String CLOUD = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final JiraAppPrincipal APP =
            new JiraAppPrincipal(CLOUD, null, "https://api.atlassian.com/ex/jira/" + CLOUD);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private JiraAppTokenService tokens;

    @MockBean
    private JwtDecoder fitJwtDecoder;

    private static JiraAppAuthentication fit() {
        return new JiraAppAuthentication(APP, List.of(new SimpleGrantedAuthority("ROLE_" + Roles.JIRA_APP)));
    }

    @Test
    void holdsTheTokenOfAScheduledTriggerWithoutAUser_AC_014_1() throws Exception {
        mvc.perform(post(URL).with(authentication(fit())).header("x-forge-oauth-system", "app-token"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(tokens).receive(CLOUD, APP.apiBaseUrl(), "app-token");
    }

    static Stream<Arguments> tokenErrorCases() {
        return Stream.of(
                Arguments.of(
                        post(URL).with(authentication(fit())).header("x-forge-oauth-system", "app-token"),
                        "app-token",
                        new JiraAppSiteNotRegisteredException(),
                        403,
                        "MSG08"),
                Arguments.of(
                        post(URL).with(authentication(fit())),
                        null,
                        new JiraAppTokenRejectedException(),
                        400,
                        "MSG06"));
    }

    @ParameterizedTest
    @MethodSource("tokenErrorCases")
    void rendersTokenErrors_AC_014_2_AC_014_3(
            MockHttpServletRequestBuilder request,
            String headerToken,
            RuntimeException failure,
            int expectedStatus,
            String expectedCode)
            throws Exception {
        doThrow(failure).when(tokens).receive(CLOUD, APP.apiBaseUrl(), headerToken);
        mvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.code").value(expectedCode));
    }

    @Test
    void refusesACallWithoutAFit_AC_014_8() throws Exception {
        mvc.perform(post(URL).header("x-forge-oauth-system", "app-token")).andExpect(status().isUnauthorized());
        verifyNoInteractions(tokens);
    }
}
