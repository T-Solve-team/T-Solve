--liquibase formatted sql

--changeset review:073-review-update-source-entry-time splitStatements:false
-- STORY-016 (AC-016.1): record queue entry time for UPDATE versions as well as SOLUTION_FORM tickets.
CREATE OR REPLACE FUNCTION record_review_queue_entry() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.source IN ('SOLUTION_FORM', 'UPDATE') AND NEW.status = 'PENDING_REVIEW'
        AND (TG_OP = 'INSERT' OR OLD.status IS DISTINCT FROM NEW.status) THEN
        NEW.review_queue_entered_at := statement_timestamp();
    END IF;
    RETURN NEW;
END;
$$;

--rollback CREATE OR REPLACE FUNCTION record_review_queue_entry() RETURNS trigger LANGUAGE plpgsql AS 'BEGIN IF NEW.source = ''SOLUTION_FORM'' AND NEW.status = ''PENDING_REVIEW'' AND (TG_OP = ''INSERT'' OR OLD.status IS DISTINCT FROM NEW.status) THEN NEW.review_queue_entered_at := statement_timestamp(); END IF; RETURN NEW; END;';

--changeset review:073-review-update-source-notify splitStatements:false
-- STORY-016 (AC-016.1): notify the Review Queue event stream for UPDATE versions as well as SOLUTION_FORM tickets.
CREATE OR REPLACE FUNCTION notify_review_queue() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.source IN ('SOLUTION_FORM', 'UPDATE') AND NEW.status = 'PENDING_REVIEW' THEN
            PERFORM pg_notify('review_queue', NEW.project_id::text);
        END IF;
        RETURN NULL;
    END IF;

    IF NEW.source IN ('SOLUTION_FORM', 'UPDATE') AND NEW.status = 'PENDING_REVIEW' AND OLD.status IS DISTINCT FROM NEW.status THEN
        PERFORM pg_notify('review_queue', NEW.project_id::text);
    ELSIF OLD.status = 'PENDING_REVIEW' AND NEW.status IS DISTINCT FROM OLD.status THEN
        PERFORM pg_notify('review_queue', OLD.project_id::text);
    ELSIF NEW.source IN ('SOLUTION_FORM', 'UPDATE') AND NEW.status = 'PENDING_REVIEW'
        AND OLD.project_id IS DISTINCT FROM NEW.project_id THEN
        PERFORM pg_notify('review_queue', OLD.project_id::text);
        PERFORM pg_notify('review_queue', NEW.project_id::text);
    END IF;
    RETURN NULL;
END;
$$;

--rollback CREATE OR REPLACE FUNCTION notify_review_queue() RETURNS trigger LANGUAGE plpgsql AS 'BEGIN IF TG_OP = ''INSERT'' THEN IF NEW.source = ''SOLUTION_FORM'' AND NEW.status = ''PENDING_REVIEW'' THEN PERFORM pg_notify(''review_queue'', NEW.project_id::text); END IF; RETURN NULL; END IF; IF NEW.source = ''SOLUTION_FORM'' AND NEW.status = ''PENDING_REVIEW'' AND OLD.status IS DISTINCT FROM NEW.status THEN PERFORM pg_notify(''review_queue'', NEW.project_id::text); ELSIF OLD.status = ''PENDING_REVIEW'' AND NEW.status IS DISTINCT FROM OLD.status THEN PERFORM pg_notify(''review_queue'', OLD.project_id::text); ELSIF NEW.source = ''SOLUTION_FORM'' AND NEW.status = ''PENDING_REVIEW'' AND OLD.project_id IS DISTINCT FROM NEW.project_id THEN PERFORM pg_notify(''review_queue'', OLD.project_id::text); PERFORM pg_notify(''review_queue'', NEW.project_id::text); END IF; RETURN NULL; END;';
