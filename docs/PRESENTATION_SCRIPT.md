# David's five-minute banking presentation

Follow these numbered steps. Register **one employee and one customer live**;
Taylor is prefilled to save time. Setup and the build happen before presenting.
The master password below is a placeholder. Use your local `.env` value.
Keep these notes off the shared screen while entering private application credentials.

Paste **one field at a time** at its matching prompt, then press Enter. Passwords
are hidden in Windows Terminal: nothing appears while typing or pasting.
Blocks marked **Expected result** are output, not input. Use actual numeric IDs
from the screen wherever these notes say A, D, or J.

## Before the presentation: reset and open the app

Open Windows Terminal/PowerShell. Change to your project folder:

```powershell
cd "E:\Coding stuff\Revature Paid Training\project_0"
```

If the demo is already prepared, skip the build and reset below and go straight
to **Start the application**. Otherwise, exit the banking app before resetting.

Build:

```powershell
mvn verify
```

Expected: `BUILD SUCCESS`. Then prepare Taylor and remove the previous demo run:

```powershell
java -cp target/project_0-1.0-SNAPSHOT.jar scripts/ResetPresentation.java
```

Expected: only `present.taylor` is prepared, with one PENDING application at $0.
The employee and David usernames are available for live registration.
Record Taylor's printed application ID as **D = ____**.
Always use **D from your latest reset output**. The reset deletes previous demo
records and creates Taylor's application again, so its ID can increase even
though the old accounts, balances, and approval decisions have been cleared.

**Start the application: copy and paste this whole block at the PowerShell prompt.**
If the banking app is already running, exit it first.

```powershell
cd "E:\Coding stuff\Revature Paid Training\project_0"
cls
java -jar target/project_0-1.0-SNAPSHOT.jar
```

Expected: `Welcome to Console Bank` and the home menu.
Before starting the presentation, log in as the master:

**Home menu choice:**

```text
2
```

**Master username:**

```text
master.employee
```

**Master password:**

```text
your_master_employee_password
```

**Expected result:**

```text
Welcome, Master.
Employee menu
```

Leave the employee menu ready, then start presenting.

**ID worksheet:** D (Taylor pending) = ____; A (David personal) = ____; J (joint) = ____; C (David customer ID) = ____.

## Step 1. Introduce the app and create an employee

**Say:**

> This is my Java console banking app, using JDBC and PostgreSQL on AWS RDS. I will create an employee and a customer, review account applications, and demonstrate transactions and persistence.

**Employee menu choice:**

```text
6
```

**Username:**

```text
present.employee
```

**Password:**

```text
PresentBank2026!
```

**First name:**

```text
Presentation
```

**Last name:**

```text
Employee
```

**Email:**

```text
staff.presentation@example.com
```

**Expected result:**

```text
Created employee login for present.employee.
```

**Employee menu choice: log out:**

```text
0
```

**Expected result:**

```text
Logged out.

1. Register as a customer
2. Log in
0. Exit
```

## Step 2. Register your customer, David

**Home menu choice:**

```text
1
```

**Username:**

```text
present.david
```

**Password:**

```text
PresentBank2026!
```

**First name:**

```text
David
```

**Last name:**

```text
Presenter
```

**Email:**

```text
david.presentation@example.com
```

**Expected result:**

```text
Created customer login for present.david.
```

Registration returns to the home menu.

## Step 3. Log in as David and apply for a personal account

**Home menu choice:**

```text
2
```

**Username:**

```text
present.david
```

**Password:**

```text
PresentBank2026!
```

**Expected result:**

```text
Welcome, David.
```

**Customer menu choice:**

```text
2
```

**Expected result:**

```text
Application submitted for account #<A>. An employee must approve it before transactions are available.
```

Record the actual account ID as **A**. It is PENDING at $0.00.

## Step 4. Apply for a joint account with prefilled Taylor

**Customer menu choice:**

```text
6
```

**Other customer's existing username:**

```text
present.taylor
```

**Expected result:**

```text
Joint application submitted for account #<J>. An employee must approve it before either customer can make transactions.
```

Record the actual account ID as **J**. It is PENDING at $0.00.

**Say:**

> Joint accounts share one balance. Java calls my PostgreSQL stored procedure to add the second owner.

**Customer menu choice: log out:**

```text
0
```

**Expected result:**

```text
Logged out.
```

## Step 5. Log in as your new employee and show customer information

**Home menu choice:**

```text
2
```

**Username:**

```text
present.employee
```

**Password:**

```text
PresentBank2026!
```

**Expected result:**

```text
Welcome, Presentation.
```

**Employee menu choice: view customers:**

```text
1
```

**Expected result:**

```text
Customer #<customer ID> | present.david | David Presenter | david.presentation@example.com
```

Taylor and any unrelated customers also appear. Record the number beside
`present.david` as **C = ____**. C is David's customer ID, distinct from account IDs A and J.

**Employee menu choice: view a customer's accounts:**

```text
2
```

**Customer ID:** enter numeric **C** from the customer list.

**Expected result:**

```text
Account #<A> | Applicant #<C> | Owners: present.david | PENDING | Balance: $0.00
Account #<J> | Applicant #<C> | Owners: present.david, present.taylor | PENDING | Balance: $0.00
```

This shows David's personal and joint accounts, including their owners, statuses,
and balances. Stay in the employee menu for the next action.

**Employee menu choice: pending applications:**

```text
3
```

**Expected result:**

```text
Account #<D> | Applicant #<Taylor ID> | Owners: present.taylor | PENDING | Balance: $0.00
Account #<A> | Applicant #<David ID> | Owners: present.david | PENDING | Balance: $0.00
Account #<J> | Applicant #<David ID> | Owners: present.david, present.taylor | PENDING | Balance: $0.00
```

