package vn.tsolve.platform.registry;

/** Test-only factory exposing {@link TenantPoolRegistry}'s package-private constructor to integration tests. */
public final class TenantPoolRegistryFactory {

    private TenantPoolRegistryFactory() {}

    public static TenantPoolRegistry create(
            RegistryRepository registry, PasswordCipher cipher, String host, int port, int poolMax) {
        return new TenantPoolRegistry(registry, cipher, host, port, poolMax);
    }
}
