package org.example.entity;

/** Defines the customer, employee, and admin roles used to check banking permissions. */
public enum Role {
    CUSTOMER,
    EMPLOYEE,
    ADMIN;

    /** Shared with the account migration: admins inherit employee visibility. */
    public boolean isStaff() {
        return this == EMPLOYEE || this == ADMIN;
    }
}
