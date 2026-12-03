package org.example.entity;

/** Closed accounts remain available for historical reads but cannot transact or be reopened. */
public enum AccountStatus {
    PENDING,
    APPROVED,
    DENIED,
    CLOSED
}
