package vn.tsolve.console.config;

/** The Console's beans need the catalog database, which exists only where {@code REGISTRY_DB_URL} is set. */
public final class ConsoleCatalog {

    /** The condition of platform's {@code RegistryDataSourceConfig}. */
    public static final String CONFIGURED = "!'${tsolve.registry.url:}'.isBlank()";

    /** Bean names of platform's catalog infrastructure; not autowire candidates, so they are looked up by name. */
    static final String JDBC_CLIENT = "registryJdbcClient";

    static final String TRANSACTION_MANAGER = "registryTransactionManager";

    private ConsoleCatalog() {}
}
