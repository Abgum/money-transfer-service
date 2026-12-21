package com.moneytransfer.account;

import java.math.BigDecimal;
import java.util.UUID;

public record AccountResponse(UUID id, String iban, String ownerName, String currency, BigDecimal balance,
                              AccountStatus status) {

    static AccountResponse from(Account account) {
        return new AccountResponse(account.getId(), account.getIban(), account.getOwner().getFullName(),
                account.getCurrency(), account.getBalance(), account.getStatus());
    }
}
