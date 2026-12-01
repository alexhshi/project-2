# Project 0 JDBC references

The former connection configuration, JDBC DAOs, and console controller live in `src/` here for reference. Maven does not compile or package this directory. Project 1 uses Spring Boot's YAML-configured datasource and Spring Data JPA for both users and accounts.

The inherited `scripts/RdsBankingSmokeTest.java`, `RdsPresentationRehearsal.java`, and `ResetPresentation.java` depend on these archived classes. Their original executable-JAR commands are historical; use the Project 0 checkout for the original console demonstration. These scripts do not validate the current REST application.

These snapshots and inherited scripts depend on the former DAO interfaces and service constructors. Project 1 services now inject Spring Data repositories directly, so the legacy sources are not compatible with the current application classes. Use a Project 0 checkout to build or run the historical console tooling.

Legacy smoke and presentation scripts write to their configured database; they are not part of the normal build or Project 1 startup.
