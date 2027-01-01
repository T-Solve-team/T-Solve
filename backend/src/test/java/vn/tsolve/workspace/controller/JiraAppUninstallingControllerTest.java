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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.security.JiraAppAuthentication;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.JiraAppSecurityConfig;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.workspace.exception.JiraAppSiteNotRegisteredException;
import vn.tsolve.workspace.service.JiraAppRemovalService;

@WebMvcTest(JiraAppUninstallingController.class)
@Import({JiraAppSecurityConfig.class, SecurityConfig.class})
class JiraAppUninstallingControllerTest {
    private static final String URL = "/api/v1/jira-app/uninstalling";
    private static final JiraAppPrincipal APP =
            new JiraAppPrincipal("1324a887-45db-1bf4-1e99-ef0ff456d421", null, null, null, "2.31.0", "installation-1");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private JiraAppRemovalService removals;

    @MockBean
    private JwtDecoder fitJwtDecoder;

    private static JiraAppAuthentication fit() {
        return new JiraAppAuthentication(APP, List.of(new SimpleGrantedAuthority("ROLE_" + Roles.JIRA_APP)));
    }

    @Test
    void notesTheRemovalWithoutABody_AC_023_5() throws Exception {
        mvc.perform(post(URL).with(authentication(fit())))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(removals).uninstalling(APP);
    }

    @Test
    void rendersASiteWithoutAWorkspace_AC_023_8() throws Exception {
        doThrow(new JiraAppSiteNotRegisteredException()).when(removals).uninstalling(APP);
        mvc.perform(post(URL).with(authentication(fit())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
    }

    @Test
    void refusesACallWithoutAFit_AC_023_10() throws Exception {
        mvc.perform(post(URL)).andExpect(status().isUnauthorized());
        verifyNoInteractions(removals);
    }
}
