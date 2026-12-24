package vn.tsolve.platform.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.awscore.AwsRequestOverrideConfiguration;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.paginators.ListObjectsV2Iterable;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.exception.ProblemDetails;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.platform.config.StorageConfig;
import vn.tsolve.platform.dto.StoredFile;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.exception.FileTooLargeException;
import vn.tsolve.platform.exception.InvalidFileKeyException;
import vn.tsolve.platform.service.WorkspaceCatalog;

class ObjectFileStorageTest {

    private static final UUID WORKSPACE_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final String VALID_KEY = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
    private static final String OBJECT_KEY = WORKSPACE_ID + "/" + VALID_KEY;
    private static final String BUCKET = "tsolve-files";

    private final S3Client s3 = mock(S3Client.class);
    private final TenantContext tenantContext = mock(TenantContext.class);
    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
    private final StorageConfig.StorageProperties properties = new StorageConfig.StorageProperties(
            "http://127.0.0.1:3900", "access-key", "secret-key", BUCKET, "https://{site}.tsolve.test", 60L, 16L);
    private final ObjectFileStorage storage = new ObjectFileStorage(
            s3, properties, provider(TenantContext.class, tenantContext), provider(WorkspaceCatalog.class, catalog));

    @BeforeEach
    void bindWorkspace() {
        when(tenantContext.requireWorkspaceId()).thenReturn(WORKSPACE_ID);
    }

