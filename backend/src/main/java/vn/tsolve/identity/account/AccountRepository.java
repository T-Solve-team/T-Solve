package vn.tsolve.identity.account;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    /** The sign-in lookup: an exact match on the lower-cased unique column, so the unique index is used. */
    Optional<Account> findByEmail(String email);

    /** The sign-in lookup by the bound Keycloak subject (unique). */
    Optional<Account> findByKeycloakSub(String sub);

    /**
     * Binds the sub to an Active Account that holds none or already holds this same sub; returns the rows changed (0 =
     * deactivated meanwhile, or another sub was bound).
     */
    @Modifying
    @Query("update Account a set a.keycloakSub = :sub where a.id = :id and a.status = vn.tsolve.identity.account"
            + ".AccountStatus.ACTIVE and (a.keycloakSub is null or a.keycloakSub = :sub)")
    int bindKeycloakSub(@Param("id") UUID id, @Param("sub") String sub);

    long countByStatus(AccountStatus status);

    interface AccountEmail {
        UUID getId();

        String getEmail();
    }

    /** Every Account, Deactivated included (AC-005.18). */
    @Query("select a.id as id, a.email as email from Account a order by a.id")
    List<AccountEmail> findAllEmails();

    /** Accounts of any status whose last sign-in is at or after the cutoff (AC-001.81). */
    @Query("select count(a) from Account a where a.lastSignInAt >= :since")
    long countSignedInSince(@Param("since") java.time.Instant since);

    interface SignInSummary {
        java.time.Instant getLastSignInAt();

        long getSignedInSince();
    }

    /** One aggregate row over Accounts of any status (AC-001.85). */
    @Query("select max(a.lastSignInAt) as lastSignInAt, count(case when a.lastSignInAt >= :since then 1 end)"
            + " as signedInSince from Account a")
    SignInSummary summarizeSignIns(@Param("since") java.time.Instant since);

    /**
     * Records a sign-in on an Active Account only: the last time, the first time once, and the name when the Account
     * still has source T_SOLVE. The source check also covers a Jira takeover after the sign-in lookup.
     */
    @Modifying
    @Query("update Account a set a.fullName = case when a.source = vn.tsolve.identity.account.AccountSource.T_SOLVE"
            + " then coalesce(:name, a.fullName) else a.fullName end, a.lastSignInAt = :now,"
            + " a.firstSignInAt = coalesce(a.firstSignInAt, :now) where a.id = :id and a.status ="
            + " vn.tsolve.identity.account.AccountStatus.ACTIVE")
    int recordSignIn(@Param("id") UUID id, @Param("name") String name, @Param("now") java.time.Instant now);
}
