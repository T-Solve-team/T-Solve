--liquibase formatted sql

--changeset identity:059-identity-jira-account-links-one-per-account
-- AC-001.79: one Jira account link per Account; an Account with several links keeps its most recent one
DELETE FROM jira_account_links l
USING (
    SELECT id,
           row_number() OVER (PARTITION BY account_id ORDER BY linked_at DESC, id DESC) AS rank
    FROM jira_account_links
) ranked
WHERE l.id = ranked.id
  AND ranked.rank > 1;

DROP INDEX idx_jira_account_links_account_id;

ALTER TABLE jira_account_links
    ADD CONSTRAINT uq_jira_account_links_account_id UNIQUE (account_id);

--rollback ALTER TABLE jira_account_links DROP CONSTRAINT uq_jira_account_links_account_id;
--rollback CREATE INDEX idx_jira_account_links_account_id ON jira_account_links (account_id);
