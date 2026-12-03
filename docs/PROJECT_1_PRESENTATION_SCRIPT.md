# Project 1 presentation script

**Order: David first, Alexander second. Total: 10 minutes presenting, then 5 minutes for questions.**

This follows the [README presentation requirements](../README.md#presentation): demonstrate the running banking application through HTTP requests and narrate the results. Keep Postman on screen; save implementation explanations for questions.

Presentation format: start the application before presenting, then send selected requests live in Postman. Run the complete collection during rehearsal. During the presentation, send individual requests so the audience can follow the caller, action, response status, and resulting data.

**Backend address:** `http://localhost:8080` (`http://127.0.0.1:8080` also works with the defaults). Running `Main.main()` in IntelliJ or the JAR command below starts the backend. In Postman, a full request looks like **POST `http://localhost:8080/api/v1/customers`**. Opening the base address alone is not the demo: `/` has no homepage and can return 404 while the API is running.

David demonstrates user registration and customer information first. Alexander then demonstrates his account endpoints, including employee approval and denial, followed by the integrated admin operations and account closure. Both sections use saved Postman requests.

## Before the presentation

1. Use the branch you plan to demonstrate and verify both the user and bank account endpoints in the [API guide](API.md).
2. Verify the Project 1 RDS schema and any migrations required by that final branch. See [database setup](API.md#database-and-private-configuration).
3. Run the tests and build from the project root:

   ```powershell
   mvn clean verify
   ```

4. Provision the first ADMIN using the documented opt-in bootstrap if needed. Keep the username and password in private local configuration. After provisioning, turn the bootstrap flag off.
5. Start the application from the project root and leave it running:

   ```powershell
   java -jar target/project_1-1.0-SNAPSHOT.jar
   ```

6. Import [the user collection](postman/Project_1_Users.postman_collection.json) and [the account/admin collection](postman/Project_1_Accounts_Admin.postman_collection.json). Set `baseUrl` to `http://localhost:8080` unless the port was changed; the default `http://127.0.0.1:8080` points to the same computer. Set `adminUsername` and `adminPassword` privately. Other collection passwords are fictional demo data.
7. Run both complete collections during rehearsal. For David's live section, start again with **Register customer** and then **Admin registers employee** to generate fresh users. These user-collection variables are separate from Alexander's account-collection variables.
8. After rehearsal and before the live presentation, prepare Alexander's fresh fixtures by sending only the first three account/admin requests, in this order: **Register alice**, **Register bob**, and **Register employee as admin**. The first request generates fresh usernames; the following requests save their generated IDs. Do not send **Register alice** again during his section: it resets the IDs and usernames needed for the demo. Do not run the rest of that collection before his live demonstration; it would already move money and close the account. No database reset is needed.
9. Open Alexander's requests in the order listed below. His shortened live flow skips read-only and failure examples from the full collection, while preserving every prerequisite and money movement. Expect HTTP 200 for successful account operations, including applications; user registration uses 201.
10. Keep a timer visible. Alexander starts at 4:00, finishes at 9:30, and hands back to David for the closing. Keep optional Q&A requests out of the main timed flow.

Do not spend the presentation waiting for Maven or debugging startup. Keep the final test result and coverage report available for Q&A; show the running API during the demonstration.

Keep the saved success and error requests next to each other in Postman. Use the error requests named below so their authentication and bodies are already prepared. David's sequence shows one error for each user endpoint, followed by a validation error. Alexander's sequence demonstrates account decisions, money movements, ownership, validation, and closure without running all 42 account requests on screen.

## Timing

| Time | Presenter | Demonstration |
| --- | --- | --- |
| 0:00-0:30 | David | Introduce the application and three roles |
| 0:30-1:15 | David | Register a customer; reject a duplicate username |
| 1:15-2:00 | David | Admin creates an employee; reject a customer attempting it |
| 2:00-2:50 | David | Staff reads; show missing credentials and missing customer errors |
| 2:50-3:45 | David | Show invalid registration and recap the error responses |
| 3:45-4:00 | David | Hand off to Alexander's account demonstration |
| 4:00-4:40 | Alexander | Apply for personal and joint accounts |
| 4:40-5:35 | Alexander | Employee approval and admin approval/denial |
| 5:35-6:15 | Alexander | Joint owners deposit and withdraw |
| 6:15-7:15 | Alexander | Admin views all accounts and moves money across customers |
| 7:15-8:00 | Alexander | Reject unrelated access, negative amounts, and an overdraft |
| 8:00-9:20 | Alexander | Reject funded closure; empty and close an account; read retained history |
| 9:20-9:30 | Alexander | Recap and hand back to David |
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

> That completes my demonstration of registration, customer information, and user permissions. Alexander will now show personal and joint accounts, application decisions, banking transactions, and the integrated admin features.

**Do:** Hand over the presentation. Keep credentials in Postman's private configuration.

## Alexander: account features, 4:00-9:30

Use the **account/admin collection** throughout this section. Alice and Bob are fictional test-customer labels already defined in that collection, not names of team members. Their actual usernames are generated for each run (for example, `bank.alice_<timestamp>_<suffix>` and `bank.bob_<timestamp>_<suffix>`). The bold request titles below are copied from the collection. Prepare these customers and the test employee before the presentation using the three setup requests listed above. The collection stores their generated usernames and IDs, so no numeric ID needs to be typed manually. David's user collection has its own variables.

Send the saved requests below once, in the listed order. Their tests depend on the stated balances. If you accidentally repeat a money movement, prepare fresh fixtures and restart during rehearsal; do not repeat a deposit to try to correct a display. Read responses directly and keep code closed during the presentation.

### 4:00-4:40 - Apply for personal and joint accounts

**Send:**

| Saved request | Expected response |
| --- | --- |
| **Alice applies for a personal account** | `200`, `PENDING`, balance `0`; saves `sourceId` |
| **Alice applies for a joint account with Bob** | `200`, `PENDING`, balance `0`; saves `jointId` |
| **Bob applies for a personal account** | `200`, `PENDING`, balance `0`; saves `destinationId` |

The personal applications use `POST /api/v1/accounts`. The joint application uses `POST /api/v1/accounts/jointapply?jointOwnerUsername={{bobUsername}}`, with Alice's Basic Auth credentials.

**Say:**

> My section covers the account endpoints. Alice can apply for a personal account or share an account with another registered customer, Bob. Both applications begin as pending with a zero balance. Bob also needs a personal account so we can demonstrate a transfer between customers.

**Point out:** Generated IDs, `userId` as the original applicant, and `status: PENDING`. A joint account is one shared account and balance, with both users recorded as owners.

### 4:40-5:35 - Approve and deny applications

**Send:**

| Saved request | Expected response |
| --- | --- |
| **Employee lists pending applications** | `200`; includes the new joint application |
| **Employee approves joint application** | `200`, joint account becomes `APPROVED` |
| **Admin approves Alice account** | `200`, Alice's personal account becomes `APPROVED` |
| **Admin approves Bob account** | `200`, Bob's personal account becomes `APPROVED` |
| **Create application to deny** | `200`; creates a separate pending account and saves `deniedId` |
| **Admin denies application** | `200`, that separate account becomes `DENIED` |

**Point out:** `GET /api/v1/applications` lists pending applications. The existing review endpoint is `PUT /api/v1/applications/{accountId}?approve=true` to approve and the same endpoint with `approve=false` to deny. It supports both employees and admins in the integrated application.

**Say:**

> Employees can review applications through the endpoint I added. Approval and denial use the same route: true approves, and false denies. Admins can make these decisions too. We approved the three accounts used for transactions and denied a separate application. Only approved accounts can move money.

### 5:35-6:15 - Demonstrate a shared balance

**Send:**

| Saved request | Expected response |
| --- | --- |
| **Bob deposits into joint account** | `200`, joint balance becomes `15` |
| **Alice withdraws from shared balance** | `200`, the same joint balance becomes `10` |

These call `PATCH /api/v1/accounts/{{jointId}}/deposit?amount=15` and `/withdraw?amount=5` with different owners' Basic Auth credentials.

**Say:**

> Bob deposits fifteen dollars, then Alice withdraws five from that same account. The remaining ten dollars belongs to one shared balance. Either owner can transact after approval; joint ownership does not create separate copies of the money.

**Point out:** Both responses have the same account ID even though the caller changes from Bob to Alice.

### 6:15-7:15 - Show admin access and transfers

**Send:**

| Saved request | Expected response |
| --- | --- |
| **Admin lists all accounts** | `200`; includes Alice's and Bob's accounts even though the admin owns neither |
| **Admin deposits without ownership** | `200`, Alice's personal balance becomes `100` |
| **Admin withdraws without ownership** | `200`, Alice's personal balance becomes `90` |
| **Admin transfers across customers** | `200`, empty body; transfers `25` from Alice's personal account to Bob's |
| **Admin reads Bob accounts and final balances** | `200`, includes Bob's personal balance `25` and joint balance `10` |

The transfer URL is `PATCH /api/v1/accounts/{{sourceId}}/transfer?toAccountId={{destinationId}}&amount=25`. Bob's account information comes from `GET /api/v1/customers/{{bobId}}/accounts`, a route available to both employees and admins.

**Say:**

> The integrated admin features allow an admin to view and manage all accounts without becoming an owner. Here we deposit one hundred dollars, withdraw ten, and transfer twenty-five to Bob. Alice now has sixty-five in her personal account, Bob has twenty-five in his, and their joint account still has ten. The transfer updates both accounts together.

**Point out:** The transfer's empty response body is expected. The follow-up GET confirms Bob's balance. In the admin-wide list, identify this demo's accounts by their generated IDs; previous rehearsal records may also appear.

### 7:15-8:00 - Reject invalid transactions

**Send:**

| Saved request | Expected response and detail |
| --- | --- |
| **Unrelated customer cannot deposit** | `400`, `You can only change your own accounts.` |
| **Admin cannot deposit negative money** | `400`, `Amount must be greater than zero.` |
| **Admin cannot overdraw** | `400`, `Insufficient funds.`; attempts to withdraw `66` from Alice's `65` |

**Say:**

> An unrelated customer cannot change Alice's personal account. Admin access also preserves the banking rules: negative deposits and overdrafts are rejected. These requests leave the balances unchanged. Our account service currently returns 400 for these failures, with a readable explanation.

Do not describe every account permission failure as 403: the inherited ownership and banking checks return 400. The admin-only close operation uses 403 for an authenticated customer or employee; missing credentials return 401.

### 8:00-9:20 - Close an account without losing its record

**Send:**

| Saved request | Expected response |
| --- | --- |
| **Admin cannot close a nonzero balance** | `400`, `An account must have a zero balance before closure.` |
| **Admin empties account before closure** | `200`; withdraws the remaining `65`, leaving balance `0` |
| **Admin closes via stored procedure** | `200`, status `CLOSED`, balance `0` |
| **Closed account rejects admin deposit** | `400`, `Transactions require an approved account.` |
| **Customer can still read closed history** | `200`; Alice can still read the same account ID with `CLOSED` and balance `0` |

The close route is `PATCH /api/v1/accounts/{{sourceId}}/close`. The final read is `GET /api/v1/accounts/{{sourceId}}/details` with Alice's credentials.

**Say:**

> Closing an account requires an admin and a zero balance. The first attempt fails because Alice still has sixty-five dollars. After withdrawing it, the admin can close the account. Our stored procedure performs the database update, which meets the stretch goal. The closed account rejects further transactions, but Alice can still view its retained record. It cannot be reopened.

**Point out:** Closure changes the status; it does not delete the account or its ownership records. The final request shows the retained account, not a separate transaction-history endpoint. Leave SQL and code closed; explain the procedure verbally unless asked during Q&A.

### 9:20-9:30 - Hand back to David

**Say:**

> That completes the account demonstration: personal and joint applications, approval and denial, shared balances, transfers, validation, and admin account closure. I'll hand back to David to close.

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

## Alexander's Q&A preparation

### Additional account requests

Keep these available after the live flow; they do not add successful money movements. The owner and account-list reads remain valid after the main demonstration.

| Saved request | What it demonstrates |
| --- | --- |
| **Admin reads joint owners** | `200`; returns the generated Alice and Bob usernames for `jointId` |
| **Bob sees joint and personal accounts** | `200`; shows Bob's personal account and the shared account, excluding Alice's personal account |
| **Customer cannot review applications** | `400`; customers cannot use the employee/admin review flow |
| **Admin cannot deposit into denied account** | `400`; approval rules apply to admins too |
| **Customer cannot close** / **Employee cannot close** | `403`; closure requires ADMIN |
| **Repeated closure remains closed** | `200`; closing an already closed zero-balance account is idempotent |
| **Employee cannot reopen closed account** | `400`; only pending applications can be reviewed |
| **Missing credentials return Basic challenge** | `401` and the Basic authentication challenge |
| **Malformed amount rejected** | `400`; a nonnumeric amount cannot be processed |

### Questions and short answers

| Likely question | Short answer |
| --- | --- |
| Did your original endpoint support approval and denial? | Yes. Alexander's original review endpoint accepted the `approve` boolean and delegated both decisions to the existing banking service. Integration extended access to ADMIN and added response DTOs, error handling, and tests. |
| Is a joint account two accounts? | No. It is one account row and one shared balance, linked to both owners through `bank_account_owners`. |
| Can a customer transfer to someone else's account? | Yes. The customer must own the source account; the destination may belong to another customer. Both accounts must be approved. |
| Can employees move customer money? | No. Employees can read customer account information and review applications. Customers transact on owned accounts; admins can transact on all accounts. |
| How do you prevent partial or conflicting money movements? | Services use transactions and refresh account state under row locks. Transfers lock both accounts in ascending ID order; both balance updates commit together or roll back together. |
| Why are some account permission errors 400? | The inherited account service uses validation exceptions for those rules. User staff permissions and admin-only closure use 403; missing or incorrect credentials use 401. |
| What does the stored procedure do? | `close_bank_account` locks the selected row, requires a zero balance, and sets `CLOSED` in the service's transaction. The service checks ADMIN permission before calling it. |
| Does closing delete the customer or expose transaction history? | No. It retains that account and its ownership records. There is no transaction-history API; the final GET shows the retained account snapshot. |
| Can a closed account be reopened? | No. Transactions require APPROVED, and application review accepts only PENDING accounts. |

## Rehearsal check

- [ ] Run the tests on the presentation branch and record the current service coverage.
- [ ] Rehearse customer registration, employee creation, customer-list access, and single-customer lookup through Postman.
- [ ] Verify each endpoint's success and error example: 201/200 successes, 400 invalid input, 401 missing credentials, 403 role restrictions, 404 missing customers, and 409 duplicate usernames.
- [ ] Confirm responses exclude passwords and hashes, and employee registration cannot grant ADMIN.
- [ ] Prepare fresh account fixtures after the full rehearsal run; verify all generated usernames and IDs are set.
- [ ] Rehearse Alexander's selected requests exactly once in the documented order; confirm Alice's personal balance is 65 before the final withdrawal, Bob's is 25, and the joint balance is 10.
- [ ] Demonstrate employee approval, admin approval/denial, joint-owner transactions, an admin transfer, rejected transactions, and zero-balance closure with a retained account read.
- [ ] Rehearse once with a timer: David first, Alexander at 4:00, David closing at 9:30. Keep extra Q&A requests outside the 10-minute demonstration.
