package org.example.repository;

import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data user persistence; services own validation, username normalization, and permissions.
 */
public interface UserRepository extends JpaRepository<UserEntity, Long> {
    /** Exact lookup; callers normalize the username first to match the database's stored format. */
    Optional<UserEntity> findByUsername(String username);

    List<UserEntity> findAllByRoleOrderByIdAsc(Role role);
}
