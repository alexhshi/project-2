package org.example.controller;

import com.jayway.jsonpath.JsonPath;
import org.example.entity.BankAccountEntity;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.repository.BankAccountRepository;
import org.example.repository.UserRepository;
import org.example.service.BankingService;
import org.example.util.PasswordHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Combined HTTP, Basic authentication, service and JPA checks against an isolated H2 database. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:banking_api;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:db/schema.sql",
        "bank.bootstrap.enabled=false"
})
@AutoConfigureMockMvc
class BankingApiIntegrationTest {
    private static final String PASSWORD = "bank-test:password";

    @Autowired private MockMvc mvc;
    @Autowired private UserRepository users;
    @Autowired private BankAccountRepository accounts;
    @Autowired private BankingService banking;
    @Autowired private PasswordHasher passwords;
    private UserEntity alice;
    private UserEntity bob;
    private UserEntity employee;
    private UserEntity admin;

    @BeforeEach
    void setUp() {
        accounts.deleteAll();
        users.deleteAll();
        String hash = passwords.hash(PASSWORD);
        alice = user("alice", hash, Role.CUSTOMER);
        bob = user("bob", hash, Role.CUSTOMER);
        employee = user("staff", hash, Role.EMPLOYEE);
        admin = user("admin", hash, Role.ADMIN);
    }

