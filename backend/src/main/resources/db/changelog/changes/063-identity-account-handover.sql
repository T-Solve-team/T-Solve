--liquibase formatted sql

--changeset identity:063-identity-account-handover
CREATE TABLE account_handover (
    user_id UUID NOT NULL,
    space_id BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, space_id),
    FOREIGN KEY (space_id, user_id) REFERENCES space_manager (space_id, user_id) ON DELETE CASCADE
);
CREATE INDEX idx_account_handover_space ON account_handover (space_id);

--rollback DROP TABLE account_handover;
