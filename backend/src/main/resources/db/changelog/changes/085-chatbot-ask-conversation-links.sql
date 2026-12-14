--liquibase formatted sql

--changeset chatbot:085-chatbot-ask-conversation-links
-- jira-app AC-010.3, AC-010.20, AC-010.21, AC-015.16: an Ask T-Solve answer keeps its conversation and the sources the
-- page showed; a conversation is linked to every issue created from it (renumber at merge if 085 is taken).
ALTER TABLE chatbot_answer ADD COLUMN conversation_id UUID;
ALTER TABLE chatbot_answer ADD COLUMN citations JSONB;
CREATE INDEX idx_chatbot_answer_conversation ON chatbot_answer (conversation_id) WHERE conversation_id IS NOT NULL;
CREATE TABLE ask_conversation_issue (
    ask_conversation_issue_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id UUID NOT NULL,
    jira_issue_key VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ask_conversation_issue UNIQUE (conversation_id, jira_issue_key)
);
CREATE INDEX idx_ask_conversation_issue_key ON ask_conversation_issue (jira_issue_key);
-- A link is only ever added, never changed, so the table has no updated_at.
COMMENT ON TABLE ask_conversation_issue IS 'tsolve:append-only';
--rollback DROP TABLE ask_conversation_issue;
--rollback DROP INDEX idx_chatbot_answer_conversation;
--rollback ALTER TABLE chatbot_answer DROP COLUMN citations, DROP COLUMN conversation_id;
