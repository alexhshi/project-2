package org.example.controller.dto;

import org.example.entity.Role;
import org.example.entity.UserEntity;

/**
 * Excludes credentials and account relationships so responses cannot expose hashes or JPA entity graphs.
 */
public record UserResponse(long id, String username, String firstName, String lastName, String email, Role role) {
    public static UserResponse from(UserEntity user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getFirstName(), user.getLastName(),
                user.getEmail(), user.getRole());
    }
}
