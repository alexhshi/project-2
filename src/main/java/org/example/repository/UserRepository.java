package org.example.repository;

import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Uses Spring Data JPA to save users and find them by ID, username, or customer role. */
public interface UserRepository extends JpaRepository<UserEntity, Long> {
    Optional<UserEntity> findByUsername(String username);

    List<UserEntity> findAllByRoleOrderByIdAsc(Role role);
}
