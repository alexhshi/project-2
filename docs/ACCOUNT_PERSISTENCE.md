# Account persistence

Both user and account persistence now use Spring Data JPA through the datasource in `src/main/resources/application.yml`. `.env` supplies the referenced credentials. Spring manages the connection pool and transactions; the application no longer uses `ConnectionFactory`, `JdbcConnectionFactory`, or `DatabaseConfig`.

## Structure

- `AccountEntity` maps `bank_accounts`, retaining the original applicant's scalar `userId` for compatibility. A lazy, unidirectional owners collection maps the existing `bank_account_owners` table. There is no cascade to users and no reverse account collection on `UserEntity`.
- `AccountRepository extends JpaRepository<AccountEntity, Long>` supplies persistence, ownership queries, pending-application queries, and pessimistic row locks.
- `JpaAccountDao implements AccountDao` preserves the existing banking service interface. It persists personal/joint applications, reviews, and money operations without handwritten JDBC connection management or row mapping.
- `BankingService` is a Spring-managed service. Read operations use read-only transactions; applications, decisions, and money operations use write transactions. Existing role/ownership/amount checks remain in place.

The existing SQL tables and columns support this mapping; no new schema migration is required for this change. Hibernate continues to validate the schema instead of creating or modifying it at startup.

## Transaction and concurrency behavior

Application creation saves the account and its owner links in one transaction. Failed joint-owner validation leaves neither an account nor partial ownership links.

Money writes and application decisions lock the account and refresh its state before rechecking mutable balances/statuses. Refreshing is necessary when the surrounding service transaction read an entity before a competing transaction committed. Transfers lock the lower account ID first in either direction, recheck approval/funds/balance limits, and update both balances in one transaction. JPA flush failures roll back both updates.

The optional historical stored procedure is not invoked by the JPA implementation. Joint applications use the mapped ownership collection directly; the assignment's stored-procedure stretch goal remains optional.

## Verification and remaining work

`mvn clean verify` passed 105 tests with 100% service line coverage. Eleven new persistence integration tests use H2 in PostgreSQL compatibility mode and cover ownership, invalid applications, decisions, service permissions, invalid amounts, transfers, rollback on a destination write failure, participation in an outer transaction, competing withdrawals, opposite transfers, and stale entity refresh. Automated tests do not contact RDS.

A separate Spring Boot startup check successfully validated the user, account, and ownership mappings against the configured RDS schema with employee bootstrap disabled. Archived sources and all three inherited Java scripts also compiled separately. Live PostgreSQL transaction/concurrency testing and HTTP/Postman verification remain pending.

Account REST controllers, account request/response DTOs, admin account operations, cancellation, and account Postman requests remain to be implemented. The migrated service preserves the existing customer/employee role rules; adding the ADMIN enum does not grant account-management privileges automatically.

The old connection configuration, JDBC DAOs, and console controller are archived outside the Maven source tree under [scripts/legacy](../scripts/legacy/README.md). The inherited console smoke/presentation scripts remain historical references rather than REST acceptance tests.
