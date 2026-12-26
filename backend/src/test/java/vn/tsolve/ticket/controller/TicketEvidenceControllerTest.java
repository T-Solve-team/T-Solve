package vn.tsolve.ticket.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.config.MethodSecurityConfig;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.ticket.dto.EvidenceFile;
import vn.tsolve.ticket.service.TicketEvidenceService;

@WebMvcTest(TicketEvidenceController.class)
@Import(MethodSecurityConfig.class)
@TestPropertySource(properties = {"tsolve.cors.allowed-origins=http://localhost:5173", "server.port=0"})
class TicketEvidenceControllerTest {

    private static final String PATH = "/api/v1/tickets/{ticketId}/evidence/{evidenceId}/file";
    private static final UUID TICKET = UUID.randomUUID();
    private static final UUID FILE = UUID.randomUUID();

    @Autowired
    private MockMvc mvc;

    @MockBean
    private TicketEvidenceService evidence;

    @ParameterizedTest
    @EnumSource(
            value = Role.class,
            names = {"TICKET_RESOLVER", "PROJECT_MANAGER"})
    void AC_008_12_BUG_625_downloadsUtf8Attachment(Role role) throws Exception {
        var user = new TSolveUser(UUID.randomUUID(), "user@example.test", "An", Set.of(role));
        var token = new UsernamePasswordAuthenticationToken(user, null, user.authorities());
        byte[] bytes = {1, 2, 3};
        when(evidence.download(user.id(), TICKET, FILE))
                .thenReturn(new EvidenceFile("Ảnh\r\n.png", "image/png", bytes));

        var response = mvc.perform(get(PATH, TICKET, FILE).with(authentication(token)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(bytes))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn()
                .getResponse();

        String header = response.getHeader(HttpHeaders.CONTENT_DISPOSITION);
        assertThat(header)
                .startsWith("attachment;")
                .contains("filename*=UTF-8''")
                .doesNotContain("\r", "\n");
        assertThat(ContentDisposition.parse(header).getFilename()).isEqualTo("Ảnh.png");
    }

    @Test
    @WithTSolveUser
    void AC_008_13_BUG_625_deniesEmployee() throws Exception {
        mvc.perform(get(PATH, TICKET, FILE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(evidence);
    }
}
