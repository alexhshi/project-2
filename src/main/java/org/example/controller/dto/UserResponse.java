package org.example.controller.dto;

import org.example.entity.Role;
import org.example.entity.UserEntity;

/**
 * Excludes credentials and account relationships so responses cannot expose hashes or JPA entity graphs.
 *
 * A record is a Java data carrier. Java generates a constructor for the listed values and public
 * accessors named after them: id(), username(), firstName(), lastName(), email(), and role().
 * For example, response.username() replaces the usual response.getUsername().
 *
 * Java also generates private final fields, equals(), hashCode(), and toString(). There are no
 * setters because the stored values cannot be reassigned after construction. To represent different
 * values, create a new UserResponse. This makes it a fixed snapshot of the user's response data.
 * Spring's JSON converter supports records, so it can write these values to JSON without getX() methods.
 */
public record UserResponse(long id, String username, String firstName, String lastName, String email, Role role) {
    /** Copies the allowed entity fields into a response; this does not modify the entity. */
    public static UserResponse from(UserEntity user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getFirstName(), user.getLastName(),
                user.getEmail(), user.getRole());
    }
}
