# Project 1 presentation script

**Order: David first, Alexander second. Total: 10 minutes presenting, then 5 minutes for questions.**

This follows the [README presentation requirements](../README.md#presentation): demonstrate the running banking application through HTTP requests and narrate the results. Keep Postman on screen; save implementation explanations for questions.

Presentation format: start the application before presenting, then send selected requests live in Postman. Run the complete collection during rehearsal. During the presentation, send individual requests so the audience can follow the caller, action, response status, and resulting data.

**Backend address:** `http://localhost:8080` (`http://127.0.0.1:8080` also works with the defaults). Running `Main.main()` in IntelliJ or the JAR command below starts the backend. In Postman, a full request looks like **POST `http://localhost:8080/api/v1/customers`**. Opening the base address alone is not the demo: `/` has no homepage and can return 404 while the API is running.

This script covers David's implemented user endpoints. Alexander's section is intentionally empty for now; time is reserved for him after David's opening demonstration.

## Before the presentation

1. Use the branch you plan to demonstrate and verify the four user endpoints listed below.
2. Verify the Project 1 RDS schema and any migrations required by that final branch. See [database setup](USER_API.md#database-and-private-configuration).
3. Run the tests and build from the project root:

   ```powershell
   mvn clean verify
   ```

4. Provision the first ADMIN using the documented opt-in bootstrap if needed. Keep the username and password in private local configuration. After provisioning, turn the bootstrap flag off.
5. Start the application from the project root and leave it running:

   ```powershell
   java -jar target/project_1-1.0-SNAPSHOT.jar
   ```

6. Import [the user Postman collection](postman/Project_1_Users.postman_collection.json). Set `baseUrl` to `http://localhost:8080` unless the port was changed; the collection's default `http://127.0.0.1:8080` points to the same computer. Set `adminUsername` and `adminPassword` privately. The collection's employee password is fictional demo data.
7. Run the user collection once to rehearse. It creates fresh customer and employee usernames and stores `customerId`. For the presentation, start again with **Register customer** and then **Admin registers employee** to generate fresh users. The latter request prepares credentials used by the employee requests.
8. Keep a timer visible to the presenters. Reserve 4:00-9:30 for Alexander and return for the closing at 9:30. His demonstration details can be filled in later.

Do not spend the presentation waiting for Maven or debugging startup. Keep the final test result and coverage report available for Q&A; show the running API during the demonstration.

Keep the saved success and error requests next to each other in Postman. Use the error requests named below so their authentication and bodies are already prepared. The main sequence shows one error for each endpoint, followed by a validation error, without repeating the same cases during the four-minute slot.

## Timing

| Time | Presenter | Demonstration |
| --- | --- | --- |
| 0:00-0:30 | David | Introduce the application and three roles |
| 0:30-1:15 | David | Register a customer; reject a duplicate username |
| 1:15-2:00 | David | Admin creates an employee; reject a customer attempting it |
| 2:00-2:50 | David | Staff reads; show missing credentials and missing customer errors |
| 2:50-3:45 | David | Show invalid registration and recap the error responses |
| 3:45-4:00 | David | Hand off the registered users to Alexander |
| 4:00-9:30 | Alexander | Reserved; script left empty |
| 9:30-10:00 | David | Close and invite questions |

## David: opening and user features

### 0:00-0:30 — Introduce the project

**Show:** Postman with the application already running.

**Say:**

> Our project is a Spring Boot banking REST application with three roles: customers, employees, and admins. I'll demonstrate customer registration, admin-only employee creation, employee access to customer information, and the permissions that protect those operations. Alexander will present after my section.

### 0:30-1:15 — Register a customer

**Send:** **Register customer** — `POST {{baseUrl}}/api/v1/customers`, with no authentication.

```json
{
  "username": "{{customerUsername}}",
  "password": "{{customerPassword}}",
  "firstName": "Postman",
  "lastName": "Customer",
  "email": "postman@example.com"
}
```

**Point out:** `201 Created`, the generated user ID, and `role: CUSTOMER`. The saved request creates a fresh username before sending and stores the returned `customerId` afterward.

**Say:**

> Registration is public, but the application assigns the customer role. The response includes the user's personal information and ID, while excluding the password and password hash. I'll use this customer to demonstrate the information employees can access.

**Show an error:** Send **Duplicate username**, also `POST {{baseUrl}}/api/v1/customers`. It reuses the registered username without generating another one. Expect **409 Conflict**, with `detail: "That username is already registered."`.

**Say:**

> Sending the same username again is rejected with 409. The application preserves the existing user instead of replacing their account.

Use **Duplicate username** for this demonstration: resending **Register customer** generates a fresh username and will normally succeed again.

### 1:15-2:00 — Create an employee as an admin

**Send:** **Admin registers employee** — `POST {{baseUrl}}/api/v1/employees`, using the ADMIN's Basic Auth credentials.

**Point out:** `201 Created` and `role: EMPLOYEE`. This saved request includes `"role": "ADMIN"` deliberately; the server still assigns EMPLOYEE. The employee username is generated by the request's pre-request script.

**Say:**

> Staff registration requires an existing admin. Even if a request asks for the admin role, this endpoint creates only an employee. That prevents someone from granting themselves additional privileges through request data.

**Show an error:** Send **Customer cannot register employees** — `POST {{baseUrl}}/api/v1/employees`, with the CUSTOMER's Basic Auth credentials. Expect **403 Forbidden**, with `detail: "An admin login is required to create an employee."`.

**Say:**

> These credentials belong to a real customer, but that customer cannot create staff. The service rejects the operation with 403, and no employee is created by this request.

### 2:00-2:50 — View customer personal information as an employee

**Send:** **Employee lists customers** — `GET {{baseUrl}}/api/v1/customers` with the newly created employee's Basic Auth credentials.

**Show the list endpoint's error:** Send **Missing credentials**, which calls the same GET URL with **No Auth**. Expect **401 Unauthorized**, with `detail: "Valid banking user credentials are required."`.

**Then send:** **Employee gets customer personal information** — `GET {{baseUrl}}/api/v1/customers/{{customerId}}`.

**Point out:** `200 OK`, the customer list, and the individual customer's details. Staff accounts are excluded from this customer list. Passwords and hashes are excluded from both responses.

**Show the single-customer endpoint's error:** Send **Missing customer**, which uses valid employee credentials and requests `GET {{baseUrl}}/api/v1/customers/9223372036854775807`. Expect **404 Not Found**, with `detail: "Customer not found."`.

**Say:**

> An employee can view all customer personal information or retrieve one customer by ID. Admins have this access as well. These responses contain only the fields intended for the API.

> The list request requires authentication, which is why removing credentials produces 401. The individual lookup uses valid credentials, but the requested customer does not exist, so it produces 404.

### 2:50-3:45 — Demonstrate validation and permissions

**Send:** **Invalid registration** — `POST {{baseUrl}}/api/v1/customers`, with no authentication. Its body has a short password and missing names. Expect **400 Bad Request**. Point to the response's `detail` field and read the validation message aloud. When several fields fail, the current handler returns one validation message.

**Explain the error format:** Error responses use JSON Problem Details. For example, the important fields in the missing-credentials response are:

```json
{
  "title": "Unauthorized",
  "status": 401,
  "detail": "Valid banking user credentials are required."
}
```

The actual response can also contain `type` and `instance`. Point out the status and readable detail rather than reading every field.

**Say:**

> Authentication identifies the caller; authorization decides what that caller can do. A missing login receives 401, while a logged-in customer trying a staff operation receives 403. Invalid registration data receives 400 with a readable validation message.

> We have also shown 404 for a missing customer and 409 for a duplicate username. These failures tell the caller what went wrong while protecting existing users and restricted operations.

If ahead of schedule, send **Customer cannot list customers** to demonstrate a 403 on the customer-list endpoint too. The additional cases below are available during Q&A.

### 3:45-4:00 — Hand off to Alexander

**Say:**

> That completes my demonstration of registration, customer information, and user permissions. I'll hand over to Alexander for his section.

**Do:** Hand over the presentation. Keep credentials in Postman's private configuration.

## Alexander: 4:00-9:30

## David: closing at 9:30

**Say:**

> Thank you for watching our demonstration. The application uses Spring Data JPA with PostgreSQL on AWS RDS, and separates HTTP requests, business rules, and persistence into three layers. We're ready for questions.

## David's Q&A preparation

### Additional endpoint errors for rehearsal or questions

| Endpoint | Saved request or Postman change | Expected result and detail |
| --- | --- | --- |
| `POST /api/v1/customers` | **Invalid registration** | `400`; one field-validation message |
| `POST /api/v1/customers` | **Duplicate username** | `409`; `That username is already registered.` |
| `POST /api/v1/employees` | **Employee registration requires credentials** | `401`; `Valid banking user credentials are required.` |
| `POST /api/v1/employees` | **Customer cannot register employees** or **Employee cannot register employees** | `403`; `An admin login is required to create an employee.` |
| `POST /api/v1/employees` | **Duplicate employee username**, with valid ADMIN credentials | `409`; `That username is already registered.` |
| `POST /api/v1/employees` | Duplicate a valid employee request, keep ADMIN authentication, and change only the password to `short` | `400`; `Password must contain 8-128 characters.` |
| `GET /api/v1/customers` | **Missing credentials** or **Wrong employee password** | `401`; `Valid banking user credentials are required.` |
| `GET /api/v1/customers` | **Customer cannot list customers** | `403`; `An employee or admin login is required to view customer information.` |
| `GET /api/v1/customers/{customerId}` | **Customer cannot read personal information**, using a CUSTOMER login | `403`; the same staff-permission message |
| `GET /api/v1/customers/{customerId}` | **Missing customer**, using an EMPLOYEE login | `404`; `Customer not found.` |
| `GET /api/v1/customers/{customerId}` | Duplicate the employee lookup and replace the ID with `0` | `400`; `Customer ID must be positive.` |
| `GET /api/v1/customers/{customerId}` | Duplicate the employee lookup and replace the ID with `abc` | `400`; `Request body or customer ID is invalid.` |

The named saved requests passed the live RDS collection run. The manual variations above are covered by the automated HTTP tests. Database failures are mapped to `500` with `The request could not be completed.`; they are not part of the live presentation sequence.

### Questions and short answers

| Likely question | Short answer |
| --- | --- |
| How is the application structured? | Controllers handle HTTP, services enforce rules and transactions, and Spring Data repositories persist JPA entities. |
| How do users log in? | Protected requests use HTTP Basic credentials. The application verifies the username and password on each request; it does not create a separate login session. |
| Are passwords stored as plain text? | No. They are stored as salted PBKDF2 hashes, and hashes are excluded from API responses. Basic Auth requires HTTPS when used beyond local development. |
| Can a customer make themselves an employee or admin? | Public registration always creates CUSTOMER. Employee registration requires ADMIN and always creates EMPLOYEE. There is no HTTP endpoint granting ADMIN. |
| How is the first admin created? | An explicitly enabled startup task creates or verifies the configured master ADMIN. It does not promote an existing non-admin or reset its password. |
| Why use request and response DTOs? | They control accepted and returned fields and avoid exposing credentials or JPA relationships. |
| What test coverage do you have? | The integrated build passed all 147 tests, including five actual PostgreSQL integration tests, with 100% service line coverage. The assignment target is at least 80%. |
| Have you tested against RDS? | Yes. On 2026-12-03, both Postman collections passed against the running backend and migrated RDS through Newman: 59 requests and 132 assertions, including account closure. |

## Rehearsal check

- [ ] Run the tests on the presentation branch and record the current service coverage.
- [ ] Rehearse customer registration, employee creation, customer-list access, and single-customer lookup through Postman.
- [ ] Verify each endpoint's success and error example: 201/200 successes, 400 invalid input, 401 missing credentials, 403 role restrictions, 404 missing customers, and 409 duplicate usernames.
- [ ] Confirm responses exclude passwords and hashes, and employee registration cannot grant ADMIN.
- [ ] Rehearse once with a timer: David first, Alexander at 4:00, David closing at 9:30.
