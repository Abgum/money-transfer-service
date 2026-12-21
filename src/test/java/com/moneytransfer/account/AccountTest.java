package com.moneytransfer.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;

import com.moneytransfer.common.error.BusinessException;
import com.moneytransfer.common.error.ErrorCode;
import com.moneytransfer.ledger.EntryDirection;
import com.moneytransfer.ledger.LedgerEntry;
import com.moneytransfer.transfer.Transfer;
import org.junit.jupiter.api.Test;

class AccountTest {

    private final Account from = account("100.00");
    private final Account to = account("20.00");

    @Test
    void debitAndCreditProduceBalancedEntries() {
        Transfer transfer = transfer("30.00");

        LedgerEntry debit = from.debit(transfer);
        LedgerEntry credit = to.credit(transfer);

        assertThat(debit.getDirection()).isEqualTo(EntryDirection.DEBIT);
        assertThat(credit.getDirection()).isEqualTo(EntryDirection.CREDIT);
        assertThat(debit.getAmount()).isEqualByComparingTo(credit.getAmount());
        assertThat(debit.getBalanceAfter()).isEqualByComparingTo("70.00").isEqualTo(from.getBalance());
        assertThat(credit.getBalanceAfter()).isEqualByComparingTo("50.00").isEqualTo(to.getBalance());
    }

    @Test
    void wholeBalanceCanBeSent() {
        from.debit(transfer("100.00"));

        assertThat(from.getBalance()).isEqualByComparingTo("0");
    }

    @Test
    void debitAboveBalanceIsRejectedAndBalanceStaysSame() {
        Transfer transfer = transfer("100.01");

        assertThatThrownBy(() -> from.debit(transfer))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.INSUFFICIENT_FUNDS));
        assertThat(from.getBalance()).isEqualByComparingTo("100.00");
    }

    private Transfer transfer(String amount) {
        return new Transfer(UUID.randomUUID(), from, to, new BigDecimal(amount), null, "subject");
    }

    private static Account account(String balance) {
        Customer owner = new Customer(UUID.randomUUID(), "subject", "Test User", "+905550000000", "t@example.com");
        return new Account(UUID.randomUUID(), owner, "TR330006100519786457841326", "TRY",
                AccountStatus.ACTIVE, new BigDecimal(balance));
    }
}
