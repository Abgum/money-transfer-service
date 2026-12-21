package com.moneytransfer.notification;

public enum NotificationStatus {
    /** Waiting to be sent or retried */
    PENDING,
    SENT,
    /** Attempts used up; an operations user can restart it */
    FAILED
}