    @Test
    void storesContentWithinLimitAndReturnsMetadata() {
        byte[] payload = "0123456789abcdef".getBytes();

        StoredFile stored = storage.store(new ByteArrayInputStream(payload));

        assertThat(stored.sizeBytes()).isEqualTo(16L);
        assertThat(UUID.fromString(stored.key())).isNotNull();
        ArgumentCaptor<PutObjectRequest> requestCaptor = ArgumentCaptor.captor();
        ArgumentCaptor<RequestBody> bodyCaptor = ArgumentCaptor.captor();
        verify(s3).putObject(requestCaptor.capture(), bodyCaptor.capture());
        assertThat(requestCaptor.getValue().bucket()).isEqualTo(BUCKET);
        assertThat(requestCaptor.getValue().key()).isEqualTo(WORKSPACE_ID + "/" + stored.key());
        assertThat(requestCaptor.getValue().contentType()).isEqualTo("application/octet-stream");
        assertThat(requestCaptor.getValue().contentLength()).isEqualTo(16L);
        assertThat(bodyCaptor.getValue().optionalContentLength()).contains(16L);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidStoreInputs")
    void rejectsOversizedOrUnreadableStoreInput(
            String label, InputStream input, Class<? extends RuntimeException> expectedType) {
        assertThatThrownBy(() -> storage.store(input)).isInstanceOf(expectedType);
        verifyNoInteractions(s3);
    }

    static Stream<Arguments> invalidStoreInputs() {
        InputStream failing = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("stream broken");
            }
        };
        return Stream.of(
                arguments("exceeds max bytes", new ByteArrayInputStream(new byte[17]), FileTooLargeException.class),
                arguments("stream throws IOException", failing, UncheckedIOException.class));
    }

    @Test
    void readsObjectUnderBoundWorkspace() {
        @SuppressWarnings("unchecked")
        ResponseInputStream<GetObjectResponse> stream = mock(ResponseInputStream.class);
        when(s3.getObject(ArgumentMatchers.<Consumer<GetObjectRequest.Builder>>any()))
                .thenReturn(stream);

        assertThat(storage.read(VALID_KEY)).isSameAs(stream);
        ArgumentCaptor<Consumer<GetObjectRequest.Builder>> captor = ArgumentCaptor.captor();
        verify(s3).getObject(captor.capture());
        GetObjectRequest.Builder builder = GetObjectRequest.builder();
        captor.getValue().accept(builder);
        GetObjectRequest request = builder.build();
        assertThat(request.bucket()).isEqualTo(BUCKET);
        assertThat(request.key()).isEqualTo(OBJECT_KEY);
    }

    @Test
    void deletesObjectUnderBoundWorkspace() {
        storage.delete(VALID_KEY);

        ArgumentCaptor<Consumer<DeleteObjectRequest.Builder>> captor = ArgumentCaptor.captor();
        verify(s3).deleteObject(captor.capture());
        DeleteObjectRequest.Builder builder = DeleteObjectRequest.builder();
        captor.getValue().accept(builder);
        DeleteObjectRequest request = builder.build();
        assertThat(request.bucket()).isEqualTo(BUCKET);
        assertThat(request.key()).isEqualTo(OBJECT_KEY);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("s3FailureMappings")
    void mapsNoSuchKeyToNotFoundAndRethrowsOtherS3Errors(
            String label,
            BiConsumer<S3Client, S3Exception> stubFailure,
            S3Exception s3Error,
            Consumer<ObjectFileStorage> call,
            Consumer<Throwable> assertFailure) {
        stubFailure.accept(s3, s3Error);

        assertThatThrownBy(() -> call.accept(storage)).satisfies(assertFailure);
    }

    static Stream<Arguments> s3FailureMappings() {
        BiConsumer<S3Client, S3Exception> failRead =
                (client, error) -> when(client.getObject(ArgumentMatchers.<Consumer<GetObjectRequest.Builder>>any()))
                        .thenThrow(error);
        BiConsumer<S3Client, S3Exception> failHead = (client, error) ->
                doThrow(error).when(client).headObject(ArgumentMatchers.<Consumer<HeadObjectRequest.Builder>>any());
        Consumer<ObjectFileStorage> callRead = store -> store.read(VALID_KEY);
        Consumer<ObjectFileStorage> callSignedUrl = store -> store.signedUrl(VALID_KEY);
        Consumer<Throwable> isNotFound =
                error -> assertThat(error).isInstanceOfSatisfying(NotFoundException.class, notFound -> {
                    assertThat(notFound.getCode()).isEqualTo(ProblemDetails.UNEXPECTED_ERROR);
                });
        S3Exception withDetails = (S3Exception) S3Exception.builder()
                .statusCode(500)
                .awsErrorDetails(
                        AwsErrorDetails.builder().errorCode("InternalError").build())
                .message("boom")
                .build();
        S3Exception withoutDetails = (S3Exception)
                S3Exception.builder().statusCode(503).message("unavailable").build();
        return Stream.of(
                arguments(
                        "read NoSuchKey",
                        failRead,
                        NoSuchKeyException.builder()
                                .statusCode(404)
                                .message("missing")
                                .build(),
                        callRead,
                        isNotFound),
                arguments(
                        "signedUrl NoSuchKey",
                        failHead,
                        NoSuchKeyException.builder()
                                .statusCode(404)
                                .message("missing")
                                .build(),
                        callSignedUrl,
                        isNotFound),
                arguments("read S3Exception with error details", failRead, withDetails, callRead, (Consumer<Throwable>)
                        error -> assertThat(error).isSameAs(withDetails)),
                arguments("read S3Exception without error details", failRead, withoutDetails, callRead, (Consumer<
                                Throwable>)
                        error -> assertThat(error).isSameAs(withoutDetails)),
                arguments("signedUrl S3Exception", failHead, withDetails, callSignedUrl, (Consumer<Throwable>)
                        error -> assertThat(error).isSameAs(withDetails)));
    }

    @Test
    void presignsUrlForTheHostOfTheBoundWorkspace() {
        when(catalog.findById(WORKSPACE_ID)).thenReturn(Optional.of(summary("acme")));
        try {
            URI signed = storage.signedUrl(VALID_KEY);

            ArgumentCaptor<Consumer<HeadObjectRequest.Builder>> captor = ArgumentCaptor.captor();
            verify(s3).headObject(captor.capture());
            HeadObjectRequest.Builder builder = HeadObjectRequest.builder();
            captor.getValue().accept(builder);
            assertThat(builder.build().bucket()).isEqualTo(BUCKET);
            assertThat(builder.build().key()).isEqualTo(OBJECT_KEY);
            assertThat(signed.getScheme()).isEqualTo("https");
            assertThat(signed.getHost()).isEqualTo("acme.tsolve.test");
            assertThat(signed.getPath()).isEqualTo("/" + BUCKET + "/" + OBJECT_KEY);
            assertThat(signed.getQuery()).contains("X-Amz-Expires=60").contains("X-Amz-Signature=");
        } finally {
            storage.closePresigners();
        }
    }

    @Test
    void presignsForEachWorkspaceOnItsOwnHost() {
        when(catalog.findById(WORKSPACE_ID)).thenReturn(Optional.of(summary("acme")), Optional.of(summary("beta")));
        try {
            assertThat(storage.signedUrl(VALID_KEY).getHost()).isEqualTo("acme.tsolve.test");
            assertThat(storage.signedUrl(VALID_KEY).getHost()).isEqualTo("beta.tsolve.test");
        } finally {
            storage.closePresigners();
        }
    }

    @Test
    void closesAndForgetsThePresigners() {
        S3Presigner presigner = mock(S3Presigner.class);
        Map<String, S3Presigner> presigners = new HashMap<>(Map.of("acme", presigner));
        ObjectFileStorage target = new ObjectFileStorage(s3, properties, null, null);
        ReflectionTestUtils.setField(target, "presigners", presigners);

        target.closePresigners();

        verify(presigner).close();
        assertThat(presigners).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidSignedUrlCatalogStates")
    void rejectsSignedUrlWhenCatalogOrSiteNameIsInvalid(
            String label, ObjectProvider<WorkspaceCatalog> catalogProvider, String expectedMessage) {
        ObjectFileStorage target =
                new ObjectFileStorage(s3, properties, provider(TenantContext.class, tenantContext), catalogProvider);

        assertThatThrownBy(() -> target.signedUrl(VALID_KEY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(expectedMessage);
    }

    static Stream<Arguments> invalidSignedUrlCatalogStates() {
        WorkspaceCatalog emptyCatalog = mock(WorkspaceCatalog.class);
        when(emptyCatalog.findById(WORKSPACE_ID)).thenReturn(Optional.empty());
        WorkspaceCatalog nullSiteCatalog = mock(WorkspaceCatalog.class);
        when(nullSiteCatalog.findById(WORKSPACE_ID)).thenReturn(Optional.of(summary(null)));
        WorkspaceCatalog badSiteCatalog = mock(WorkspaceCatalog.class);
        when(badSiteCatalog.findById(WORKSPACE_ID)).thenReturn(Optional.of(summary("-bad")));
        return Stream.of(
                arguments(
                        "missing catalog bean",
                        emptyProvider(WorkspaceCatalog.class),
                        "No Workspace catalog is available"),
                arguments(
                        "Workspace not in catalog",
                        provider(WorkspaceCatalog.class, emptyCatalog),
                        "Bound Workspace is not in the catalog"),
                arguments(
                        "null site name",
                        provider(WorkspaceCatalog.class, nullSiteCatalog),
                        "Workspace site name is not a valid host label"),
                arguments(
                        "invalid site name",
                        provider(WorkspaceCatalog.class, badSiteCatalog),
                        "Workspace site name is not a valid host label"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("rejectedGuards")
    void rejectsInvalidKeyOrMissingTenantContextBeforeCallingS3(
            String label,
            ObjectProvider<TenantContext> tenantProvider,
            Consumer<ObjectFileStorage> call,
            Class<? extends RuntimeException> expectedType) {
        ObjectFileStorage target =
                new ObjectFileStorage(s3, properties, tenantProvider, provider(WorkspaceCatalog.class, catalog));

        assertThatThrownBy(() -> call.accept(target)).isInstanceOf(expectedType);
        verifyNoInteractions(s3);
    }

    static Stream<Arguments> rejectedGuards() {
        TenantContext bound = mock(TenantContext.class);
        when(bound.requireWorkspaceId()).thenReturn(WORKSPACE_ID);
        ObjectProvider<TenantContext> boundProvider = provider(TenantContext.class, bound);
        return Stream.of(
                arguments(
                        "null key on read",
                        boundProvider,
                        (Consumer<ObjectFileStorage>) store -> store.read(null),
                        InvalidFileKeyException.class),
                arguments(
                        "non-UUID key on read",
                        boundProvider,
                        (Consumer<ObjectFileStorage>) store -> store.read("../other"),
                        InvalidFileKeyException.class),
                arguments(
                        "invalid key on delete",
                        boundProvider,
                        (Consumer<ObjectFileStorage>) store -> store.delete("not-a-uuid"),
                        InvalidFileKeyException.class),
                arguments(
                        "invalid key on signedUrl",
                        boundProvider,
                        (Consumer<ObjectFileStorage>) store -> store.signedUrl("not-a-uuid"),
                        InvalidFileKeyException.class),
                arguments(
                        "no TenantContext bean",
                        emptyProvider(TenantContext.class),
                        (Consumer<ObjectFileStorage>) store -> store.store(new ByteArrayInputStream(new byte[1])),
                        IllegalStateException.class));
    }

    @Test
    void sumsObjectSizesAcrossPagesWithDefaultTimeout() {
        ListObjectsV2Response page1 = ListObjectsV2Response.builder()
                .contents(
                        S3Object.builder().size(100L).build(),
                        S3Object.builder().size(250L).build())
                .build();
        ListObjectsV2Response page2 = ListObjectsV2Response.builder()
                .contents(S3Object.builder().size(50L).build())
                .build();
        ListObjectsV2Iterable pages = mock(ListObjectsV2Iterable.class);
        when(pages.iterator()).thenReturn(List.of(page1, page2).iterator());
        when(s3.listObjectsV2Paginator(ArgumentMatchers.<Consumer<ListObjectsV2Request.Builder>>any()))
                .thenReturn(pages);

        assertThat(storage.prefixBytes("prefix/", 500)).isEqualTo(400L);

        ArgumentCaptor<Consumer<ListObjectsV2Request.Builder>> captor = ArgumentCaptor.captor();
        verify(s3).listObjectsV2Paginator(captor.capture());
        ListObjectsV2Request.Builder builder = ListObjectsV2Request.builder();
        captor.getValue().accept(builder);
        ListObjectsV2Request request = builder.build();
        assertThat(request.bucket()).isEqualTo(BUCKET);
        assertThat(request.prefix()).isEqualTo("prefix/");
        assertThat(request.maxKeys()).isEqualTo(500);
        assertThat(request.overrideConfiguration().flatMap(AwsRequestOverrideConfiguration::apiCallTimeout))
                .contains(Duration.ofSeconds(10));
    }

    private static WorkspaceSummary summary(String siteName) {
        return new WorkspaceSummary(
                WORKSPACE_ID,
                siteName,
                "Acme",
                WorkspaceStatus.ACTIVE,
                "acme.test",
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    private static <T> ObjectProvider<T> provider(Class<T> type, T bean) {
        return new StaticListableBeanFactory(Map.of("bean", bean)).getBeanProvider(type);
    }

    private static <T> ObjectProvider<T> emptyProvider(Class<T> type) {
        return new StaticListableBeanFactory().getBeanProvider(type);
    }
}