**Say:**

> Employees can view customer details, account balances, and pending applications, then approve or deny them.

## Step 6. Approve David's two applications

**Employee menu choice:**

```text
4
```

**Pending account ID:** enter numeric **A**.

**Expected result:**

```text
Account #<A> is APPROVED.
```

**Employee menu choice:**

```text
4
```

**Pending account ID:** enter numeric **J**.

**Expected result:**

```text
Account #<J> is APPROVED.
```

## Step 7. Deny Taylor's separate application and log out

**Employee menu choice:**

```text
5
```

**Pending account ID:** enter numeric **D**.

**Expected result:**

```text
Account #<D> is DENIED.
```

**Employee menu choice: log out:**

```text
0
```

**Expected result:**

```text
Logged out.
```

## Step 8. Log back in as David

**Home menu choice:**

```text
2
```

**Username:**

```text
present.david
```

**Password:**

```text
PresentBank2026!
```

**Expected result:**

```text
Welcome, David.
```

## Step 9. Deposit $100 into A

**Customer menu choice:**

```text
3
```

**Account ID:** enter numeric **A**.

**Amount:**

```text
100.00
```

**Expected result:**

```text
Deposit complete. Balance: $100.00
```

## Step 10. Withdraw $25 from A

**Customer menu choice:**

```text
4
```

**Account ID:** enter numeric **A**.

**Amount:**

```text
25.00
```

**Expected result:**

```text
Withdrawal complete. Balance: $75.00
```

## Step 11. Transfer $20 from A to J

**Customer menu choice:**

```text
5
```

**Your source account ID:** enter numeric **A**.

**Recipient account ID:** enter numeric **J**.

**Amount:**

```text
20.00
```

**Expected result:**

```text
Transferred $20.00 from account #<A> to account #<J>.
```

**Say:**

> Transfers update both balances in one database transaction.

## Step 12. Reject an overdraft and show unchanged balances

**Customer menu choice:**

```text
4
```

**Account ID:** enter numeric **A**.

**Amount:**

```text
999.00
```

**Expected result:**

```text
Insufficient funds.
```

**Customer menu choice: view accounts:**

```text
1
```

**Expected result:**

```text
Account #<A> | Applicant #<David ID> | Owners: present.david | APPROVED | Balance: $55.00
Account #<J> | Applicant #<David ID> | Owners: present.david, present.taylor | APPROVED | Balance: $20.00
```

**Say:**

> The overdraft was rejected, leaving both balances unchanged.

## Step 13. Exit and restart the app

**Customer menu choice: log out:**

```text
0
```

**Expected result:**

```text
Logged out.
```

**Home menu choice: exit:**

```text
0
```

**Expected result:**

```text
Goodbye.
```

**Run in the same PowerShell terminal:**

```powershell
java -jar target/project_0-1.0-SNAPSHOT.jar
```

**Expected result:**

```text
Welcome to Console Bank
```

## Step 14. Log in as Taylor and show persistence and shared access

**Home menu choice:**

```text
2
```

**Username:**

```text
present.taylor
```

**Password:**

```text
PresentBank2026!
```

**Expected result:**

```text
Welcome, Taylor.
```

**Customer menu choice: view accounts:**

```text
1
```

**Expected result:**

```text
Account #<D> | Applicant #<Taylor ID> | Owners: present.taylor | DENIED | Balance: $0.00
Account #<J> | Applicant #<David ID> | Owners: present.david, present.taylor | APPROVED | Balance: $20.00
```

David's personal account A does not appear in Taylor's list.

**Say:**

> After restarting, Taylor sees the same shared twenty-dollar balance saved in RDS. The app uses controller, service, and repository layers, and implements both stretch goals: joint accounts and a stored procedure called from Java. My service tests use JUnit and Mockito.

Leave this list visible for questions. To stay within five minutes, keep narration
to the short lines above. Extra validations and Taylor's
withdrawal can wait until questions.

## Reset before practicing again

Exit the app, run the reset command from the setup section, and record the new D.
It removes the three named demo identities and their exclusively owned accounts,
then prepares Taylor again. It preserves the master, sample customers, other data,
and ID sequences. An identity mismatch or joint account with an outside customer
cancels the reset. DBeaver users can instead execute the entire
[reset-presentation.sql](../src/main/resources/db/reset-presentation.sql); run
`ROLLBACK;` if its editor remains in a failed transaction.

## Rehearsal and balance checkpoints

The [automated rehearsal](../scripts/RdsPresentationRehearsal.java) follows the
same registrations, banking operations, and restart in an isolated RDS schema.
It removes its test schema and temporary credentials afterward.

```powershell
java -cp target/project_0-1.0-SNAPSHOT.jar scripts/RdsPresentationRehearsal.java
```

| Checkpoint | Personal A | Joint J |
|---|---:|---:|
| Approved | $0.00 | $0.00 |
| Deposit | $100.00 | $0.00 |
| Withdrawal | $75.00 | $0.00 |
| Transfer | $55.00 | $20.00 |
| Rejected overdraft | $55.00 | $20.00 |
| Restart | $55.00 | $20.00 |

## Answers for questions

| If asked | Answer |
|---|---|
| Three layers? | Controller reads input; services enforce rules; JDBC DAOs run SQL and transactions. |
| Joint accounts? | Ownership links point to one account and one shared balance. |
| Stored procedure? | `bank_add_joint_owner` validates and adds the second owner. |
| Password storage? | Salted PBKDF2 hashes, verified at login. |
| Transfer safety? | Lock and validate both accounts; commit together or roll back. |
| Coverage report? | `target/site/jacoco/index.html`; run `mvn verify` for current results. |
