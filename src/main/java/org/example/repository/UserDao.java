package org.example.repository;

import org.example.entity.Role;
import org.example.entity.UserEntity;

import java.util.List;
import java.util.Optional;

/** Defines user creation and lookup operations shared by authentication and banking services. */
public interface UserDao {
    UserEntity create(String username, String passwordHash, String firstName, String lastName,
                String email, Role role);

    Optional<UserEntity> findByUsername(String username);

    Optional<UserEntity> findById(long id);

    List<UserEntity> findCustomers();
}
