package vn.tsolve.identity.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.security.Role;
import vn.tsolve.identity.signin.port.TenantScope;

/**
 * Task 14a (KAN-247): {@code createFirstAdmin} of {@link AccountFirstAdminCreator} (AC-010.1, .3, .4, .5). The Admin
 * Role row is written through {@code AccountRoleRepository.insert(userId, role, assignedAt)} (decision Q1); the
 * creator is built as {@code new AccountFirstAdminCreator(scope, accounts, roles)}.
 */
class AccountFirstAdminCreatorTest {

    private static final UUID ACME = new UUID(14, 1);
    private static final UUID BETA = new UUID(14, 2);
    private static final String EMAIL = " Lan.Tran@Company.Example ";
    private static final String LOWER = "lan.tran@company.example";

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final AccountRoleRepository roles = mock(AccountRoleRepository.class);
    private final AtomicReference<Account> saved = new AtomicReference<>();
    private UUID bound;

    private final TenantScope scope = new TenantScope() {
        @Override
        public UUID currentWorkspaceId() {
            if (bound == null) {
                throw new IllegalStateException("no Workspace is bound to this thread");
            }
            return bound;
        }

        @Override
        public <T> T runIn(UUID workspaceId, Supplier<T> work) {
            return work.get();
        }
    };

    private AccountFirstAdminCreator creator;

    @BeforeEach
    void setUp() {
        bound = ACME;
        creator = new AccountFirstAdminCreator(scope, accounts, roles);
        when(accounts.save(any(Account.class))).thenAnswer(invocation -> persisted(invocation.getArgument(0)));
        when(accounts.saveAndFlush(any(Account.class))).thenAnswer(invocation -> persisted(invocation.getArgument(0)));
    }

    private Account persisted(Account account) {
        ReflectionTestUtils.setField(account, "id", UUID.randomUUID());
        saved.set(account);
        return account;
    }

    static Stream<Arguments> mismatchedScopes() {
        return Stream.of(Arguments.of(null, ACME), Arguments.of(BETA, ACME), Arguments.of(ACME, null));
    }

    @ParameterizedTest(name = "bound={0}, requested={1}")
    @MethodSource("mismatchedScopes")
    @DisplayName("AC-010.3 throws and creates nothing when no Workspace, another one, or null id is given")
    void throwsWhenWorkspaceScopeDoesNotMatch_AC_010_3(UUID boundWorkspace, UUID requestedWorkspace) {
        bound = boundWorkspace;

        assertThatThrownBy(() -> creator.createFirstAdmin(requestedWorkspace, EMAIL))
                .isExactlyInstanceOf(IllegalStateException.class);

        verifyNoInteractions(accounts, roles);
    }

    static Stream<String> invalidEmails() {
        return Stream.of(
                null,
                "",
                "   ",
                "lan.tran",
                "lan@",
                "@company.example",
                "a".repeat(250) + "@x.io",
                "lan tran@company.example",
                "lan@company",
                "a@b@c.io");
    }

    @ParameterizedTest(name = "AC-010.4 refuses [{0}]")
    @MethodSource("invalidEmails")
    @DisplayName("AC-010.4 refuses a null, blank, invalid or over-long email on the field email")
    void refusesAnInvalidEmailOnTheEmailField_AC_010_4(String email) {
        assertThatThrownBy(() -> creator.createFirstAdmin(ACME, email))
                .isExactlyInstanceOf(BusinessRuleException.class)
                .satisfies(thrown -> {
                    BusinessRuleException refusal = (BusinessRuleException) thrown;
                    assertThat(refusal.getField()).isEqualTo("email");
                    if (email != null && !email.isBlank()) {
                        assertThat(refusal.getMessage()).doesNotContain(email.trim());
                        assertThat(refusal.getParams().toString()).doesNotContain(email.trim());
                    }
                });

        verifyNoInteractions(accounts, roles);
    }

    @Test
    @DisplayName("AC-010.5 refuses an email that already has an Account, compared in lower case")
    void refusesAnExistingEmailInLowerCase_AC_010_5() {
        when(accounts.findByEmail(LOWER))
                .thenReturn(Optional.of(new Account(LOWER, "Lan", AccountStatus.ACTIVE, Instant.now())));

        assertThatThrownBy(() -> creator.createFirstAdmin(ACME, EMAIL))
                .isExactlyInstanceOf(BusinessRuleException.class)
                .satisfies(thrown -> {
                    BusinessRuleException refusal = (BusinessRuleException) thrown;
                    assertThat(refusal.getField()).isEqualTo("email");
                    assertThat(refusal.getMessage().toLowerCase()).doesNotContain("company.example");
                    assertThat(refusal.getParams().toString().toLowerCase()).doesNotContain("company.example");
                });

        verify(accounts, never()).save(any());
        verify(accounts, never()).saveAndFlush(any());
        verifyNoInteractions(roles);
    }

