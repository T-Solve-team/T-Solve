package vn.tsolve.platform.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import vn.tsolve.platform.dto.WorkspaceSummary;

class RegistryRepositoryTest {

    @ParameterizedTest(name = "{0}")
    @MethodSource("nullKeyLookups")
    void returnsEmptyWithoutQueryingWhenKeyIsNull(
            String label, Function<RegistryRepository, Optional<WorkspaceSummary>> lookup) {
        JdbcClient jdbc = mock(JdbcClient.class);
        RegistryRepository repository = new RegistryRepository(jdbc);

        assertThat(lookup.apply(repository)).isEmpty();
        verifyNoInteractions(jdbc);
    }

    static Stream<Arguments> nullKeyLookups() {
        return Stream.of(
                arguments("findById(null)", (Function<RegistryRepository, Optional<WorkspaceSummary>>)
                        repo -> repo.findById(null)),
                arguments("findBySiteName(null)", (Function<RegistryRepository, Optional<WorkspaceSummary>>)
                        repo -> repo.findBySiteName(null)),
                arguments("findByCloudId(null)", (Function<RegistryRepository, Optional<WorkspaceSummary>>)
                        repo -> repo.findByCloudId(null)));
    }
}
