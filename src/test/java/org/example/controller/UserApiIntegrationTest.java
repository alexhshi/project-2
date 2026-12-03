package org.example.controller;

import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.exception.ValidationException;
import org.example.repository.UserRepository;
import org.example.service.AuthService;
import org.example.util.PasswordHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.web.servlet.MockMvc;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Runs real controllers, services, password verification and JPA, without connecting to RDS. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:user_api;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:db/schema.sql",
        "bank.bootstrap.enabled=false"
})
@AutoConfigureMockMvc
class UserApiIntegrationTest {
    private static final String PASSWORD = "test-password:with-colon";
    private static final String BODY = """
            {"username":" Alice_1 ","password":"good-password1","firstName":" Alice ",
             "lastName":" Baker ","email":" alice@example.com "}
            """;

    @Autowired private MockMvc mvc;
    @Autowired private UserRepository repository;
    @Autowired private PasswordHasher passwords;
    @Autowired private AuthService auth;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DataSource dataSource;
    private UserEntity employee;
    private UserEntity admin;
    private UserEntity customer;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        String hash = passwords.hash(PASSWORD);
        employee = createUser("staff", hash, "Emma", "Staff", "staff@example.com", Role.EMPLOYEE);
        admin = createUser("admin", hash, "Ada", "Admin", "admin@example.com", Role.ADMIN);
        customer = createUser("customer", hash, "Chris", "Customer", "customer@example.com", Role.CUSTOMER);
    }

    private UserEntity createUser(String username, String hash, String firstName, String lastName,
                                  String email, Role role) {
        return repository.saveAndFlush(new UserEntity(0, username.trim().toLowerCase(Locale.ROOT), hash,
                firstName, lastName, email, role));
    }

    @Test
    void masterBootstrapPersistsAnAdminAndRepeatedRunsPreserveItsPassword() throws Exception {
        UserEntity master = auth.ensureMasterAdmin(" MASTER.EMPLOYEE ", PASSWORD);
        assertEquals(Role.ADMIN, repository.findById(master.getId()).orElseThrow().getRole());
        assertNotEquals(PASSWORD, master.getPasswordHash());
        assertTrue(passwords.verify(PASSWORD, master.getPasswordHash()));

        UserEntity repeated = auth.ensureMasterAdmin("master.employee", PASSWORD);
        assertEquals(master.getId(), repeated.getId());
        assertEquals(master.getPasswordHash(), repeated.getPasswordHash());
        assertEquals(4, repository.count());
        assertThrows(ValidationException.class,
                () -> auth.ensureMasterAdmin("master.employee", "incorrect-password"));
        assertEquals(master.getPasswordHash(), repository.findById(master.getId()).orElseThrow().getPasswordHash());

        mvc.perform(get("/api/v1/customers")
                        .header(HttpHeaders.AUTHORIZATION, basic(master.getUsername(), PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void simultaneousMasterBootstrapCallsResolveToOnePersistedAdmin() throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        var ready = new CyclicBarrier(2);
        Callable<UserEntity> bootstrap = () -> {
            ready.await(10, TimeUnit.SECONDS);
            return auth.ensureMasterAdmin("parallel.admin", PASSWORD);
        };
        try {
            var first = executor.submit(bootstrap);
            var second = executor.submit(bootstrap);
            UserEntity one = first.get(20, TimeUnit.SECONDS);
            UserEntity two = second.get(20, TimeUnit.SECONDS);
            assertEquals(one.getId(), two.getId());
            assertEquals(Role.ADMIN, one.getRole());
            assertEquals(Role.ADMIN, two.getRole());
            assertEquals(4, repository.count());
            assertTrue(passwords.verify(PASSWORD, repository.findByUsername("parallel.admin")
                    .orElseThrow().getPasswordHash()));
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void masterBootstrapDoesNotPromoteExistingEmployeesOrCustomers() {
        for (UserEntity existing : new UserEntity[]{employee, customer}) {
            assertThrows(ValidationException.class,
                    () -> auth.ensureMasterAdmin(existing.getUsername(), PASSWORD));
            UserEntity unchanged = repository.findById(existing.getId()).orElseThrow();
            assertEquals(existing.getRole(), unchanged.getRole());
            assertEquals(existing.getPasswordHash(), unchanged.getPasswordHash());
        }
        assertEquals(3, repository.count());
    }

    @Test
    void registrationPersistsNormalizedCustomerAndNeverReturnsCredentials() throws Exception {
        mvc.perform(post("/api/v1/customers").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", greaterThan(0)))
                .andExpect(jsonPath("$.username").value("alice_1"))
                .andExpect(jsonPath("$.firstName").value("Alice"))
                .andExpect(jsonPath("$.lastName").value("Baker"))
                .andExpect(jsonPath("$.email").value("alice@example.com"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.accounts").doesNotExist());

        UserEntity saved = repository.findByUsername("alice_1").orElseThrow();
        assertNotEquals("good-password1", saved.getPasswordHash());
        assertTrue(passwords.verify("good-password1", saved.getPasswordHash()));
        assertEquals(Role.CUSTOMER, repository.findById(saved.getId()).orElseThrow().getRole());
    }

    @Test
    void publicRegistrationCannotChooseAnAdminRole() throws Exception {
        mvc.perform(post("/api/v1/customers").contentType(MediaType.APPLICATION_JSON)
                        .content(BODY.replace("\"username\"", "\"role\":\"ADMIN\",\"username\"")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
        assertEquals(Role.CUSTOMER, repository.findByUsername("alice_1").orElseThrow().getRole());
    }

    @Test
    void duplicateRegistrationReturnsConflictWithoutChangingTheExistingUser() throws Exception {
        mvc.perform(post("/api/v1/customers").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/customers").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("That username is already registered."));
        assertEquals(4, repository.count());
    }

    @Test
    void duplicateConstraintFailureRollsBackAndLeavesTheApplicationUsable() throws Exception {
        assertThrows(DataIntegrityViolationException.class,
                () -> createUser(" STAFF ", "another-hash", "X", "Y", "x@example.com", Role.CUSTOMER));
        assertEquals(Role.EMPLOYEE, repository.findByUsername("staff").orElseThrow().getRole());
        mvc.perform(get("/api/v1/customers").header(HttpHeaders.AUTHORIZATION, basic("staff", PASSWORD)))
                .andExpect(status().isOk());
    }

    @Test
    void invalidOrMalformedRegistrationReturnsBadRequestWithoutWriting() throws Exception {
        for (String body : new String[]{"{}", "{", "null", "[]", BODY.replace("good-password1", "short"),
                BODY.replace("alice@example.com", "invalid"), BODY.replace("Alice_1", "ab"),
                BODY.replace(" Alice ", " ")}) {
            mvc.perform(post("/api/v1/customers").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().string(not(containsString("good-password1"))));
        }
        assertEquals(3, repository.count());
    }

    @Test
    void employeesAndAdminsSeeOnlyCustomerPersonalInformation() throws Exception {
        for (String username : new String[]{employee.getUsername(), admin.getUsername()}) {
            mvc.perform(get("/api/v1/customers").header(HttpHeaders.AUTHORIZATION, basic(username, PASSWORD)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].id").value(customer.getId()))
                    .andExpect(jsonPath("$[0].role").value("CUSTOMER"))
                    .andExpect(jsonPath("$[0].passwordHash").doesNotExist())
                    .andExpect(content().string(not(containsString("pbkdf2"))));
            mvc.perform(get("/api/v1/customers/{id}", customer.getId())
                            .header(HttpHeaders.AUTHORIZATION, basic(username, PASSWORD)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.email").value("customer@example.com"))
                    .andExpect(jsonPath("$.passwordHash").doesNotExist());
        }
    }

    @Test
    void customersCannotReadTheListOrIndividualPersonalInformation() throws Exception {
        for (String path : new String[]{"/api/v1/customers", "/api/v1/customers/" + customer.getId()}) {
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, basic("customer", PASSWORD)))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void missingOrInvalidCredentialsReturnUnauthorizedAndChallenge() throws Exception {
        mvc.perform(get("/api/v1/customers"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("Basic")));
        for (String authorization : new String[]{"Bearer fake", "Basic !!!", "Basic ", "Basic " + "a".repeat(1025),
                "Basic " + Base64.getEncoder().encodeToString("no-colon".getBytes(StandardCharsets.UTF_8)),
                basic("unknown", PASSWORD), basic("staff", "wrong"), basic("staff", "")}) {
            mvc.perform(get("/api/v1/customers").header(HttpHeaders.AUTHORIZATION, authorization))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.detail").value("Valid banking user credentials are required."));
        }
    }

    @Test
    void usernamesAreNormalizedDuringHttpAuthentication() throws Exception {
        mvc.perform(get("/api/v1/customers").header(HttpHeaders.AUTHORIZATION, basic(" STAFF ", PASSWORD)))
                .andExpect(status().isOk());
    }

    @Test
    void missingCustomersAndStaffIdsAreNotExposedAsCustomerDetails() throws Exception {
        for (long id : new long[]{Long.MAX_VALUE, employee.getId(), admin.getId()}) {
            mvc.perform(get("/api/v1/customers/{id}", id)
                            .header(HttpHeaders.AUTHORIZATION, basic("staff", PASSWORD)))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void invalidCustomerIdsReturnBadRequest() throws Exception {
        for (String id : new String[]{"0", "-1", "abc", "99999999999999999999999"}) {
            mvc.perform(get("/api/v1/customers/" + id).header(HttpHeaders.AUTHORIZATION, basic("staff", PASSWORD)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void emptyCustomerListIsAnEmptyJsonArray() throws Exception {
        repository.deleteById(customer.getId());
        mvc.perform(get("/api/v1/customers").header(HttpHeaders.AUTHORIZATION, basic("staff", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void unsupportedHttpMethodsRetainTheNativeMethodNotAllowedStatus() throws Exception {
        mvc.perform(delete("/api/v1/customers/{id}", customer.getId())
                        .header(HttpHeaders.AUTHORIZATION, basic("staff", PASSWORD)))
                .andExpect(status().isMethodNotAllowed());
        assertTrue(repository.findById(customer.getId()).isPresent());
    }

    private String basic(String username, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void adminCanRegisterAnEmployeeButCannotGrantAdminThroughTheRequest() throws Exception {
        String body = """
                {"username":" New.Staff ","password":"new-staff-password","firstName":" New ",
                 "lastName":" Staff ","email":" new.staff@example.com ","role":"ADMIN"}
                """;
        mvc.perform(post("/api/v1/employees").contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(HttpHeaders.AUTHORIZATION, basic("admin", PASSWORD)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("new.staff"))
                .andExpect(jsonPath("$.firstName").value("New"))
                .andExpect(jsonPath("$.role").value("EMPLOYEE"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(content().string(not(containsString("new-staff-password"))));

        UserEntity saved = repository.findByUsername("new.staff").orElseThrow();
        assertEquals(Role.EMPLOYEE, saved.getRole());
        assertTrue(passwords.verify("new-staff-password", saved.getPasswordHash()));
        assertNotEquals("new-staff-password", saved.getPasswordHash());
        mvc.perform(get("/api/v1/customers")
                        .header(HttpHeaders.AUTHORIZATION, basic("new.staff", "new-staff-password")))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void employeesAndCustomersCannotProvisionEmployees() throws Exception {
        for (String username : new String[]{"staff", "customer"}) {
            mvc.perform(post("/api/v1/employees").contentType(MediaType.APPLICATION_JSON).content(BODY)
                            .header(HttpHeaders.AUTHORIZATION, basic(username, PASSWORD)))
                    .andExpect(status().isForbidden());
        }
        assertEquals(3, repository.count());
    }

    @Test
    void employeeRegistrationRequiresValidAdminCredentials() throws Exception {
        mvc.perform(post("/api/v1/employees").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("Basic")));
        mvc.perform(post("/api/v1/employees").contentType(MediaType.APPLICATION_JSON).content(BODY)
                        .header(HttpHeaders.AUTHORIZATION, basic("admin", "wrong-password")))
                .andExpect(status().isUnauthorized());
        assertEquals(3, repository.count());
    }

    @Test
    void employeeRegistrationRejectsInvalidOrMalformedRequests() throws Exception {
        for (String body : new String[]{"{", "{}", BODY.replace("good-password1", "short"),
                BODY.replace("alice@example.com", "invalid")}) {
            mvc.perform(post("/api/v1/employees").contentType(MediaType.APPLICATION_JSON).content(body)
                            .header(HttpHeaders.AUTHORIZATION, basic("admin", PASSWORD)))
                    .andExpect(status().isBadRequest());
        }
        assertEquals(3, repository.count());
    }

    @Test
    void employeeRegistrationCannotOverwriteAnExistingCustomerOrStaffAccount() throws Exception {
        for (String username : new String[]{"staff", "customer", "admin"}) {
            mvc.perform(post("/api/v1/employees").contentType(MediaType.APPLICATION_JSON)
                            .content(BODY.replace(" Alice_1 ", username))
                            .header(HttpHeaders.AUTHORIZATION, basic("admin", PASSWORD)))
                    .andExpect(status().isConflict());
        }
        assertEquals(Role.CUSTOMER, repository.findById(customer.getId()).orElseThrow().getRole());
        assertEquals(Role.EMPLOYEE, repository.findById(employee.getId()).orElseThrow().getRole());
        assertEquals(3, repository.count());
    }

    @Test
    void schemaMigrationPreservesExistingUsersAndAllowsAdmin() {
        repository.deleteById(admin.getId());
        jdbc.execute("ALTER TABLE bank_users DROP CONSTRAINT bank_users_role_valid");
        jdbc.execute("ALTER TABLE bank_users ADD CONSTRAINT bank_users_role_valid CHECK (role IN ('CUSTOMER', 'EMPLOYEE'))");
        new ResourceDatabasePopulator(new ClassPathResource("db/migrations/001_add_admin_role.sql")).execute(dataSource);
        new ResourceDatabasePopulator(new ClassPathResource("db/migrations/001_add_admin_role.sql")).execute(dataSource);

        assertTrue(repository.findById(customer.getId()).isPresent());
        UserEntity saved = createUser("new.admin", passwords.hash(PASSWORD), "New", "Admin", "a@example.com", Role.ADMIN);
        assertEquals(Role.ADMIN, repository.findById(saved.getId()).orElseThrow().getRole());
    }
}
