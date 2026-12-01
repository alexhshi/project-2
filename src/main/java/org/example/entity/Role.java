package org.example.entity;

/**
 * Declaring ADMIN here does not automatically grant permissions; services must apply their own rules.
 */
public enum Role {
    CUSTOMER,
    EMPLOYEE,
    ADMIN;

    public boolean isStaff() {
        return this == EMPLOYEE || this == ADMIN;
    }
}
