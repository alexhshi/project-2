package org.example.entity;

/** A bank_users record shared by the Controller, Service, and Repository layers. */
public final class UserEntity {
    private final long id;
    private final String username;
    private final String passwordHash;
    private final String firstName;
    private final String lastName;
    private final String email;
    private final Role role;

    public UserEntity(long id, String username, String passwordHash, String firstName,
                String lastName, String email, Role role) {
        this.id = id;
        this.username = username;
        this.passwordHash = passwordHash;
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.role = role;
    }

    public long getId() { return id; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public String getEmail() { return email; }
    public Role getRole() { return role; }
}
