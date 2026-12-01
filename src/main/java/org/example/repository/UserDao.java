package org.example.repository;

import org.example.entity.Role;
import org.example.entity.UserEntity;

import java.util.List;
import java.util.Optional;

/**
 * Preserves the service persistence contract while JpaUserDao delegates to Spring Data.
 * Services can mock this interface without depending on JPA repository details.
 */
public interface UserDao {
    /** Saves an already-hashed password and a service-selected role; hashing is the caller's responsibility. */
    UserEntity create(String username, String passwordHash, String firstName, String lastName,
                String email, Role role);

    Optional<UserEntity> findByUsername(String username);

    Optional<UserEntity> findById(long id);

    /** Returns every CUSTOMER ordered by ID, excluding EMPLOYEE and ADMIN users. */
    List<UserEntity> findCustomers();
}
