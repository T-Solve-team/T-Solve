package vn.tsolve.tracker.service.impl;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs short database transactions for {@link CountdownServiceImpl} so outbound Jira calls never hold a transaction
 * open (backend AGENTS §4).
 */
@Component
class CountdownTransactions {

    @Transactional
    public void run(Runnable action) {
        action.run();
    }
}
