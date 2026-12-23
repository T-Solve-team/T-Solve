package vn.tsolve.wiki.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.wiki.dto.CreateWikiFolderRequest;
import vn.tsolve.wiki.dto.UpdateWikiFolderRequest;
import vn.tsolve.wiki.dto.WikiFolder;
import vn.tsolve.wiki.exception.WikiFolderInvalidParentException;
import vn.tsolve.wiki.service.WikiFolderService;

@WebMvcTest(
        useDefaultFilters = false,
        includeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = WikiFolderController.class))
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class WikiFolderControllerTest {
    @Autowired
    private MockMvc mvc;

    @MockBean
    private WikiFolderService service;

    private static final UUID SPACE = UUID.randomUUID();
    private static final UUID FOLDER = UUID.randomUUID();
    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Test
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void createsWithOptionalParentAndReturnsFolder_AC_003_1() throws Exception {
        when(service.create(any(), any(), any())).thenReturn(new WikiFolder(FOLDER, null, "Guides", 1));
        mvc.perform(write("POST").content("{\"name\":\" Guides \"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.folderId").value(FOLDER.toString()))
                .andExpect(jsonPath("$.parentId").isEmpty())
                .andExpect(jsonPath("$.name").value("Guides"))
                .andExpect(jsonPath("$.level").value(1));
        verify(service).create(USER, SPACE, new CreateWikiFolderRequest(" Guides ", null));
    }

    @Test
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void passesRenameAndExplicitRootMove_AC_003_2() throws Exception {
        when(service.update(any(), any(), any())).thenReturn(new WikiFolder(FOLDER, null, "Renamed", 1));
        mvc.perform(write("PUT").content("{\"name\":\"Renamed\",\"parentId\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed"));
        verify(service).update(USER, FOLDER, new UpdateWikiFolderRequest("Renamed", null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT"})
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void validatesMissingBlankAndOversizedNames_AC_003_3(String method) throws Exception {
        for (String name : new String[] {"null", "\"\"", "\"   \"", "\"\u2003\u2003\""}) {
            mvc.perform(write(method).content("{\"name\":" + name + ",\"parentId\":null}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("MSG01"))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("name"));
        }
        mvc.perform(write(method).content("{\"parentId\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG01"));
        mvc.perform(write(method).content("{\"name\":\"" + "x".repeat(101) + "\",\"parentId\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG02"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"))
                .andExpect(jsonPath("$.fieldErrors[0].params.max_length").value(100));
        verifyNoInteractions(service);
    }

    @Test
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void checksNameLengthBeforeStrippingAndAcceptsLimit_AC_003_3() throws Exception {
        mvc.perform(write("POST").content("{\"name\":\" " + "x".repeat(100) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG02"));
        verifyNoInteractions(service);
        mvc.perform(write("POST").content("{\"name\":\"" + "x".repeat(100) + "\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void requiresExplicitParentOnPut_AC_003_2() throws Exception {
        mvc.perform(write("PUT").content("{\"name\":\"Guides\"}")).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @MethodSource("serviceRefusals")
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void mapsServiceRefusalsToContractErrors_AC_003_4_AC_003_5_AC_003_6_AC_003_7_AC_003_9_AC_003_10(
            String method, RuntimeException refusal, int httpStatus, Map<String, Object> expected) throws Exception {
        doThrow(refusal).when(service).create(any(), any(), any());
        doThrow(refusal).when(service).update(any(), any(), any());
        doThrow(refusal).when(service).delete(any(), any());

        var response = mvc.perform(write(method).content("{\"name\":\"Guides\",\"parentId\":null}"))
                .andExpect(status().is(httpStatus));

        for (var entry : expected.entrySet()) {
            response.andExpect(jsonPath(entry.getKey()).value(entry.getValue()));
        }
    }

    private static Stream<Arguments> serviceRefusals() {
        return Stream.of(
                Arguments.of(
                        "POST",
                        new BusinessRuleException("MSG85", Map.of(), "name"),
                        409,
                        Map.of("$.code", "MSG85", "$.fieldErrors[0].field", "name")),
                Arguments.of(
                        "PUT",
                        new WikiFolderInvalidParentException(),
                        400,
                        Map.of("$.code", "MSG86", "$.fieldErrors[0].field", "parentId")),
                Arguments.of("DELETE", new NotFoundException("MSG04", Map.of()), 404, Map.of("$.code", "MSG04")),
                Arguments.of(
                        "DELETE",
                        new BusinessRuleException("MSG87", Map.of("folder_count", 2, "document_count", 3)),
                        409,
                        Map.of("$.code", "MSG87", "$.params.folder_count", 2, "$.params.document_count", 3)),
                Arguments.of("POST", new AccessDeniedException("MSG08"), 403, Map.of("$.code", "MSG08")));
    }

    @Test
    @WithTSolveUser(roles = Role.KNOWLEDGE_MANAGER)
    void deletesEmptyFolderWithoutBody_AC_003_8() throws Exception {
        mvc.perform(write("DELETE")).andExpect(status().isNoContent());
        verify(service).delete(USER, FOLDER);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    @WithTSolveUser(roles = {Role.EMPLOYEE, Role.ADMIN})
    void rejectsOtherRolesBeforeService_AC_003_10(String method) throws Exception {
        mvc.perform(write(method).content("{\"name\":\"Guides\",\"parentId\":null}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void rejectsAnonymous_AC_003_10(String method) throws Exception {
        mvc.perform(write(method).content("{\"name\":\"Guides\",\"parentId\":null}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        verifyNoInteractions(service);
    }

    private MockHttpServletRequestBuilder write(String method) {
        var request =
                switch (method) {
                    case "POST" -> post("/api/v1/wiki/spaces/{id}/folders", SPACE);
                    case "PUT" -> put("/api/v1/wiki/folders/{id}", FOLDER);
                    case "DELETE" -> delete("/api/v1/wiki/folders/{id}", FOLDER);
                    default -> throw new IllegalArgumentException(method);
                };
        return request.with(csrf()).contentType(MediaType.APPLICATION_JSON);
    }
}
