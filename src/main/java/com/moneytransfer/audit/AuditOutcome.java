package com.moneytransfer.audit;

public enum AuditOutcome {
    SUCCESS,
    /** Refused by a business rule, such as insufficient funds */
    REJECTED,
    /** Tried to reach something they are not allowed to */
    DENIED
}
