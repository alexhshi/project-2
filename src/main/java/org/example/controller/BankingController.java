package org.example.controller;

import org.example.entity.BankAccountEntity;
import org.example.entity.UserEntity;
import org.example.service.BankingService;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class BankingController {
    private BankingService bankServ;
    private final BasicAuthentication authentication;

    public BankingController(BankingService bankServ, BasicAuthentication basicAuth) {
        this.bankServ = bankServ;
        this.authentication = basicAuth;
    }

    //todo: rationalize url names eventually?
    //todo: take out debug statements?

    //for public BankAccountEntity applyForAccount(UserEntity customer)
    @PostMapping("/accounts")
    public BankAccountEntity applyForAccount(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        UserEntity customer = authentication.authenticate(authorization);
        //System.out.println("got here 1");//debug
        return bankServ.applyForAccount(customer);
    }

    //for public BankAccountEntity applyForJointAccount(UserEntity customer, String jointOwnerUsername)
    //I'm going to assume that it is the customer not the "jointOwnerUsername" whose auth matters
    @PostMapping("/accounts/jointapply")
    public BankAccountEntity applyForJointAccount(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization, @RequestParam String jointOwnerUsername) {
        UserEntity customer = authentication.authenticate(authorization);
        return bankServ.applyForJointAccount(customer, jointOwnerUsername);
    }

    @GetMapping("/accounts") //for getMyAccounts
    public List<BankAccountEntity> getMyAccs(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        UserEntity customer = authentication.authenticate(authorization);
        //System.out.println("testing on another known endpoint"); //debug
        return bankServ.getMyAccounts(customer);
    }

    //todo: make sure that requestBody is appropriate for UserEntity below
    //todo: make sure my new controller methods actually work (previously I never tested with real request bodies, they were usually empty
    //works for both employee and cust, but cust can only view own acc
    @GetMapping("/accounts/{accountId}")//for getAccountOwnerUsernames
    public List<String> getAccountOwnerUsernames(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization, @PathVariable long accountId) {
        UserEntity actor = authentication.authenticate(authorization);
        return bankServ.getAccountOwnerUsernames(actor, accountId);
    }
    /*
    //for "List<String> getAccountOwnerUsernames(UserEntity actor, long accountId)"
    @GetMapping("/accounts/{accountId}")
    public List<String> getAccOwnerUsernames(@RequestBody UserEntity actor, @PathVariable long accountId) {
        return bankServ.getAccountOwnerUsernames(actor, accountId);
    }
     */

    //for public BankAccountEntity deposit(UserEntity customer, long accountId, BigDecimal amount)
    @PatchMapping("/accounts/{accountId}/deposit")
    public BankAccountEntity deposit(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String custAuth, @PathVariable long accountId, @RequestParam BigDecimal amount) {
        UserEntity customer = authentication.authenticate(custAuth);
        return bankServ.deposit(customer, accountId, amount);
    }

    //for BankAccountEntity withdraw(UserEntity customer, long accountId, BigDecimal amount)
    @PatchMapping("/accounts/{accountId}/withdraw")
    public BankAccountEntity withdraw(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String custAuth, @PathVariable long accountId, @RequestParam BigDecimal amount) {
        UserEntity customer = authentication.authenticate(custAuth);
        return bankServ.withdraw(customer, accountId, amount);
    }

    //for void transfer(UserEntity customer, long fromAccountId, long toAccountId, BigDecimal amount)
    //todo: should this really be void function?
    @PatchMapping("/accounts/{accountId}/transfer")
    public void transfer (@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String custAuth, @PathVariable long accountId, @RequestParam long toAccountId, @RequestParam BigDecimal amount) {
        UserEntity customer = authentication.authenticate(custAuth);
        bankServ.transfer(customer, accountId, toAccountId, amount);
    }

    //todo: are the forward slashes supposed to be at the front or back?

    //todo: are return types supposed to be different from what Service returns?
    //for List<UserEntity> getCustomers(UserEntity employee)
    //todo: is this a duplicate of something in the userController? (it is the same url, fix it)
    /*
    @GetMapping("/customers")
    public List<UserEntity> getCustomers(@RequestBody UserEntity employee) {
        return bankServ.getCustomers(employee);
    }

     */

    //todo: look into if search can be done using url variable

    //todo: hope this url doesn't conflict with one in UserController
    @GetMapping("customers/{customerId}/accounts")
    //for public List<BankAccountEntity> getCustomerAccounts(UserEntity employee, long customerId)
    public List<BankAccountEntity> getCustAccs (@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String employeeAuth, @PathVariable long customerId) {
        UserEntity employee = authentication.authenticate(employeeAuth);
        System.out.println(employee);
        return bankServ.getCustomerAccounts(employee, customerId);
    }

    @GetMapping("/applications")
    public List<BankAccountEntity> getPendingApplications(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String employeeAuth) {
        UserEntity employee = authentication.authenticate(employeeAuth);
        return bankServ.getPendingApplications(employee);
    }

    //for public BankAccountEntity reviewApplication(UserEntity employee, long accountId, boolean approve)
    @PutMapping("/applications/{accountId}")
    public BankAccountEntity reviewApplication(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String employeeAuth, @PathVariable long accountId, @RequestParam boolean approve) {
        UserEntity employee = authentication.authenticate(employeeAuth);
        return bankServ.reviewApplication(employee, accountId, approve);
    }
}
