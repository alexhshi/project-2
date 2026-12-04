-- Practice reset: open this saved file in DBeaver and run Execute SQL Script (Alt+X).
-- Use a dedicated reset editor: the first command cancels any unfinished transaction
-- on THIS connection, including a failed earlier reset. Finish other SQL work first.
-- Only the five fixed demo identities and their accounts are deleted.
-- The master admin, unrelated records, and ID sequences are preserved.
-- "There is no transaction in progress" is harmless if no cleanup/commit was needed.
-- Look in DBeaver's Output panel for "Demo reset complete" and the removed counts.
ROLLBACK;

-- One atomic operation: no temporary tables or partially completed reset steps.
DO $reset_demo$
DECLARE
    demo_users BIGINT[];
    demo_accounts BIGINT[];
    removed_users INTEGER;
    removed_accounts INTEGER;
BEGIN
    IF to_regclass('project_1.bank_users') IS NULL
       OR to_regclass('project_1.bank_accounts') IS NULL
       OR to_regclass('project_1.bank_account_owners') IS NULL THEN
        RAISE EXCEPTION 'Project 1 tables are missing; reset cancelled.';
    END IF;

    LOCK TABLE project_1.bank_users, project_1.bank_accounts,
               project_1.bank_account_owners IN SHARE ROW EXCLUSIVE MODE;

    -- Refuse to delete a reserved username if it is not the expected demo identity.
    IF EXISTS (
        SELECT 1 FROM project_1.bank_users u
        JOIN (VALUES
            ('demo.p1.customer', 'CUSTOMER', 'postman@example.com', 'Postman', 'Customer'),
            ('demo.p1.employee', 'EMPLOYEE', 'postman.staff@example.com', 'Postman', 'Employee'),
            ('demo.p1.alice', 'CUSTOMER', 'alice.postman@example.com', 'Alice', 'Postman'),
            ('demo.p1.bob', 'CUSTOMER', 'bob.postman@example.com', 'Bob', 'Postman'),
            ('demo.p1.staff', 'EMPLOYEE', 'staff.postman@example.com', 'Staff', 'Postman')
        ) AS e(username, role, email, first_name, last_name) ON e.username = u.username
        WHERE u.role IS DISTINCT FROM e.role OR u.email IS DISTINCT FROM e.email
           OR u.first_name IS DISTINCT FROM e.first_name OR u.last_name IS DISTINCT FROM e.last_name
    ) THEN
        RAISE EXCEPTION 'A reserved demo username has unexpected user details; reset cancelled.';
    END IF;

    SELECT coalesce(array_agg(id), ARRAY[]::BIGINT[]) INTO demo_users
    FROM project_1.bank_users
    WHERE username IN ('demo.p1.customer', 'demo.p1.employee', 'demo.p1.alice',
                       'demo.p1.bob', 'demo.p1.staff');

    SELECT coalesce(array_agg(a.id), ARRAY[]::BIGINT[]) INTO demo_accounts
    FROM project_1.bank_accounts a
    WHERE a.user_id = ANY(demo_users)
       OR EXISTS (SELECT 1 FROM project_1.bank_account_owners o
                  WHERE o.account_id = a.id AND o.user_id = ANY(demo_users));

    -- Refuse any account with an applicant or owner outside the fixed demo group.
    IF EXISTS (
        SELECT 1 FROM project_1.bank_accounts a
        WHERE a.id = ANY(demo_accounts) AND NOT (a.user_id = ANY(demo_users))
    ) OR EXISTS (
        SELECT 1 FROM project_1.bank_account_owners o
        WHERE o.account_id = ANY(demo_accounts) AND NOT (o.user_id = ANY(demo_users))
    ) THEN
        RAISE EXCEPTION 'A demo account has a non-demo applicant or owner; reset cancelled.';
    END IF;

    DELETE FROM project_1.bank_account_owners WHERE account_id = ANY(demo_accounts);
    DELETE FROM project_1.bank_accounts WHERE id = ANY(demo_accounts);
    GET DIAGNOSTICS removed_accounts = ROW_COUNT;
    DELETE FROM project_1.bank_users WHERE id = ANY(demo_users);
    GET DIAGNOSTICS removed_users = ROW_COUNT;

    RAISE NOTICE 'Demo reset complete: removed_demo_users=%, removed_demo_accounts=%',
                 removed_users, removed_accounts;
END
$reset_demo$;

-- Also finish the reset when DBeaver is in manual-commit mode.
COMMIT;
