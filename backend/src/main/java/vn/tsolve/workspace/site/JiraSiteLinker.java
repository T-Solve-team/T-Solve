package vn.tsolve.workspace.site;

/**
 * Links a normalised HTTPS Jira site to the bound Workspace through the catalog (AC-004.19 to AC-004.24).
 * The catalog also enforces ownership for concurrent requests.
 */
public interface JiraSiteLinker {

    /**
     * @param normalisedSiteUrl a site already normalised by {@link JiraSiteRule}
     * @return the site's cloudId
     * @throws JiraSiteLinkRefusedException when the link is refused or tenant information cannot be read
     */
    String linkJiraSite(String normalisedSiteUrl) throws JiraSiteLinkRefusedException;

    /**
     * Reads the site's cloud id before Setup links it (AC-011.8). Returns a canonical lower-case UUID for the
     * Jira gateway path.
     *
     * @param normalisedSiteUrl a site already normalised by {@link JiraSiteRule}
     * @return the site's cloudId
     * @throws JiraSiteLinkRefusedException ({@code UNREADABLE}) when it cannot be read or is not a canonical UUID
     */
    String readCloudId(String normalisedSiteUrl) throws JiraSiteLinkRefusedException;
}
