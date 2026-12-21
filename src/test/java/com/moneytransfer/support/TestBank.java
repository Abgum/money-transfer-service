package com.moneytransfer.support;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.boot.test.context.TestComponent;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/** Every test opens its own customers and accounts; tests never touch each other's data and no table is cleaned. */
@TestComponent
public class TestBank {

    private static final UUID SYSTEM_ACCOUNT = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final JdbcClient jdbc;

    TestBank(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record TestAccount(UUID id, String iban, String subject, UUID customerId) {
        public String token() {
            return TestTokens.customer(subject);
        }
    }

    /** A new customer and account. The opening balance is a double-entry record too. */
    @Transactional
    public TestAccount open(String balance) {
        UUID customerId = UUID.randomUUID();
        String subject = UUID.randomUUID().toString();
        String phone = "+90555" + ThreadLocalRandom.current().nextInt(1_000_000, 10_000_000);
        jdbc.sql("INSERT INTO customers (id, subject, full_name, phone, email) VALUES (?, ?, ?, ?, ?)")
                .params(customerId, subject, "Test Customer", phone, "test@example.com").update();
        return openFor(customerId, subject, balance);
    }

    @Transactional
    public TestAccount openFor(UUID customerId, String subject, String balance) {
        TestAccount account = new TestAccount(UUID.randomUUID(), randomIban(), subject, customerId);
        jdbc.sql("""
                        INSERT INTO accounts (id, account_type, customer_id, iban, currency, status)
                        VALUES (?, 'CUSTOMER', ?, ?, 'TRY', 'ACTIVE')
                        """)
                .params(account.id(), customerId, account.iban()).update();

        BigDecimal amount = new BigDecimal(balance);
        if (amount.signum() > 0) {
            UUID transferId = UUID.randomUUID();
            jdbc.sql("""
                            INSERT INTO transfers (id, transfer_type, from_account_id, to_account_id, amount, currency,
                                                   initiated_by, created_at)
                            VALUES (?, 'OPENING_DEPOSIT', ?, ?, ?, 'TRY', 'test', now())
                            """)
                    .params(transferId, SYSTEM_ACCOUNT, account.id(), amount).update();
            post(transferId, SYSTEM_ACCOUNT, "DEBIT", amount, amount.negate());
            post(transferId, account.id(), "CREDIT", amount, amount);
        }
        return account;
    }

    private void post(UUID transferId, UUID accountId, String direction, BigDecimal amount, BigDecimal change) {
        jdbc.sql("""
                        WITH updated AS (
                            UPDATE accounts SET balance = balance + :change WHERE id = :account RETURNING balance)
                        INSERT INTO ledger_entries (transfer_id, account_id, direction, amount, balance_after, created_at)
                        SELECT :transfer, :account, :direction, :amount, balance, now() FROM updated
                        """)
                .param("change", change).param("account", accountId).param("transfer", transferId)
                .param("direction", direction).param("amount", amount).update();
    }

    public void setStatus(TestAccount account, String status) {
        jdbc.sql("UPDATE accounts SET status = ? WHERE id = ?").params(status, account.id()).update();
    }

    public BigDecimal balance(TestAccount account) {
        return jdbc.sql("SELECT balance FROM accounts WHERE id = ?").param(account.id())
                .query(BigDecimal.class).single();
    }

    /** The balance recalculated from the ledger. */
    public BigDecimal ledgerBalance(TestAccount account) {
        return jdbc.sql("""
                        SELECT COALESCE(SUM(CASE direction WHEN 'CREDIT' THEN amount ELSE -amount END), 0)
                        FROM ledger_entries WHERE account_id = ?
                        """)
                .param(account.id()).query(BigDecimal.class).single();
    }

    public long transfersFrom(TestAccount account) {
        return jdbc.sql("SELECT count(*) FROM transfers WHERE from_account_id = ?").param(account.id())
                .query(Long.class).single();
    }

    public static String randomIban() {
        StringBuilder bban = new StringBuilder("999990");
        for (int i = 0; i < 16; i++) {
            bban.append(ThreadLocalRandom.current().nextInt(10));
        }
        // "TR00" becomes 292700 as a number; check digits = 98 - (number mod 97)
        int check = 98 - new BigInteger(bban + "292700").mod(BigInteger.valueOf(97)).intValue();
        return "TR%02d%s".formatted(check, bban);
    }
}
