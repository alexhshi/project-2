package org.example.controller;

import org.example.controller.dto.CreateUserRequest;
import org.example.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserControllerExceptionTest {
    @Test
    void persistenceFailureIsHandledLocallyWithoutExposingDatabaseDetails() throws Exception {
        UserService users = mock(UserService.class);
        when(users.registerCustomer(any(CreateUserRequest.class)))
                .thenThrow(new DataAccessResourceFailureException("Database unavailable: password=database-secret"));

        // No controller advice is installed: the controller must handle this failure itself.
        MockMvc mvc = MockMvcBuilders.standaloneSetup(
                new UserController(users, mock(BasicAuthentication.class))).build();

        mvc.perform(post("/api/v1/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"customer", "password":"test-password", "firstName":"Test",
                                 "lastName":"Customer", "email":"customer@example.com"}
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("The request could not be completed."))
                .andExpect(content().string(not(containsString("database-secret"))))
                .andExpect(content().string(not(containsString("Database unavailable"))));
    }
}
