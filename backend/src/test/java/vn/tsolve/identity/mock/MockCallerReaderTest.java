package vn.tsolve.identity.mock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;

class MockCallerReaderTest {

    @ParameterizedTest
    @CsvSource(
            value = {"Alice@Acme.Test, Alice, Alice", "nameless@acme.test, NULL, ''"},
            nullValues = "NULL")
    @SuppressWarnings("unchecked")
    void readsActiveCallerWithRolesAndDefaultsNullFullName(String email, String dbFullName, String expectedFullName)
            throws Exception {
        UUID userId = UUID.randomUUID();
        JdbcClient jdbc = mock(JdbcClient.class);
        JdbcClient.StatementSpec userSpec = mock(JdbcClient.StatementSpec.class);
        JdbcClient.MappedQuerySpec<TSolveUser> userQuery = mock(JdbcClient.MappedQuerySpec.class);
        JdbcClient.StatementSpec roleSpec = mock(JdbcClient.StatementSpec.class);
        JdbcClient.MappedQuerySpec<Role> roleQuery = mock(JdbcClient.MappedQuerySpec.class);

        when(jdbc.sql(anyString())).thenReturn(userSpec, roleSpec);
        when(userSpec.param("email", email.toLowerCase())).thenReturn(userSpec);
        when(userSpec.query(any(RowMapper.class))).thenAnswer(invocation -> {
            RowMapper<TSolveUser> mapper = invocation.getArgument(0);
            ResultSet rs = mock(ResultSet.class);
            when(rs.getObject("id", UUID.class)).thenReturn(userId);
            when(rs.getString("email")).thenReturn(email.toLowerCase());
            when(rs.getString("full_name")).thenReturn(dbFullName);
            TSolveUser mapped = mapper.mapRow(rs, 0);
            when(userQuery.optional()).thenReturn(Optional.of(mapped));
            return userQuery;
        });

        when(roleSpec.param("id", userId)).thenReturn(roleSpec);
        when(roleSpec.query(any(RowMapper.class))).thenAnswer(invocation -> {
            RowMapper<Role> mapper = invocation.getArgument(0);
            ResultSet rs = mock(ResultSet.class);
            when(rs.getString("role")).thenReturn("ADMIN");
            Role mapped = mapper.mapRow(rs, 0);
            when(roleQuery.list()).thenReturn(List.of(mapped));
            return roleQuery;
        });

        Optional<TSolveUser> caller = new MockCallerReader(jdbc).read(email);

        assertThat(caller).isPresent();
        assertThat(caller.get().id()).isEqualTo(userId);
        assertThat(caller.get().email()).isEqualTo(email.toLowerCase());
        assertThat(caller.get().fullName()).isEqualTo(expectedFullName);
        assertThat(caller.get().roles()).containsExactlyInAnyOrder(Role.EMPLOYEE, Role.ADMIN);
    }

    @Test
    @SuppressWarnings("unchecked")
    void returnsEmptyWhenNoActiveCallerExists() {
        JdbcClient jdbc = mock(JdbcClient.class);
        JdbcClient.StatementSpec userSpec = mock(JdbcClient.StatementSpec.class);
        JdbcClient.MappedQuerySpec<TSolveUser> userQuery = mock(JdbcClient.MappedQuerySpec.class);
        when(jdbc.sql(anyString())).thenReturn(userSpec);
        when(userSpec.param("email", "missing@acme.test")).thenReturn(userSpec);
        when(userSpec.query(any(RowMapper.class))).thenReturn(userQuery);
        when(userQuery.optional()).thenReturn(Optional.empty());

        assertThat(new MockCallerReader(jdbc).read("Missing@Acme.Test")).isEmpty();
    }
}
