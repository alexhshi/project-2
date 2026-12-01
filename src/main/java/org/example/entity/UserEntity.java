package org.example.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * JPA uses field access, so public setters are unnecessary. Controllers return UserResponse DTOs;
 * JsonIgnore is an additional safeguard against accidental hash serialization.
 */
@Entity
@Table(name = "bank_users")
public class UserEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String username;

    // Keeps the password hash out of JSON if this entity is serialized, even accidentally.
    @JsonIgnore
    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    @Column(nullable = false, length = 254)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    /** Required by JPA when loading rows. */
    protected UserEntity() {
    }

    public UserEntity(long id, String username, String passwordHash, String firstName,
                String lastName, String email, Role role) {
        // Keep an existing positive ID; otherwise use null for a new user so JPA can generate its ID.
        this.id = id > 0 ? id : null;
        this.username = username;
        this.passwordHash = passwordHash;
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.role = role;
    }

    // Return 0 for an unsaved user so existing callers can use primitive long without unboxing null.
    public long getId() { return id == null ? 0 : id; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public String getEmail() { return email; }
    public Role getRole() { return role; }
}
