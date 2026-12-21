package com.moneytransfer.account;

import java.math.BigDecimal;
import java.util.UUID;

import com.moneytransfer.common.error.BusinessException;
import com.moneytransfer.common.error.ErrorCode;
import com.moneytransfer.ledger.EntryDirection;
import com.moneytransfer.ledger.LedgerEntry;
import com.moneytransfer.transfer.Transfer;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * There is deliberately no balance setter. The balance only changes through {@link #debit} and {@link #credit},
 * and both return the matching ledger entry: a balance cannot change without a ledger record.
 */
@Entity
@Table(name = "accounts")
public class Account {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false, updatable = false)
    private AccountType type;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", updatable = false)
    private Customer owner;

    @Column(updatable = false)
    private String iban;

    @Column(nullable = false, updatable = false)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AccountStatus status;

    @Column(nullable = false)
    private BigDecimal balance;

    protected Account() {
    }

    public Account(UUID id, Customer owner, String iban, String currency, AccountStatus status, BigDecimal balance) {
        this.id = id;
        this.type = AccountType.CUSTOMER;
        this.owner = owner;
        this.iban = iban;
        this.currency = currency;
        this.status = status;
        this.balance = balance;
    }

    /** Debit entry: money leaves the account. */
    public LedgerEntry debit(Transfer transfer) {
        if (type == AccountType.CUSTOMER && balance.compareTo(transfer.getAmount()) < 0) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_FUNDS, "Insufficient funds.");
        }
        balance = balance.subtract(transfer.getAmount());
        return new LedgerEntry(transfer, this, EntryDirection.DEBIT, balance);
    }

    /** Credit entry: money enters the account. */
    public LedgerEntry credit(Transfer transfer) {
        balance = balance.add(transfer.getAmount());
        return new LedgerEntry(transfer, this, EntryDirection.CREDIT, balance);
    }

    public boolean isOwnedBy(String subject) {
        return owner != null && owner.getSubject().equals(subject);
    }

    public boolean isActive() {
        return status == AccountStatus.ACTIVE;
    }

    public UUID getId() {
        return id;
    }

    public AccountType getType() {
        return type;
    }

    public Customer getOwner() {
        return owner;
    }

    public String getIban() {
        return iban;
    }

    public String getCurrency() {
        return currency;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public BigDecimal getBalance() {
        return balance;
    }
}
