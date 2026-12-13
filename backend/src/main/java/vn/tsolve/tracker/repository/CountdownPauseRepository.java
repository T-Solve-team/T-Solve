package vn.tsolve.tracker.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.tracker.entity.CountdownPause;

public interface CountdownPauseRepository extends JpaRepository<CountdownPause, UUID> {

    Optional<CountdownPause> findBySingletonTrue();

    /** Acquires a row-level write lock on the singleton pause row inside a pause or resume transaction (AC-018.6). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from CountdownPause p where p.singleton = true")
    Optional<CountdownPause> findBySingletonTrueForUpdate();

    /** Ensures the singleton pause row exists without racing against another tick (AC-018.6). */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value = "INSERT INTO tracker_countdown_pause (singleton) VALUES (TRUE) ON CONFLICT (singleton) DO NOTHING",
            nativeQuery = true)
    int insertSingletonIfMissing();
}
