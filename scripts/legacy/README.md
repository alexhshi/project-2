# Project 0 JDBC references

The former connection configuration, JDBC DAOs, and console controller live in `src/` here for reference. Maven does not compile or package this directory. Project 1 uses Spring Boot's YAML-configured datasource and Spring Data JPA for both users and accounts.

The inherited `scripts/RdsBankingSmokeTest.java`, `RdsPresentationRehearsal.java`, and `ResetPresentation.java` depend on these archived classes. Their original executable-JAR commands are historical; use the Project 0 checkout for the original console demonstration. These scripts do not validate the current REST application.

For maintenance of an inherited script against the current classes, build the application and compile the archive separately from the project root:

```powershell
mvn package dependency:build-classpath "-Dmdep.outputFile=target/dependency-classpath.txt"
$legacyClasspath = "target/classes;" + (Get-Content target/dependency-classpath.txt -Raw).Trim()
$legacySources = (Get-ChildItem scripts/legacy/src -Recurse -Filter *.java).FullName
javac --release 17 -cp $legacyClasspath -d target/legacy-classes $legacySources
```

Add `target/legacy-classes` to that classpath when running a legacy script. Legacy smoke and presentation scripts write to the configured database; they are not part of the normal build or Project 1 startup.
