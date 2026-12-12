package com.cuzdan.group.entity;

/** Borç kapatma durumu. Bakiyeye yalnızca CONFIRMED etki eder; onaylayan / reddeden alacaklıdır. */
public enum SettlementStatus {
    PENDING,
    CONFIRMED,
    REJECTED
}
