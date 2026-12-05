package com.tally.domain;

public enum AccountType {
    /** Customer-owned account; balance may never go negative. */
    CUSTOMER,
    /**
     * System settlement account, one per currency. It is the counterparty for money entering or leaving
     * the ledger, so its balance is the negative of all customer money and the ledger always sums to zero.
     */
    TREASURY
}
