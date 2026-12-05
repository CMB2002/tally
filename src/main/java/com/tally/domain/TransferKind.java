package com.tally.domain;

public enum TransferKind {
    /** Customer to customer. */
    TRANSFER,
    /** Treasury to customer: money entering the ledger. */
    DEPOSIT,
    /** Customer to treasury: money leaving the ledger. */
    WITHDRAWAL
}
