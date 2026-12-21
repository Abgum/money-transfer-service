package com.moneytransfer.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.moneytransfer.audit.AuditAction;
import com.moneytransfer.audit.AuditOutcome;
import com.moneytransfer.audit.AuditService;
import com.moneytransfer.common.error.BusinessException;
import com.moneytransfer.common.error.ErrorCode;
import com.moneytransfer.ledger.LedgerEntryRepository;
import com.moneytransfer.security.CurrentUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    private static final UUID ACCOUNT_ID = UUID.randomUUID();

    @Mock
    private AccountRepository accounts;
    @Mock
    private LedgerEntryRepository entries;
    @Mock
    private AuditService audit;
    @InjectMocks
    private AccountService service;

    @BeforeEach
    void accountOwnedByAyse() {
        Customer ayse = new Customer(UUID.randomUUID(), "ayse", "Ayşe Yılmaz", "+905550000001", "ayse@example.com");
        when(accounts.findWithOwnerById(any())).thenReturn(Optional.of(new Account(ACCOUNT_ID, ayse,
                "TR330006100519786457841326", "TRY", AccountStatus.ACTIVE, new BigDecimal("10.00"))));
    }

    @Test
    void ownerSeesAccount() {
        assertThat(service.get(user("ayse", CurrentUser.ROLE_CUSTOMER), ACCOUNT_ID).ownerName())
                .isEqualTo("Ayşe Yılmaz");
    }

    @Test
    void operationSeesEveryAccountAndAccessIsAudited() {
        CurrentUser operator = user("operator", CurrentUser.ROLE_OPERATION);

        assertThat(service.get(operator, ACCOUNT_ID).id()).isEqualTo(ACCOUNT_ID);
        verify(audit).record(operator, AuditAction.ACCOUNT_VIEW, AuditOutcome.SUCCESS, ACCOUNT_ID.toString(), null);
    }

    @Test
    void anotherCustomerGetsNotFoundAndAttemptIsAudited() {
        CurrentUser mehmet = user("mehmet", CurrentUser.ROLE_CUSTOMER);

        assertThatThrownBy(() -> service.get(mehmet, ACCOUNT_ID))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.ACCOUNT_NOT_FOUND));
        verify(audit).record(mehmet, AuditAction.ACCOUNT_VIEW, AuditOutcome.DENIED, ACCOUNT_ID.toString(), null);
    }

    private static CurrentUser user(String subject, String role) {
        return new CurrentUser(subject, Set.of(role));
    }
}
