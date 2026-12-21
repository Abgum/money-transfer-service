package com.moneytransfer.transfer;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.moneytransfer.account.Account;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

@Entity
@Immutable
@Table(name = "transfers")
public class Transfer implements Persistable<UUID> {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "transfer_type", nullable = false)
    private TransferType type;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "from_account_id", nullable = false)
    private Account fromAccount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "to_account_id", nullable = false)
    private Account toAccount;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(nullable = false)
    private String currency;

    private String description;

    @Column(name = "initiated_by", nullable = false)
    private String initiatedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    // We generate the id ourselves. Without this flag Spring Data assumes the record may already exist
    // and issues a needless SELECT before the INSERT (merge instead of persist).
    @Transient
    private boolean isNew = true;

    protected Transfer() {
    }

    public Transfer(UUID id, Account fromAccount, Account toAccount, BigDecimal amount, String description,
                    String initiatedBy) {
        this.id = id;
        this.type = TransferType.TRANSFER;
        this.fromAccount = fromAccount;
        this.toAccount = toAccount;
        this.amount = amount;
        this.currency = fromAccount.getCurrency();
        this.description = description;
        this.initiatedBy = initiatedBy;
        // PostgreSQL stores microseconds. Without truncating, the replayed response would show a different time.
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        isNew = false;
    }

    public boolean involves(String subject) {
        return fromAccount.isOwnedBy(subject) || toAccount.isOwnedBy(subject);
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    public TransferType getType() {
        return type;
    }

    public Account getFromAccount() {
        return fromAccount;
    }

    public Account getToAccount() {
        return toAccount;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public String getDescription() {
        return description;
    }

    public String getInitiatedBy() {
        return initiatedBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
