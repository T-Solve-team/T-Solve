--liquibase formatted sql

--changeset platform-console:C005-workspace-version
ALTER TABLE tenant_workspace ADD COLUMN version INTEGER NOT NULL DEFAULT 0;

--changeset platform-console:C005-workspace-status-version splitStatements:false
-- Both the Console and the ops runner change status through provisioning.
CREATE FUNCTION increment_workspace_status_version() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.version := OLD.version + 1;
    RETURN NEW;
END;
$$;
CREATE TRIGGER workspace_status_version BEFORE UPDATE OF status ON tenant_workspace
    FOR EACH ROW WHEN (OLD.status IS DISTINCT FROM NEW.status)
    EXECUTE FUNCTION increment_workspace_status_version();
