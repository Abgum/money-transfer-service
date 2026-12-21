package com.moneytransfer.notification;

import com.moneytransfer.transfer.TransferCompletedEvent;

public enum NotificationKind {

    MONEY_SENT("A transfer of %s %s was made from your account."),
    MONEY_RECEIVED("You received a transfer of %s %s.");

    private final String template;

    NotificationKind(String template) {
        this.template = template;
    }

    String text(TransferCompletedEvent event) {
        return template.formatted(event.amount().toPlainString(), event.currency());
    }
}
