# Presentation rehearsal results

Verified 2026-11-20T14:00:10.581274800Z against the configured RDS database in an isolated temporary schema.

The current numbered guide registers one employee and David live. Only Taylor and a pending application are prepared beforehand. The master login is setup before presenting.

| Check | Result |
|---|---|
| Rehearsal scope | all demo writes use a temporary schema |
| Live registrations | one employee and one customer created through console |
| Employee customer account lookup | David's personal and joint accounts; PENDING at 0.00 |
| Joint application and employee decisions | J APPROVED; D DENIED |
| Deposit and withdrawal | A=100.00 then 75.00 |
| Transfer and overdraft rejection | A=55.00; J=20.00; rejected request changes neither |
| Saved PostgreSQL records | 4 users; 3 accounts; 4 owner links; D=0.00/A=55.00/J=20.00 |
| Actual JVM restart | A=55.00; J=20.00; owners preserved |
| Saved PostgreSQL records | 4 users; 3 accounts; 4 owner links; D=0.00/A=55.00/J=20.00 |
| Reset guards | identity collision and outside owner cancel reset |
| Repeated reset | Taylor and one pending account; master preserved |
| Immediate cleanup | schema, records, fixture credentials, and owned marker removed |

The two actual application processes exited successfully. The second process logged in as Taylor and showed the persisted $20 joint balance without exposing David's personal account. Final balances were A = $55 and J = $20.

Reset checks deliberately introduced an identity collision and an outside owner in the temporary schema; both resets were refused and the funded account was preserved. Repeated valid resets prepared only Taylor and one pending account, while preserving the fixture master.

The temporary schema, test records, credential file, directory, and recovery marker were removed. Normal application data was outside the rehearsal schema.

This verifies behavior, expected output, and cleanup. Manual presentation speed depends on practice; the guide omits repeated demonstrations and performs setup before presenting.

Sanitized reports are in `target/presentation-rehearsal-result.json` and `target/presentation-rehearsal-console.txt`. Run the rehearsal again with:

```powershell
java -cp target/project_0-1.0-SNAPSHOT.jar scripts/RdsPresentationRehearsal.java
```
