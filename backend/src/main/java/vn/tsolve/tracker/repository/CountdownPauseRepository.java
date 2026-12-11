package vn.tsolve.tracker.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.tsolve.tracker.entity.CountdownPause;

public interface CountdownPauseRepository extends JpaRepository<CountdownPause, UUID> {

    Optional<CountdownPause> findBySingletonTrue();
}
