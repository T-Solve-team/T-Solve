package vn.tsolve.triage.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class WorkspaceJiraSiteTest {

    @Mock
    private JdbcTemplate jdbc;

    @InjectMocks
    private WorkspaceJiraSite service;

    @ParameterizedTest
    @MethodSource("siteAddresses")
    void returnsFirstNonBlankWorkspaceSiteAddress_AC_003_5_AC_003_6(List<String> rows, Optional<String> expected) {
        given(jdbc.queryForList("SELECT jira_site_address FROM workspace", String.class))
                .willReturn(rows);

        assertThat(service.url()).isEqualTo(expected);
    }

    private static Stream<Arguments> siteAddresses() {
        return Stream.of(
                Arguments.of(
                        Arrays.asList(null, "  ", "https://acme.atlassian.net/", "https://other.atlassian.net/"),
                        Optional.of("https://acme.atlassian.net/")),
                Arguments.of(Arrays.asList(null, "  "), Optional.empty()));
    }
}