    @Test
    @DisplayName("AC-010.5 turns a lost race on uq_app_user_email into MSG11 on email, without the email or the detail")
    void turnsALostRaceIntoTheDuplicateRefusal_AC_010_5() {
        when(accounts.findByEmail(LOWER)).thenReturn(Optional.empty());
        String detail = "could not execute statement; ERROR: duplicate key value violates unique constraint "
                + "\"uq_app_user_email\" Detail: Key (email)=(" + LOWER + ") already exists.";
        when(accounts.save(any(Account.class))).thenThrow(new DataIntegrityViolationException(detail));
        when(accounts.saveAndFlush(any(Account.class))).thenThrow(new DataIntegrityViolationException(detail));

        assertThatThrownBy(() -> creator.createFirstAdmin(ACME, EMAIL))
                .isExactlyInstanceOf(BusinessRuleException.class)
                .satisfies(thrown -> {
                    BusinessRuleException refusal = (BusinessRuleException) thrown;
                    assertThat(refusal.getField()).isEqualTo("email");
                    assertThat(refusal.getCode()).isEqualTo("MSG11");
                    assertThat(refusal.getMessage().toLowerCase()).doesNotContain("company.example");
                    assertThat(refusal.getParams().toString().toLowerCase()).doesNotContain("company.example");
                    assertThat(refusal.getCause()).isNull();
                });

        verifyNoInteractions(roles);
    }

    @Test
    @DisplayName(
            "AC-010.1 saves an Active Account with the lower-cased email and the Admin Role and returns only its id")
    void savesAnActiveAccountWithTheAdminRole_AC_010_1() {
        when(accounts.findByEmail(LOWER)).thenReturn(Optional.empty());

        UUID id = creator.createFirstAdmin(ACME, EMAIL);

        Account account = saved.get();
        assertThat(account).isNotNull();
        assertThat(account.getEmail()).isEqualTo(LOWER);
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.getFullName()).isEmpty();
        assertThat(account.getFirstSignInAt()).isNull();
        assertThat(account.getLastSignInAt()).isNull();
        assertThat(account.getKeycloakSub()).isNull();
        verify(roles, times(1)).insert(eq(account.getId()), eq(Role.ADMIN), any(Instant.class));
        assertThat(id).isEqualTo(account.getId());
    }

    static Stream<Arguments> invalidHasSignedInArgs() {
        UUID accountId = UUID.randomUUID();
        return Stream.of(
                Arguments.of(ACME, null, accountId, IllegalArgumentException.class),
                Arguments.of(ACME, ACME, null, IllegalArgumentException.class),
                Arguments.of(null, ACME, accountId, IllegalStateException.class),
                Arguments.of(BETA, ACME, accountId, IllegalStateException.class));
    }

    @ParameterizedTest(name = "bound={0}, workspace={1}, account={2}")
    @MethodSource("invalidHasSignedInArgs")
    void hasSignedInRejectsMissingIdsOrWrongScope(
            UUID boundWorkspace, UUID workspaceId, UUID accountId, Class<? extends Throwable> expectedType) {
        bound = boundWorkspace;

        assertThatThrownBy(() -> creator.hasSignedIn(workspaceId, accountId)).isExactlyInstanceOf(expectedType);

        verifyNoInteractions(accounts, roles);
    }

    static Stream<Arguments> foundAccounts() {
        Account never = new Account(LOWER, "", AccountStatus.ACTIVE, Instant.now());
        Account signedIn = new Account(LOWER, "", AccountStatus.ACTIVE, Instant.now());
        signedIn.recordSignIn(Instant.now());
        return Stream.of(
                Arguments.of(Optional.empty(), "IllegalStateException: no such Account in the Workspace"),
                Arguments.of(Optional.of(never), "false"),
                Arguments.of(Optional.of(signedIn), "true"));
    }

    @ParameterizedTest(name = "[{index}] {1}")
    @MethodSource("foundAccounts")
    void hasSignedInReflectsTheFirstSignInAndRefusesAMissingAccount(Optional<Account> found, String expected) {
        UUID accountId = UUID.randomUUID();
        when(accounts.findById(accountId)).thenReturn(found);

        assertThat(outcomeOfHasSignedIn(accountId)).isEqualTo(expected);
    }

    private String outcomeOfHasSignedIn(UUID accountId) {
        try {
            return String.valueOf(creator.hasSignedIn(ACME, accountId));
        } catch (RuntimeException e) {
            return e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }
}
