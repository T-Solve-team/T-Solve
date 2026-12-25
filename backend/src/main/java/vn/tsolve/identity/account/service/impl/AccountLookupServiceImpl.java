package vn.tsolve.identity.account.service.impl;

import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.account.Account;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.account.AccountRole;
import vn.tsolve.identity.account.AccountRoleRepository;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.account.service.AccountLookupService;

@Service
public class AccountLookupServiceImpl implements AccountLookupService {

    private final AccountRepository accounts;
    private final AccountRoleRepository roles;

    public AccountLookupServiceImpl(AccountRepository accounts, AccountRoleRepository roles) {
        this.accounts = accounts;
        this.roles = roles;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TSolveUser> findActive(UUID accountId) {
        return accounts.findById(accountId)
                .filter(account -> account.getStatus() == AccountStatus.ACTIVE)
                .map(account -> new TSolveUser(
                        account.getId(),
                        account.getEmail(),
                        account.getFullName() == null ? "" : account.getFullName(),
                        roles.findByUserId(account.getId()).stream()
                                .map(AccountRole::role)
                                .collect(Collectors.toSet())));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> findName(UUID accountId) {
        return accounts.findById(accountId).map(Account::getFullName);
    }
}
