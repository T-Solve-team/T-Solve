--liquibase formatted sql

--changeset platform-console:C006-signup-token-hash-index
-- hasLiveToken and the submit look up a hash of a random token; the column is nullable, so many nulls are allowed.
CREATE UNIQUE INDEX uq_signup_email_code_token_hash ON signup_email_code (verification_token_hash);
