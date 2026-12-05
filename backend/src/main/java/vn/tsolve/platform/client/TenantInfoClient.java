package vn.tsolve.platform.client;

import java.net.URI;

/** Reads Jira's public tenant information for a normalised HTTPS site. */
public interface TenantInfoClient {

    String readCloudId(URI site);

    /** The URL or one of its resolved addresses is disallowed. */
    final class InvalidHostException extends RuntimeException {}

    /** The tenant endpoint or its cloudId could not be read. */
    final class UnreadableException extends RuntimeException {}
}
