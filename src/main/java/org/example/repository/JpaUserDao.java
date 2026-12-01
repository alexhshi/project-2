package org.example.repository;

import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.exception.DuplicateUsernameException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Adapts the existing UserDao contract to Spring Data and translates duplicate inserts for the API.
 */
@Repository
@Transactional(readOnly = true)
public class JpaUserDao implements UserDao {
    private final UserRepository users;

    public JpaUserDao(UserRepository users) {
        this.users = users;
    }

    /**
     * Flush here so uniqueness failures can be translated before returning. Flush does not commit;
     * the insert still belongs to Spring's surrounding transaction.
     */
    @Override
    @Transactional
    public UserEntity create(String username, String passwordHash, String firstName, String lastName,
                             String email, Role role) {
        try {
            return users.saveAndFlush(new UserEntity(0, normalize(username), passwordHash,
                    firstName, lastName, email, role));
        } catch (DataIntegrityViolationException exception) {
            // Also handle two registrations that pass the service's initial lookup concurrently.
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                // SQLSTATE 23505 identifies a uniqueness violation; the user table has a unique username.
                if (cause instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
                    throw new DuplicateUsernameException();
                }
            }
            throw exception;
        }
    }

    @Override
    public Optional<UserEntity> findByUsername(String username) {
        return users.findByUsername(normalize(username));
    }

    @Override
    public Optional<UserEntity> findById(long id) {
        return users.findById(id);
    }

    @Override
    public List<UserEntity> findCustomers() {
        return users.findAllByRoleOrderByIdAsc(Role.CUSTOMER);
    }

    private String normalize(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }
}
