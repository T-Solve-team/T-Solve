package vn.tsolve.console.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import vn.tsolve.console.entity.SignupEmailCode;

public class SignupEmailCodeRepository {
    private final JdbcClient jdbc;

    public SignupEmailCodeRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void replaceAndInsert(SignupEmailCode code) {
        // A row lock alone cannot serialize two first requests for an address with no rows yet.
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:email,0))")
                .param("email", code.email())
                .query((rs, n) -> true)
                .single();
        jdbc.sql("""
             update signup_email_code set state='REPLACED', expires_at=least(expires_at,:now)
             where lower(email)=:email and state='SENT'
             """)
                .param("now", Timestamp.from(code.createdAt()))
                .param("email", code.email())
                .update();
        jdbc.sql("""
             insert into signup_email_code
             (attempt_id,email,code_hash,link_token_hash,created_at,expires_at,state,mx_not_google)
             values (?,?,?,?,?,?,'SENT',?)
             """)
                .params(
                        code.attemptId(),
                        code.email(),
                        code.codeHash(),
                        code.linkTokenHash(),
                        Timestamp.from(code.createdAt()),
                        Timestamp.from(code.expiresAt()),
                        code.mxNotGoogle())
                .update();
    }

    public Optional<SignupEmailCode> lockAttempt(UUID id) {
        return read("select * from signup_email_code where attempt_id=? for update", id);
    }

    public Optional<SignupEmailCode> lockLink(String hash) {
        return read("select * from signup_email_code where link_token_hash=? for update", hash);
    }

    /** The row of a live verification token, locked: a second submit of the same token waits and then finds none. */
    public Optional<SignupEmailCode> lockVerified(String hash, Instant now) {
        return read("""
                select * from signup_email_code
                where verification_token_hash=? and state='VERIFIED' and verified_until>? for update
                """, hash, Timestamp.from(now));
    }

    /** True when the hash is a verification token that is still within its time. */
    public boolean hasLiveToken(String hash, Instant now) {
        return jdbc.sql("""
                select exists (select 1 from signup_email_code
                where verification_token_hash=? and state='VERIFIED' and verified_until>?)
                """)
                .params(hash, Timestamp.from(now))
                .query(Boolean.class)
                .single();
    }

    public Optional<SignupEmailCode> find(UUID id) {
        return read("select * from signup_email_code where attempt_id=?", id);
    }

    private Optional<SignupEmailCode> read(String sql, Object... keys) {
        return jdbc.sql(sql)
                .params(keys)
                .query((rs, i) -> {
                    Timestamp until = rs.getTimestamp("verified_until");
                    return new SignupEmailCode(
                            rs.getObject("attempt_id", UUID.class),
                            rs.getString("email"),
                            rs.getString("code_hash"),
                            rs.getString("link_token_hash"),
                            rs.getString("verification_token_hash"),
                            rs.getInt("wrong_tries"),
                            rs.getTimestamp("created_at").toInstant(),
                            rs.getTimestamp("expires_at").toInstant(),
                            rs.getString("state"),
                            until == null ? null : until.toInstant(),
                            rs.getBoolean("mx_not_google"));
                })
                .optional();
    }

    public void wrong(UUID id, boolean locked, Instant now) {
        jdbc.sql("""
            update signup_email_code set wrong_tries=wrong_tries+1,
              state=case when :locked then 'LOCKED' else state end,
              expires_at=case when :locked then :now else expires_at end
            where attempt_id=:id
            """)
                .param("locked", locked)
                .param("now", Timestamp.from(now))
                .param("id", id)
                .update();
    }

    public void consume(UUID id, Instant now) {
        jdbc.sql("update signup_email_code set state='CONSUMED', expires_at=? where attempt_id=?")
                .params(Timestamp.from(now), id)
                .update();
    }

    public void verified(UUID id, Instant now, Instant until, String hash) {
        jdbc.sql("""
            update signup_email_code set state='VERIFIED', expires_at=?, verified_until=?, verification_token_hash=?
            where attempt_id=?
            """)
                .params(Timestamp.from(now), Timestamp.from(until), hash, id)
                .update();
    }

    public void cleanup(Instant cutoff, Instant now) {
        jdbc.sql("delete from signup_email_code where expires_at<=? and (verified_until is null or verified_until<=?)")
                .params(Timestamp.from(cutoff), Timestamp.from(now))
                .update();
    }
}
