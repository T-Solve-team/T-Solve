--liquibase formatted sql

--changeset platform:C003-registry-company-name

ALTER TABLE tenant_workspace ADD COLUMN company_name TEXT;
UPDATE tenant_workspace SET company_name = site_name;
ALTER TABLE tenant_workspace ALTER COLUMN company_name SET NOT NULL;
ALTER TABLE tenant_workspace
    ADD CONSTRAINT ck_tenant_workspace_company_name CHECK (char_length(btrim(company_name)) BETWEEN 1 AND 200);

ALTER TABLE tenant_workspace ADD COLUMN first_admin_account_id UUID;

-- Fails (not skips) when two rows share a Google domain: the whole changeset rolls back.
CREATE UNIQUE INDEX uq_tenant_workspace_google_domain ON tenant_workspace (google_domain);
