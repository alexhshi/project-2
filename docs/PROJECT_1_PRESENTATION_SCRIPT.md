# Project 1 presentation script

**Order: David first, Alexander second. Total: 10 minutes presenting, then 5 minutes for questions.**

This follows the [README presentation requirements](../README.md#presentation): demonstrate the running banking application through HTTP requests and narrate the results. Keep Postman on screen; save implementation explanations for questions.

Presentation format: start the application before presenting, then send selected requests live in Postman. Run the complete collection during rehearsal. During the presentation, send individual requests so the audience can follow the caller, action, response status, and resulting data.

**Backend address:** `http://localhost:8080` (`http://127.0.0.1:8080` also works with the defaults). Running `Main.main()` in IntelliJ or the JAR command below starts the backend. In Postman, a full request looks like **POST `http://localhost:8080/api/v1/customers`**. Opening the base address alone is not the demo: `/` has no homepage and can return 404 while the API is running.

David demonstrates user registration and customer information first. Alexander then demonstrates his account endpoints, including employee approval and denial, followed by the integrated admin operations and account closure. Both sections use saved Postman requests.

## Before the presentation: exact setup

1. In IntelliJ, open **Main.java** and run **Main.main()**. Leave it running. The backend address is **http://localhost:8080**. Alternatively, run `java -jar target/project_1-1.0-SNAPSHOT.jar` from the project root. Use one startup method.
2. Reimport the updated [user collection](postman/Project_1_Users.postman_collection.json) and [account collection](postman/Project_1_Accounts_Admin.postman_collection.json) into Postman. Choose to replace/update the existing versions if prompted; the request bodies and demo credentials now contain literal values.
3. Import [Project_1_Demo.postman_environment.json](postman/Project_1_Demo.postman_environment.json). Select **Project 1 Demo** in the top environment dropdown. It defines `adminUsername=master.employee`. The collections use `http://localhost:8080` directly; no demoMode or baseUrl setting is needed. Set its private local `adminPassword` to the value of `MASTER_EMPLOYEE_PASSWORD` from `.env`. Do not share that value.
4. Before each practice run, open [reset-demo.sql](postman/reset-demo.sql) in DBeaver using your Project 1 PostgreSQL connection. Execute the **entire script** (SQL Editor > Execute SQL Script). It resets only the five demo identities below and their accounts, preserving the master admin and other users. It refuses unexpected identities or accounts shared with non-demo users. It first clears any unfinished transaction on that connection, so use a dedicated reset editor and finish other SQL work first. ID counters are not reset.
5. Complete **Alexander: exact setup requests before the timer** below. It shows the exact saved request names, HTTP methods, URLs, authentication, and bodies for **Register alice**, **Register bob**, and **Register employee as admin**. Stop after those three setup requests.
6. In **Project 1 - User API**, follow David's live sequence below, starting with **Register customer**. Open each saved request and click **Send**; its body, headers, authentication, and variable scripts are already configured.
7. After a full rehearsal collection run, reset again and repeat step 5 before presenting. Do not run the full account collection just before the live demo: it would already move money and close the account.
8. If **Register customer** returns **401**, check the Project 1 backend, resolved URL, and **No Auth** setting. It should return **201 Created**. A **409** with fixed usernames usually means the prior demo users have not been reset.
9. Keep a timer visible: David starts, Alexander takes over at **4:00**, and David closes at **9:30**. Keep `.env` and credential fields off the presentation screen.

## Alexander: exact setup requests before the timer

Open **Project 1 - Accounts and Admin** in Postman. Send its first three saved requests in this order. These are setup steps before David starts; they are not requests in the User API collection.

### Setup 1: open **Register alice**

**Method:** `POST`

**URL:** `http://localhost:8080/api/v1/customers`

**Authorization:** **No Auth**.

**Header:** `Content-Type: application/json`

**Body (already saved):**

```json
{
  "username": "demo.p1.alice",
  "password": "PostmanBank123!",
  "firstName": "Alice",
  "lastName": "Postman",
  "email": "alice.postman@example.com"
}
```

**Send once. Expect:** `201 Created`, `role: CUSTOMER`. Continue to the next setup request.

### Setup 2: open **Register bob**

**Method:** `POST`

**URL:** `http://localhost:8080/api/v1/customers`

**Authorization:** **No Auth**.

**Header:** `Content-Type: application/json`

**Body (already saved):**

```json
{
  "username": "demo.p1.bob",
  "password": "PostmanBank123!",
  "firstName": "Bob",
  "lastName": "Postman",
  "email": "bob.postman@example.com"
}
```

**Send once. Expect:** `201 Created`, `role: CUSTOMER`. Continue to the next setup request.

### Setup 3: open **Register employee as admin**

**Method:** `POST`

**URL:** `http://localhost:8080/api/v1/employees`

**Authorization:** **Basic Auth**: username `{{adminUsername}}`, password `{{adminPassword}}` from your private environment.

**Header:** `Content-Type: application/json`

**Body (already saved):**

```json
{
  "username": "demo.p1.staff",
  "password": "PostmanBank123!",
  "firstName": "Staff",
  "lastName": "Postman",
  "email": "staff.postman@example.com"
}
```

**Send once. Expect:** `201 Created`, `role: EMPLOYEE`.

**Setup is complete.** Stop here until Alexander's timed section. His first live request is **Alice applies for a personal account**, collection request **4**. Do not send **Register employee as admin** again during David's live employee-registration step; that step uses **Project 1 - User API > Admin registers employee**.

## Fixed practice values

These fictional values appear directly in the saved collection bodies and Basic Auth fields. Usernames stay the same every run. Keep the admin password private.

| Person | Username | Demo password | Role |
| --- | --- | --- | --- |
| David's customer | `demo.p1.customer` | `PostmanTest123!` | CUSTOMER |
| David's employee | `demo.p1.employee` | `PostmanStaff123!` | EMPLOYEE |
| Alice | `demo.p1.alice` | `PostmanBank123!` | CUSTOMER |
| Bob | `demo.p1.bob` | `PostmanBank123!` | CUSTOMER |
| Alexander's employee | `demo.p1.staff` | `PostmanBank123!` | EMPLOYEE |
| Admin | `master.employee` | Private value of `MASTER_EMPLOYEE_PASSWORD` in `.env` | ADMIN |

The request bodies and non-admin Basic Auth fields contain the exact literal values above. Only private admin credentials and database-generated IDs use Postman variables. IDs are generated by PostgreSQL and saved automatically: `customerId`, `aliceId`, `bobId`, `sourceId` (Alice's personal account), `jointId`, `destinationId` (Bob's personal account), and `deniedId`. These IDs change after resets, so they cannot be predefined safely. Do not type numeric IDs manually.

**Practice loop:** reset SQL, register Alice/Bob/staff, perform David's section, perform Alexander's section, repeat. Resetting removes their fictional balances and accounts so the same sequence starts from zero again. Other rehearsal records made with older timestamp usernames are preserved.

There is no demoMode switch. Both collections always use the fixed identities above.

Both collections are ordered to match this script. In the user collection, requests 1-9 are David's live sequence. In the account collection, requests 1-3 are setup and requests 4-27 are Alexander's live sequence. Extra Q&A checks follow each live sequence. Reimport the updated files to apply this order in Postman.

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

Use **Project 1 - User API**. For every row, open the saved request and click **Send**. Bodies and authentication are already configured.

### 0:00-0:30 - Introduce the project

**Say:** "Our banking API supports customers, employees, and admins. I'll show registration and access to customer information, then Alexander will demonstrate banking operations."

### 0:30-1:15 - Register a customer

#### **POST /api/v1/customers**

**Register customer: JSON request body** (exact body saved in Postman):

```json
{
  "username": "demo.p1.customer",
  "password": "PostmanTest123!",
  "firstName": "Postman",
  "lastName": "Customer",
  "email": "postman@example.com"
}
```

**Headers:** `Content-Type: application/json`. **Authorization:** No Auth.

Duplicate username uses this same body and reuses the saved username.

| Send in this order | Expect | Say |
| --- | --- | --- |
| **Register customer** | **201 Created**, `role: CUSTOMER`, generated `id` | "Public registration creates a customer. The response excludes the password and password hash." |
| **Duplicate username** | **409 Conflict** | "The same username cannot be registered twice." |

**Duplicate username** deliberately reuses `demo.p1.customer` and returns **409 Conflict**. With fixed usernames, resending **Register customer** also returns 409 until you run the reset SQL.

### 1:15-2:00 - Create an employee as an admin

#### **POST /api/v1/employees**

**Admin registers employee: JSON request body** (exact body saved in Postman):

```json
{
  "username": "demo.p1.employee",
  "password": "PostmanStaff123!",
  "firstName": "Postman",
  "lastName": "Employee",
  "email": "postman.staff@example.com",
  "role": "ADMIN"
}
```

**Headers:** `Content-Type: application/json`. **Authorization:** Basic Auth: {{adminUsername}} / {{adminPassword}}.

Customer cannot register employees uses this same body with the customer's Basic Auth credentials. The role field deliberately requests ADMIN; the server still assigns EMPLOYEE.

| Send in this order | Expect | Say |
| --- | --- | --- |
| **Admin registers employee** | **201 Created**, `role: EMPLOYEE` | "Only an admin can create employees. Even though this body asks for ADMIN, the server assigns EMPLOYEE." |
| **Customer cannot register employees** | **403 Forbidden** | "A valid customer login does not give permission to create staff." |

### 2:00-2:50 - View customer personal information

#### **GET /api/v1/customers**

#### **GET /api/v1/customers/{customerId}**

**Body:** None for either GET route. **Authorization:** Basic Auth with `demo.p1.employee` / `PostmanStaff123!`; Postman generates the Authorization header. **Missing credentials** intentionally uses No Auth.

| Send in this order | Expect | Say |
| --- | --- | --- |
| **Employee lists customers** | **200 OK**, customer array | "Employees can view customer personal information, without credentials or staff records in the results." |
| **Missing credentials** | **401 Unauthorized** | "Without credentials, access is rejected." |
| **Employee gets customer personal information** | **200 OK**, the customer created above | "This request uses the saved customer ID to retrieve one customer." |
| **Missing customer** | **404 Not Found** | "The employee is authenticated, but this customer ID does not exist." |

### 2:50-3:45 - Demonstrate invalid input

#### **POST /api/v1/customers**

**Invalid registration: JSON request body** (exact body saved in Postman):

```json
{
  "username": "ab",
  "password": "short",
  "firstName": "",
  "lastName": "",
  "email": "invalid"
}
```

**Headers:** `Content-Type: application/json`. **Authorization:** No Auth.

| Send | Expect | Say |
| --- | --- | --- |
| **Invalid registration** | **400 Bad Request**, `detail: "First name is required."` | "Invalid registration fields are rejected. The detail field explains the error." |

**Point to:** `title`, `status`, and `detail` in the error body.

**Say:** "Authentication checks who the caller is. Authorization checks what they may do. We showed 401 for missing credentials, 403 for denied permission, 404 for a missing customer, and 409 for a duplicate username."

### 3:45-4:00 - Hand off to Alexander

**Say:** "That covers user registration and customer-information access. Alexander will now show applications, joint accounts, transactions, and admin account closure."

## Alexander: account features, 4:00-9:30

Use **Project 1 - Accounts and Admin**. Alice (`demo.p1.alice`), Bob (`demo.p1.bob`), and the employee (`demo.p1.staff`) must have been registered using the three setup requests above. Their usernames are fixed; their generated IDs are saved automatically. Each row below gives the exact collection position, saved request to open, HTTP method, full URL, and caller. Start at **request 4** and work down to **request 27**, clicking **Send once** per row. All rows belong to **Project 1 - Accounts and Admin**. The URLs below use `http://localhost:8080` directly; Postman fills only the saved database IDs. All requests in this live account sequence have **no body**; amounts and approval decisions are query parameters in the URL. Repeating a successful money movement changes the expected balances.

### 4:00-4:40 - Apply for personal and joint accounts

#### **POST /api/v1/accounts**

#### **POST /api/v1/accounts/jointapply**

**Send:**

| Collection # | Open this exact saved request | Method and URL | Basic Auth caller | Expected response |
| --- | --- | --- | --- | --- |
| **4** | **Alice applies for a personal account** | **`POST http://localhost:8080/api/v1/accounts`** | `demo.p1.alice` | `200`, `PENDING`, balance `0`; saves `sourceId` |
| **5** | **Alice applies for a joint account with Bob** | **`POST http://localhost:8080/api/v1/accounts/jointapply?jointOwnerUsername=demo.p1.bob`** | `demo.p1.alice` | `200`, `PENDING`, balance `0`; saves `jointId` |
| **6** | **Bob applies for a personal account** | **`POST http://localhost:8080/api/v1/accounts`** | `demo.p1.bob` | `200`, `PENDING`, balance `0`; saves `destinationId` |

The personal applications use `POST /api/v1/accounts`. The joint application uses `POST /api/v1/accounts/jointapply?jointOwnerUsername=demo.p1.bob`, with Alice's Basic Auth credentials.

**Say:**

> My section covers the account endpoints. Alice can apply for a personal account or share an account with another registered customer, Bob. Both applications begin as pending with a zero balance. Bob also needs a personal account so we can demonstrate a transfer between customers.

**Point out:** Generated IDs, `userId` as the original applicant, and `status: PENDING`. A joint account is one shared account and balance, with both users recorded as owners.

### 4:40-5:35 - Approve and deny applications

#### **GET /api/v1/applications**

#### **PUT /api/v1/applications/{accountId}**

#### **POST /api/v1/accounts**

**Send:**

| Collection # | Open this exact saved request | Method and URL | Basic Auth caller | Expected response |
| --- | --- | --- | --- | --- |
| **7** | **Employee lists pending applications** | **`GET http://localhost:8080/api/v1/applications`** | `demo.p1.staff` | `200`; includes the new joint application |
| **8** | **Employee approves joint application** | **`PUT http://localhost:8080/api/v1/applications/{{jointId}}?approve=true`** | `demo.p1.staff` | `200`, joint account becomes `APPROVED` |
| **9** | **Admin approves Alice account** | **`PUT http://localhost:8080/api/v1/applications/{{sourceId}}?approve=true`** | Admin (`{{adminUsername}}`) | `200`, Alice's personal account becomes `APPROVED` |
| **10** | **Admin approves Bob account** | **`PUT http://localhost:8080/api/v1/applications/{{destinationId}}?approve=true`** | Admin (`{{adminUsername}}`) | `200`, Bob's personal account becomes `APPROVED` |
| **11** | **Create application to deny** | **`POST http://localhost:8080/api/v1/accounts`** | `demo.p1.alice` | `200`; creates a separate pending account and saves `deniedId` |
| **12** | **Admin denies application** | **`PUT http://localhost:8080/api/v1/applications/{{deniedId}}?approve=false`** | Admin (`{{adminUsername}}`) | `200`, that separate account becomes `DENIED` |

**Point out:** `GET /api/v1/applications` lists pending applications. The existing review endpoint is `PUT /api/v1/applications/{accountId}?approve=true` to approve and the same endpoint with `approve=false` to deny. It supports both employees and admins in the integrated application.

**Say:**

> Employees can review applications through the endpoint I added. Approval and denial use the same route: true approves, and false denies. Admins can make these decisions too. We approved the three accounts used for transactions and denied a separate application. Only approved accounts can move money.

### 5:35-6:15 - Demonstrate a shared balance

#### **PATCH /api/v1/accounts/{accountId}/deposit**

#### **PATCH /api/v1/accounts/{accountId}/withdraw**

**Send:**

| Collection # | Open this exact saved request | Method and URL | Basic Auth caller | Expected response |
| --- | --- | --- | --- | --- |
| **13** | **Bob deposits into joint account** | **`PATCH http://localhost:8080/api/v1/accounts/{{jointId}}/deposit?amount=15`** | `demo.p1.bob` | `200`, joint balance becomes `15` |
| **14** | **Alice withdraws from shared balance** | **`PATCH http://localhost:8080/api/v1/accounts/{{jointId}}/withdraw?amount=5`** | `demo.p1.alice` | `200`, the same joint balance becomes `10` |

These call `PATCH /api/v1/accounts/{{jointId}}/deposit?amount=15` and `/withdraw?amount=5` with different owners' Basic Auth credentials.

**Say:**

> Bob deposits fifteen dollars, then Alice withdraws five from that same account. The remaining ten dollars belongs to one shared balance. Either owner can transact after approval; joint ownership does not create separate copies of the money.

**Point out:** Both responses have the same account ID even though the caller changes from Bob to Alice.

### 6:15-7:15 - Show admin access and transfers

#### **GET /api/v1/accounts**

#### **PATCH /api/v1/accounts/{accountId}/deposit**

#### **PATCH /api/v1/accounts/{accountId}/withdraw**

#### **PATCH /api/v1/accounts/{accountId}/transfer**

#### **GET /api/v1/customers/{customerId}/accounts**

**Send:**

| Collection # | Open this exact saved request | Method and URL | Basic Auth caller | Expected response |
| --- | --- | --- | --- | --- |
| **15** | **Admin lists all accounts** | **`GET http://localhost:8080/api/v1/accounts`** | Admin (`{{adminUsername}}`) | `200`; includes Alice's and Bob's accounts even though the admin owns neither |
| **16** | **Admin deposits without ownership** | **`PATCH http://localhost:8080/api/v1/accounts/{{sourceId}}/deposit?amount=100`** | Admin (`{{adminUsername}}`) | `200`, Alice's personal balance becomes `100` |
| **17** | **Admin withdraws without ownership** | **`PATCH http://localhost:8080/api/v1/accounts/{{sourceId}}/withdraw?amount=10`** | Admin (`{{adminUsername}}`) | `200`, Alice's personal balance becomes `90` |
| **18** | **Admin transfers across customers** | **`PATCH http://localhost:8080/api/v1/accounts/{{sourceId}}/transfer?toAccountId={{destinationId}}&amount=25`** | Admin (`{{adminUsername}}`) | `200`, empty body; transfers `25` from Alice's personal account to Bob's |
| **19** | **Admin reads Bob accounts and final balances** | **`GET http://localhost:8080/api/v1/customers/{{bobId}}/accounts`** | Admin (`{{adminUsername}}`) | `200`, includes Bob's personal balance `25` and joint balance `10` |

The transfer URL is `PATCH /api/v1/accounts/{{sourceId}}/transfer?toAccountId={{destinationId}}&amount=25`. Bob's account information comes from `GET /api/v1/customers/{{bobId}}/accounts`, a route available to both employees and admins.

**Say:**

> The integrated admin features allow an admin to view and manage all accounts without becoming an owner. Here we deposit one hundred dollars, withdraw ten, and transfer twenty-five to Bob. Alice now has sixty-five in her personal account, Bob has twenty-five in his, and their joint account still has ten. The transfer updates both accounts together.

**Point out:** The transfer's empty response body is expected. The follow-up GET confirms Bob's balance. In the admin-wide list, identify this demo's accounts by their generated IDs; previous rehearsal records may also appear.

### 7:15-8:00 - Reject invalid transactions

#### **PATCH /api/v1/accounts/{accountId}/deposit**

#### **PATCH /api/v1/accounts/{accountId}/withdraw**

**Send:**

| Collection # | Open this exact saved request | Method and URL | Basic Auth caller | Expected response and detail |
| --- | --- | --- | --- | --- |
| **20** | **Unrelated customer cannot deposit** | **`PATCH http://localhost:8080/api/v1/accounts/{{sourceId}}/deposit?amount=1`** | `demo.p1.bob` | `400`, `You can only change your own accounts.` |
| **21** | **Admin cannot deposit negative money** | **`PATCH http://localhost:8080/api/v1/accounts/{{sourceId}}/deposit?amount=-1`** | Admin (`{{adminUsername}}`) | `400`, `Amount must be greater than zero.` |
| **22** | **Admin cannot overdraw** | **`PATCH http://localhost:8080/api/v1/accounts/{{sourceId}}/withdraw?amount=66`** | Admin (`{{adminUsername}}`) | `400`, `Insufficient funds.`; attempts to withdraw `66` from Alice's `65` |

**Say:**

> An unrelated customer cannot change Alice's personal account. Admin access also preserves the banking rules: negative deposits and overdrafts are rejected. These requests leave the balances unchanged. Our account service currently returns 400 for these failures, with a readable explanation.

Do not describe every account permission failure as 403: the inherited ownership and banking checks return 400. The admin-only close operation uses 403 for an authenticated customer or employee; missing credentials return 401.

### 8:00-9:20 - Close an account without losing its record

#### **PATCH /api/v1/accounts/{accountId}/withdraw**

#### **PATCH /api/v1/accounts/{accountId}/close**

#### **PATCH /api/v1/accounts/{accountId}/deposit**

#### **GET /api/v1/accounts/{accountId}/details**

**Send:**

| Collection # | Open this exact saved request | Method and URL | Basic Auth caller | Expected response |
| --- | --- | --- | --- | --- |
| **23** | **Admin cannot close a nonzero balance** | **`PATCH http://localhost:8080/api/v1/accounts/{{sourceId}}/close`** | Admin (`{{adminUsername}}`) | `400`, `An account must have a zero balance before closure.` |
| **24** | **Admin empties account before closure** | **`PATCH http://localhost:8080/api/v1/accounts/{{sourceId}}/withdraw?amount=65`** | Admin (`{{adminUsername}}`) | `200`; withdraws the remaining `65`, leaving balance `0` |
| **25** | **Admin closes via stored procedure** | **`PATCH http://localhost:8080/api/v1/accounts/{{sourceId}}/close`** | Admin (`{{adminUsername}}`) | `200`, status `CLOSED`, balance `0` |
| **26** | **Closed account rejects admin deposit** | **`PATCH http://localhost:8080/api/v1/accounts/{{sourceId}}/deposit?amount=1`** | Admin (`{{adminUsername}}`) | `400`, `Transactions require an approved account.` |
| **27** | **Customer can still read closed history** | **`GET http://localhost:8080/api/v1/accounts/{{sourceId}}/details`** | `demo.p1.alice` | `200`; Alice can still read the same account ID with `CLOSED` and balance `0` |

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

## After rehearsal: reset for the next practice run

These are practice steps, not lines to read during the presentation.

1. Stop sending requests in Postman. The backend can stay running.
2. Open **DBeaver** and connect to the same PostgreSQL database your backend uses (`DB_URL` in `.env`). Use the database connection credentials, not the banking admin login.
3. Open **File > Open File** and select `docs/postman/reset-demo.sql` inside this project.
4. In the SQL editor's connection selector, choose that Project 1 database connection. The script explicitly targets the **project_1** schema.
5. Run **SQL Editor > Execute SQL Script** (**Alt+X**) to execute the entire saved file. Do not replace any SQL lines. The file clears an unfinished transaction first, performs the reset as one atomic operation without temporary tables, and commits it. Use a dedicated reset editor after finishing other SQL work on the connection.
6. In DBeaver's **Output** panel, look for **Demo reset complete: removed_demo_users=5, removed_demo_accounts=4** after a full demo. An empty reset reports **0 and 0**. These counts are a message, not a result grid. A separate "there is no transaction in progress" warning is harmless when no cleanup/commit was needed. Your master admin and unrelated records remain.
7. If execution fails, stop and read the first error. The script refuses unexpected demo identities or accounts shared with non-demo users; do not remove those checks. After correcting the cause, rerun the complete saved file; it clears the failed transaction automatically.
8. Return to Postman and select **Project 1 Demo**. In **Project 1 - Accounts and Admin**, send **Register alice**, **Register bob**, then **Register employee as admin**. Each should return **201 Created**.
9. Start David's section again with **Register customer**. Follow the script in order. Postman replaces the old saved IDs as new records are created; numeric IDs may change after each reset.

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
| **Admin reads joint owners** | `200`; returns the fixed Alice and Bob usernames for `jointId` |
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
- [ ] Run reset-demo.sql after the full rehearsal, then register Alice, Bob, and staff; verify their saved IDs are set.
- [ ] Rehearse Alexander's selected requests exactly once in the documented order; confirm Alice's personal balance is 65 before the final withdrawal, Bob's is 25, and the joint balance is 10.
- [ ] Demonstrate employee approval, admin approval/denial, joint-owner transactions, an admin transfer, rejected transactions, and zero-balance closure with a retained account read.
- [ ] Rehearse once with a timer: David first, Alexander at 4:00, David closing at 9:30. Keep extra Q&A requests outside the 10-minute demonstration.
