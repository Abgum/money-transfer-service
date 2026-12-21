package com.moneytransfer.audit;

public enum AuditAction {
    TRANSFER_CREATE,
    TRANSFER_REPLAY,
    TRANSFER_VIEW,
    ACCOUNT_LIST,
    ACCOUNT_VIEW,
    ACCOUNT_ENTRIES_VIEW,
    NOTIFICATION_RETRY,
    ENDPOINT_ACCESS
}