    @Test
    void personalAndJointApplicationsReturnFlatDataAndAreVisibleToTheirOwners() throws Exception {
        long personal = apply(alice);
        String jointJson = mvc.perform(post("/api/v1/accounts/jointapply")
                        .header(HttpHeaders.AUTHORIZATION, basic(alice)).param("jointOwnerUsername", " BOB "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", aMapWithSize(4)))
                .andExpect(jsonPath("$.userId").value(alice.getId()))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.owners").doesNotExist())
                .andExpect(content().string(not(containsString("password"))))
                .andReturn().getResponse().getContentAsString();
        long joint = ((Number) JsonPath.read(jointJson, "$.id")).longValue();

        mvc.perform(get("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION, basic(alice)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(personal))
                .andExpect(jsonPath("$[1].id").value(joint));
        mvc.perform(get("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION, basic(bob)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(joint));
        mvc.perform(get("/api/v1/accounts/{id}", joint).header(HttpHeaders.AUTHORIZATION, basic(bob)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", contains("alice", "bob")));
        mvc.perform(get("/api/v1/accounts/{id}", personal).header(HttpHeaders.AUTHORIZATION, basic(employee)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", contains("alice")));
        mvc.perform(get("/api/v1/customers/{id}/accounts", alice.getId())
                        .header(HttpHeaders.AUTHORIZATION, basic(employee)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0]", aMapWithSize(4)));
        // The adjacent user route remains owned by UserController, without ambiguous mappings.
        mvc.perform(get("/api/v1/customers/{id}", alice.getId())
                        .header(HttpHeaders.AUTHORIZATION, basic(employee)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.username").value("alice"));
    }

    @Test
    void employeeDecisionsAndMoneyRoutesPersistBalancesAndReturnUpdatedDtos() throws Exception {
        long source = apply(alice);
        long destination = apply(bob);
        mvc.perform(get("/api/v1/applications").header(HttpHeaders.AUTHORIZATION, basic(employee)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0]", aMapWithSize(4)));
        approve(source);
        approve(destination);
        mvc.perform(get("/api/v1/applications").header(HttpHeaders.AUTHORIZATION, basic(employee)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", empty()));

        mvc.perform(patch("/api/v1/accounts/{id}/deposit", source)
                        .header(HttpHeaders.AUTHORIZATION, basic(alice)).param("amount", "100.00"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.balance").value(100.00))
                .andExpect(jsonPath("$", aMapWithSize(4)));
        mvc.perform(patch("/api/v1/accounts/{id}/withdraw", source)
                        .header(HttpHeaders.AUTHORIZATION, basic(alice)).param("amount", "20.00"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.balance").value(80.00));
        mvc.perform(patch("/api/v1/accounts/{id}/transfer", source)
                        .header(HttpHeaders.AUTHORIZATION, basic(alice))
                        .param("toAccountId", Long.toString(destination)).param("amount", "30.00"))
                .andExpect(status().isOk()).andExpect(content().string(""));
        assertBalance(source, "50.00");
        assertBalance(destination, "30.00");
        mvc.perform(put("/api/v1/applications/{id}", source)
                        .header(HttpHeaders.AUTHORIZATION, basic(employee)).param("approve", "false"))
                .andExpect(status().isBadRequest());
        assertBalance(source, "50.00");
    }

    @Test
    void deniedAndPendingApplicationsRejectTransactions() throws Exception {
        long pending = apply(alice);
        mvc.perform(patch("/api/v1/accounts/{id}/deposit", pending)
                        .header(HttpHeaders.AUTHORIZATION, basic(alice)).param("amount", "10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Transactions require an approved account."));
        mvc.perform(put("/api/v1/applications/{id}", pending)
                        .header(HttpHeaders.AUTHORIZATION, basic(employee)).param("approve", "false"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DENIED"));
        mvc.perform(patch("/api/v1/accounts/{id}/deposit", pending)
                        .header(HttpHeaders.AUTHORIZATION, basic(alice)).param("amount", "10"))
                .andExpect(status().isBadRequest());
        assertBalance(pending, "0.00");
    }

    @Test
    void jointOwnerCanTransactButUnrelatedCustomerCannotReadOrChangeAnAccount() throws Exception {
        BankAccountEntity joint = banking.applyForJointAccount(alice, bob.getUsername());
        banking.reviewApplication(employee, joint.getId(), true);
        mvc.perform(patch("/api/v1/accounts/{id}/deposit", joint.getId())
                        .header(HttpHeaders.AUTHORIZATION, basic(bob)).param("amount", "15.00"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.balance").value(15.00));
        long personal = apply(alice);
        approve(personal);
        mvc.perform(get("/api/v1/accounts/{id}", personal).header(HttpHeaders.AUTHORIZATION, basic(bob)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("You can only view your own accounts."));
        mvc.perform(patch("/api/v1/accounts/{id}/deposit", personal)
                        .header(HttpHeaders.AUTHORIZATION, basic(bob)).param("amount", "10"))
                .andExpect(status().isBadRequest());
        assertBalance(personal, "0.00");
    }

    @Test
    void invalidMoneyAndFailedTransferLeavePersistedBalancesUnchanged() throws Exception {
        long source = apply(alice);
        long destination = apply(bob);
        approve(source);
        approve(destination);
        banking.deposit(alice, source, new BigDecimal("10.00"));
        for (String amount : List.of("-1", "0", "1.001", "100000000000000000")) {
            mvc.perform(patch("/api/v1/accounts/{id}/deposit", source)
                            .header(HttpHeaders.AUTHORIZATION, basic(alice)).param("amount", amount))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(patch("/api/v1/accounts/{id}/withdraw", source)
                        .header(HttpHeaders.AUTHORIZATION, basic(alice)).param("amount", "11"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Insufficient funds."));
        mvc.perform(patch("/api/v1/accounts/{id}/transfer", source)
                        .header(HttpHeaders.AUTHORIZATION, basic(alice))
                        .param("toAccountId", Long.toString(destination)).param("amount", "11"))
                .andExpect(status().isBadRequest());
        assertBalance(source, "10.00");
        assertBalance(destination, "0.00");
    }

    @Test
    void allAccountRoutesRequireAuthenticationAndInvalidCredentialsReturnAChallenge() throws Exception {
        for (MockHttpServletRequestBuilder request : List.of(
                post("/api/v1/accounts"),
                post("/api/v1/accounts/jointapply").param("jointOwnerUsername", "bob"),
                get("/api/v1/accounts"), get("/api/v1/accounts/1"),
                get("/api/v1/accounts/1/details"), patch("/api/v1/accounts/1/close"),
                patch("/api/v1/accounts/1/deposit").param("amount", "1"),
                patch("/api/v1/accounts/1/withdraw").param("amount", "1"),
                patch("/api/v1/accounts/1/transfer").param("amount", "1").param("toAccountId", "2"),
                get("/api/v1/customers/1/accounts"), get("/api/v1/applications"),
                put("/api/v1/applications/1").param("approve", "true"))) {
            mvc.perform(request).andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("Basic")))
                    .andExpect(jsonPath("$.status").value(401));
        }
        for (String credentials : List.of("Basic !!!", "Bearer invalid", "Basic " + Base64.getEncoder()
                .encodeToString("alice:incorrect-password".getBytes(StandardCharsets.UTF_8)))) {
            mvc.perform(get("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION, credentials))
                    .andExpect(status().isUnauthorized());
        }
        assertEquals(0, accounts.count());
    }

    @Test
    void customersCannotUseEmployeeOperationsAndEmployeesCannotOpenAccounts() throws Exception {
        for (UserEntity actor : List.of(alice)) {
            mvc.perform(get("/api/v1/applications").header(HttpHeaders.AUTHORIZATION, basic(actor)))
                    .andExpect(status().isBadRequest());
            mvc.perform(get("/api/v1/customers/{id}/accounts", bob.getId())
                            .header(HttpHeaders.AUTHORIZATION, basic(actor)))
                    .andExpect(status().isBadRequest());
            mvc.perform(put("/api/v1/applications/1").param("approve", "true")
                            .header(HttpHeaders.AUTHORIZATION, basic(actor)))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION, basic(employee)))
                .andExpect(status().isBadRequest());
        assertEquals(0, accounts.count());
    }

    @Test
    void adminCanReadAndTransactAcrossAllAccountsWithoutBeingAnOwner() throws Exception {
        long source = apply(alice);
        long destination = apply(bob);
        mvc.perform(get("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(get("/api/v1/applications").header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)));
        for (long id : List.of(source, destination)) {
            mvc.perform(put("/api/v1/applications/{id}", id).param("approve", "true")
                            .header(HttpHeaders.AUTHORIZATION, basic(admin)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        }
        mvc.perform(patch("/api/v1/accounts/{id}/deposit", source).param("amount", "100")
                        .header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.balance").value(100.00));
        mvc.perform(patch("/api/v1/accounts/{id}/withdraw", source).param("amount", "10")
                        .header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.balance").value(90.00));
        mvc.perform(patch("/api/v1/accounts/{id}/transfer", source).param("amount", "25")
                        .param("toAccountId", Long.toString(destination))
                        .header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isOk());
        assertBalance(source, "65.00");
        assertBalance(destination, "25.00");
        mvc.perform(get("/api/v1/accounts/{id}/details", source).header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", aMapWithSize(4)))
                .andExpect(jsonPath("$.balance").value(65.00));
        mvc.perform(get("/api/v1/accounts/{id}", source).header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", contains("alice")));
        mvc.perform(get("/api/v1/customers/{id}/accounts", bob.getId())
                        .header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(destination));
        mvc.perform(get("/api/v1/accounts/{id}/details", source).header(HttpHeaders.AUTHORIZATION, basic(bob)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/accounts/{id}/details", source).header(HttpHeaders.AUTHORIZATION, basic(alice)))
                .andExpect(status().isOk());
    }

    @Test
    void adminMayDenyApplicationsButStillCannotOverdrawOrTransactOnInactiveAccounts() throws Exception {
        long pending = apply(alice);
        mvc.perform(patch("/api/v1/accounts/{id}/deposit", pending).param("amount", "10")
                        .header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/applications/{id}", pending).param("approve", "false")
                        .header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DENIED"));
        long empty = apply(bob);
        approve(empty);
        mvc.perform(patch("/api/v1/accounts/{id}/withdraw", empty).param("amount", "1")
                        .header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isBadRequest());
        assertBalance(empty, "0.00");
    }

    @Test
    void closureRejectsNonAdminsAndNonzeroBalancesBeforeCallingPostgres() throws Exception {
        long account = apply(alice);
        approve(account);
        banking.deposit(alice, account, new BigDecimal("10"));
        for (UserEntity actor : List.of(alice, employee)) {
            mvc.perform(patch("/api/v1/accounts/{id}/close", account)
                            .header(HttpHeaders.AUTHORIZATION, basic(actor)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.status").value(403));
        }
        mvc.perform(patch("/api/v1/accounts/{id}/close", account)
                        .header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(
                        "An account must have a zero balance before closure."));
        assertBalance(account, "10.00");
    }

    @Test
    void malformedAndMissingParametersProduceLocalProblemDetails() throws Exception {
        for (MockHttpServletRequestBuilder request : List.of(
                post("/api/v1/accounts/jointapply"),
                get("/api/v1/accounts/not-a-number"), get("/api/v1/customers/invalid/accounts"),
                patch("/api/v1/accounts/1/deposit"),
                patch("/api/v1/accounts/1/deposit").param("amount", "not-money"),
                patch("/api/v1/accounts/1/transfer").param("amount", "1"),
                patch("/api/v1/accounts/1/transfer").param("amount", "1").param("toAccountId", "invalid"),
                put("/api/v1/applications/1"),
                put("/api/v1/applications/1").param("approve", "invalid"))) {
            mvc.perform(request.header(HttpHeaders.AUTHORIZATION, basic(alice)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.detail").value(
                            "Account/customer IDs and required query parameters must be valid."));
        }
        mvc.perform(get("/api/v1/accounts/0").header(HttpHeaders.AUTHORIZATION, basic(alice)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/accounts/999999").header(HttpHeaders.AUTHORIZATION, basic(alice)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Account not found."));
    }

    @Test
    void authControllerRoutesAreAbsentSoEmployeeCreationCannotBypassUserController() throws Exception {
        mvc.perform(post("/api/v1/authentication/employees/register")
                        .header(HttpHeaders.AUTHORIZATION, basic(employee)))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/authentication/admins/register")
                        .header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/authentication/login"))
                .andExpect(status().isNotFound());
        assertEquals(4, users.count());
    }

    private UserEntity user(String username, String hash, Role role) {
        return users.saveAndFlush(new UserEntity(0, username, hash, "Test", "User",
                username + "@example.com", role));
    }

    private String basic(UserEntity actor) {
        return "Basic " + Base64.getEncoder().encodeToString(
                (actor.getUsername() + ":" + PASSWORD).getBytes(StandardCharsets.UTF_8));
    }

    private long apply(UserEntity actor) throws Exception {
        String json = mvc.perform(post("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION, basic(actor)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$", aMapWithSize(4)))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private void approve(long accountId) throws Exception {
        mvc.perform(put("/api/v1/applications/{id}", accountId)
                        .header(HttpHeaders.AUTHORIZATION, basic(employee)).param("approve", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
    }

    private void assertBalance(long accountId, String expected) {
        assertEquals(new BigDecimal(expected), accounts.findById(accountId).orElseThrow().getBalance());
    }
}
