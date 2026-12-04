package org.example.controller.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Used by UserController.registerCustomer() for POST /api/v1/customers and
 * UserController.registerEmployee() for POST /api/v1/employees. These methods validate the fields
 * and pass this object to UserService.registerCustomer() or UserService.registerEmployee().

 *
 * There is no role field because the application chooses the role: public registration creates
 * a CUSTOMER, while the admin-only employee endpoint creates an EMPLOYEE. Request data cannot
 * grant ADMIN. The password is hashed by AuthService before it is stored in the database.
 * This request DTO is not returned to the caller;
 * without the password or password hash. Never log this DTO's password.
 */
public class CreateUserRequest {
    @NotBlank(message = "Username is required.")
    private String username;

    @NotBlank(message = "Password is required.")
    @Size(min = 8, max = 128, message = "Password must contain 8-128 characters.")
    private String password;

    @NotBlank(message = "First name is required.")
    private String firstName;

    @NotBlank(message = "Last name is required.")
    private String lastName;

    @NotBlank(message = "Email is required.")
    private String email;

    public CreateUserRequest() {
    }

    public CreateUserRequest(String username, String password, String firstName, String lastName, String email) {
        this.username = username;
        this.password = password;
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
    }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; }
    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
}
