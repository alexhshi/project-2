package org.example.controller;

import org.example.controller.dto.CreateUserRequest;
import org.example.entity.UserEntity;
import org.example.service.AuthService;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

//todo: find url that makes sense?
@RestController
@RequestMapping("/api/v1/authentication")
public class AuthController {
    private AuthService authServ;
    private final BasicAuthentication authentication;

    public AuthController(AuthService authServ, BasicAuthentication basicAuth) {
        this.authServ = authServ;
        this.authentication = basicAuth;
    }

    //authServ registerCustomer already used in UserController

    //for UserEntity registerEmployee(UserEntity employee, String username, String password, String firstName,
    //                                       String lastName, String email) (unless it's already been done before)
    //model:     public ResponseEntity<List<UserResponse>> listAllCustomerPersonalInformation(
    //            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
    //        return ResponseEntity.ok(users.listAllCustomerPersonalInformation(authentication.authenticate(authorization)));
    //    }
    //probably returns the new not old employee
    //note: some documentation says there is no login sessions, credentials are verified each time
    //todo: ^if above is true, then get rid of login endpoint since it is not needed (since there is no login session?)
    @PostMapping("/employees/register")
    UserEntity registerEmployee(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization, @RequestBody CreateUserRequest request) {
        return authServ.registerEmployee(authentication.authenticate(authorization), request.getUsername(), request.getPassword(), request.getFirstName(), request.getLastName(), request.getEmail());
    }

    //for public UserEntity registerAdmin(UserEntity admin, String username, String password, String firstName,
    //                                    String lastName, String email)
    @PostMapping("/admins/register")
    UserEntity registerAdmin(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization, @RequestBody CreateUserRequest request) {
        return authServ.registerAdmin(authentication.authenticate(authorization), request.getUsername(), request.getPassword(), request.getFirstName(), request.getLastName(), request.getEmail());
    }

    //todo: do I need to hide staff creation from public routes?

    //todo: include in startup: public UserEntity ensureMasterAdmin(String username, String password)

    //for: public UserEntity login(String username, String password)
    //todo: think about using requestParams in other places?
    //todo: no need for dto here?
    //todo: insecure to use request params for password?
    @GetMapping("/login")
    public UserEntity login(@RequestParam("username") String username, @RequestParam("password") String password) {
        System.out.println("testing on known working endpoint"); //debug
        return authServ.login(username, password);
    }
}
