package com.moneytransfer.account;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.moneytransfer.common.privacy.PiiMasker;
import com.moneytransfer.ledger.EntryDirection;
import com.moneytransfer.ledger.LedgerEntry;

/** The counterparty IBAN is masked: a customer must not see the full IBAN of whoever paid them. */
public record LedgerEntryResponse(Long id, UUID transferId, EntryDirection direction, BigDecimal amount,
                                  BigDecimal balanceAfter, String counterpartyIban, String description,
                                  Instant createdAt) {

    static LedgerEntryResponse from(LedgerEntry entry) {
        return new LedgerEntryResponse(entry.getId(), entry.getTransfer().getId(), entry.getDirection(),
                entry.getAmount(), entry.getBalanceAfter(), PiiMasker.mask(entry.getCounterparty().getIban()),
                entry.getTransfer().getDescription(), entry.getCreatedAt());
    }
}
