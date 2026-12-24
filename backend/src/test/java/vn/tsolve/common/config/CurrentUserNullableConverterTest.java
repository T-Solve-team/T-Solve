package vn.tsolve.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.oas.models.media.Schema;
import java.util.Collections;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.common.session.dto.CurrentUserResponse;

class CurrentUserNullableConverterTest {

    private final CurrentUserNullableConverter converter = new CurrentUserNullableConverter();

    @SuppressWarnings("rawtypes")
    static Stream<Arguments> noOpCases() {
        Schema<?> modelWithoutDepartment = new Schema<>();
        modelWithoutDepartment.setProperties(Map.of("user", new Schema<>()));
        return Stream.of(
                Arguments.of(new AnnotatedType(CurrentUserResponse.class), Map.<String, Schema>of()),
                Arguments.of(
                        new AnnotatedType(CurrentUserResponse.class),
                        Map.<String, Schema>of("CurrentUser", new Schema<>())),
                Arguments.of(
                        new AnnotatedType(CurrentUserResponse.class),
                        Map.<String, Schema>of("CurrentUser", modelWithoutDepartment)),
                Arguments.of(new AnnotatedType(), Map.<String, Schema>of()));
    }

    @ParameterizedTest
    @MethodSource("noOpCases")
    @SuppressWarnings("rawtypes")
    void leavesSchemaUntouchedWhenChainEmptyOrDepartmentMissing(AnnotatedType type, Map<String, Schema> definedModels) {
        ModelConverterContext context = mock(ModelConverterContext.class);
        when(context.getDefinedModels()).thenReturn(definedModels);

        Schema resolved = converter.resolve(type, context, Collections.emptyIterator());

        assertThat(resolved).isNull();
        assertThat(definedModels.values())
                .noneMatch(schema ->
                        schema.getProperties() != null && schema.getProperties().containsKey("department"));
    }
}
