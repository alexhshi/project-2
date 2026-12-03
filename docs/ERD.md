# Banking database ERD

This diagram shows the tables in [schema.sql](../src/main/resources/db/schema.sql)
and the application's rule that every account has at least one ownership record.
All columns are required (`NOT NULL`). `PK` means primary key, `FK` means foreign key,
and `UK` means unique key. Column sizes and allowed values appear in the field notes.

The Java classes in `org.example.entity` represent the database records:

| Java type | Database mapping |
|---|---|
| [`UserEntity`](../src/main/java/org/example/entity/UserEntity.java) | A row in `bank_users`, for a customer, employee, or admin |
| [`BankAccountEntity`](../src/main/java/org/example/entity/BankAccountEntity.java) | A row in `bank_accounts`, including its applicant, balance, and status |
| `Role` | Enum matching the values in `bank_users.role` |
| `AccountStatus` | Enum matching the values in `bank_accounts.status` |

`bank_account_owners` is the join table for the JPA owners collection on
`BankAccountEntity`; it does not have a separate Java entity class. Spring Data JPA
repositories persist the entities and their ownership links.

```mermaid
erDiagram
    bank_users ||..o{ bank_accounts : applies_for
    bank_users ||--o{ bank_account_owners : holds
    bank_accounts ||--|{ bank_account_owners : has

    bank_users {
        BIGSERIAL id PK
        VARCHAR username UK "50 characters"
        VARCHAR password_hash "255 characters; salted password hash"
        VARCHAR first_name "100 characters"
        VARCHAR last_name "100 characters"
        VARCHAR email "254 characters"
        VARCHAR role "20 characters; CUSTOMER, EMPLOYEE, or ADMIN"
    }

    bank_accounts {
        BIGSERIAL id PK
        BIGINT user_id FK "Original applicant; references bank_users.id"
        NUMERIC balance "Precision 19, scale 2; default 0.00"
        VARCHAR status "20 characters; PENDING, APPROVED, DENIED, or CLOSED"
    }

    bank_account_owners {
        BIGINT account_id PK, FK "References bank_accounts.id"
        BIGINT user_id PK, FK "References bank_users.id"
    }
```

The ownership table is required for **every account**, including single-owner accounts.
The two relationships above have different minimums:

| Relationship | Meaning |
|---|---|
| User to ownership records: `o{` | Zero or many. A customer can register before applying for an account; employees can also have no ownership records. |
| Account to ownership records: `\|{` | One or many. Every valid account has at least one owner; a joint account has multiple owners. |

The account's one-owner minimum is an **application rule** enforced by creating the
account and its ownership links in the same Java transaction. SQL foreign keys ensure
that every ownership record points to an existing account and user, but do not by
themselves require every account to have an ownership record. The diagram shows the
intended valid application state rather than that weaker database-only minimum.

A user can own **zero or many accounts**, and an account can be shared by **multiple users**.
`bank_account_owners` links each account to its owners. The composite primary key prevents
the same customer from being added twice to one account. The application creates at least
one owner for every new account and two owners for a new joint account.

`bank_accounts.user_id` identifies the original applicant. It remains present for existing
accounts, while access to an account is checked against `bank_account_owners`. The schema
script backfills existing applicants into the ownership table without changing balances.

## How single and joint accounts are represented

Both use **one `bank_accounts` row and one `BankAccountEntity`**. Count the ownership
rows for that account ID to understand its ownership type:

| Ownership rows for the account | Meaning |
|---|---|
| 1 | Single account: one customer owns it |
| 2 or more | Joint account: multiple customers own the same account |

The banking service's joint-application flow creates exactly two owners: the applicant
and the other registered customer. The schema can hold additional distinct owners.
An account with no ownership links would be incomplete application data; the
creation transactions insert the account and its ownership links together.

This example shows one single account and one joint account. Each middle box is
one row in `bank_account_owners`; Alice owns both accounts, and Bob shares account 202:

```mermaid
flowchart LR
    A101["Account 101: SINGLE<br/>Balance: 50.00"] --> O101["account_id: 101<br/>user_id: 1"]
    A202["Account 202: JOINT<br/>Shared balance: 100.00"] --> O202A["account_id: 202<br/>user_id: 1"]
    A202 --> O202B["account_id: 202<br/>user_id: 2"]
    O101 --> ALICE["User 1: Alice"]
    O202A --> ALICE
    O202B --> BOB["User 2: Bob"]
```

Account 202 has **one shared balance of 100.00**, accessible to either owner after
approval. It is not a separate account or balance for each owner.

`SINGLE` and `JOINT` above are explanatory labels derived from ownership, not
stored columns or a separate Java account class. Ownership links are the source
of truth, so a separate `is_joint` flag would duplicate that information.

Ownership type and application status are separate concepts. `AccountStatus`
contains `PENDING`, `APPROVED`, `DENIED`, and `CLOSED`; a joint account can have any of those
statuses. The account's `user_id` still identifies only its original applicant.

Customers, employees, and admins share `bank_users`; `role` distinguishes them. The service layer
allows customers to apply for accounts. The foreign key itself references any existing user.

The master admin configured in `.env` is also a `bank_users` row with role
`ADMIN`; it does not require a separate entity or table. Opt-in startup bootstrap creates
that initial admin when needed, and its application password is stored as a hash.

Account applications are stored as `bank_accounts` rows with a `PENDING` status, which is
the default. An employee or admin can approve or deny a pending application.

A joint application names another registered customer. Once approved, either owner can
deposit, withdraw, or transfer from the shared account. An unrelated customer cannot change it.

`BankingService.applyForJointAccount()` adds both owners to the JPA entity before
saving it through `BankAccountRepository`. The account and its ownership links are
created in the same Spring-managed transaction; no stored procedure is called.

Admins can manage all accounts without owning them. Closure requires zero balance and
retains the account and ownership rows with `CLOSED` status. `BankingService.closeAccount()`
invokes the PostgreSQL `close_bank_account` procedure in the same transaction, then refreshes
the managed entity. Closed accounts remain readable but cannot transact or be reopened.

The schema also enforces these rules:

- Usernames are lowercase, trimmed, nonempty, and unique.
- Balances cannot be negative.
- Pending, denied, and closed accounts must have a zero balance.
- Roles and account statuses must match the values shown in the diagram.
