--liquibase formatted sql

--changeset triage:094-triage-closed-issues
-- Issues a person closed in Jira before KAN-587 are still marked open, so new issues keep being reported as their
-- possible duplicates and get no Automatic comment (triage AC-007.4, BUG-590). The Jira App recorded them as Done.
UPDATE issue_embedding e
   SET is_open = FALSE, updated_at = now()
  FROM jira_issue_done_state d
 WHERE d.project_id = e.project_id AND d.jira_issue_key = e.jira_issue_key AND d.done AND e.is_open;

--rollback SELECT 1;
