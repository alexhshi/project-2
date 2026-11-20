-- Run as a complete SQL SCRIPT in DBeaver, in the application's database/schema.
-- EXIT the banking application first, so no deleted login remains active in memory.
-- Replaces ONLY the three named presentation logins and their exclusively owned accounts.
-- Includes approved/funded/denied accounts: presentation balances are practice money.
-- Preserves the master employee, sample.* customers, other users, tables, and procedures.
-- Does not reset ID sequences. Copy NEW generated IDs on your next walkthrough.
-- Prepares only Taylor and a pending application; create the employee and David live.
-- Taylor uses PresentBank2026! (a salted PBKDF2 hash is stored below).
BEGIN;
SET LOCAL lock_timeout = '10s';
LOCK TABLE bank_users, bank_accounts, bank_account_owners IN SHARE ROW EXCLUSIVE MODE;

DO $reset$
DECLARE
    presentation_user_ids BIGINT[];
    presentation_account_ids BIGINT[];
    removed_users INTEGER;
    removed_accounts INTEGER;
    partner_id BIGINT;
    seeded_account_id BIGINT;
BEGIN
    -- Do not delete a matching username if its role or email differs from the script.
    IF EXISTS (
        SELECT 1 FROM bank_users u
        JOIN (VALUES
            ('present.employee', 'EMPLOYEE', 'staff.presentation@example.com'),
            ('present.taylor', 'CUSTOMER', 'taylor.presentation@example.com'),
            ('present.david', 'CUSTOMER', 'david.presentation@example.com')
        ) AS expected(username, role, email) ON expected.username = u.username
        WHERE u.role <> expected.role OR u.email <> expected.email
    ) THEN
        RAISE EXCEPTION 'Presentation identity differs from the walkthrough. Reset cancelled; no data deleted.';
    END IF;

    SELECT COALESCE(array_agg(id), ARRAY[]::BIGINT[]) INTO presentation_user_ids
    FROM bank_users WHERE username IN ('present.employee', 'present.taylor', 'present.david');

    SELECT COALESCE(array_agg(a.id), ARRAY[]::BIGINT[]) INTO presentation_account_ids
    FROM bank_accounts a
    WHERE a.user_id = ANY(presentation_user_ids)
       OR EXISTS (SELECT 1 FROM bank_account_owners o
                  WHERE o.account_id = a.id AND o.user_id = ANY(presentation_user_ids));

    -- A joint account involving an outside customer must be reviewed manually.
    -- Cancel the WHOLE reset instead of affecting that customer's account or balance.
    IF EXISTS (SELECT 1 FROM bank_accounts
               WHERE id = ANY(presentation_account_ids) AND NOT (user_id = ANY(presentation_user_ids)))
       OR EXISTS (SELECT 1 FROM bank_account_owners
                  WHERE account_id = ANY(presentation_account_ids) AND NOT (user_id = ANY(presentation_user_ids))) THEN
        RAISE EXCEPTION 'A presentation account involves another customer. Reset cancelled; no data deleted.';
    END IF;

    -- Remove foreign-key children first, then their accounts, then the three logins.
    DELETE FROM bank_account_owners WHERE account_id = ANY(presentation_account_ids);
    DELETE FROM bank_accounts WHERE id = ANY(presentation_account_ids);
    GET DIAGNOSTICS removed_accounts = ROW_COUNT;
    DELETE FROM bank_users WHERE id = ANY(presentation_user_ids);
    GET DIAGNOSTICS removed_users = ROW_COUNT;
    INSERT INTO bank_users (username, password_hash, first_name, last_name, email, role)
    VALUES ('present.taylor',
        'pbkdf2_sha256$210000$JBNU1vENLZPJBoodgrmZYg==$5m4NkgnBiU7RFXwR/BdZxUGEZ0hFIHKF78g2YmtD3QI=',
        'Taylor', 'Partner', 'taylor.presentation@example.com', 'CUSTOMER')
    RETURNING id INTO partner_id;

    INSERT INTO bank_accounts (user_id, balance, status)
    VALUES (partner_id, 0.00, 'PENDING') RETURNING id INTO seeded_account_id;
    INSERT INTO bank_account_owners VALUES (seeded_account_id, partner_id);

    RAISE NOTICE 'Presentation ready: replaced % old logins and % accounts; prepared Taylor and 1 pending application.', removed_users, removed_accounts;
END;
$reset$;
COMMIT;

-- Expected: 1 login (Taylor), 1 pending account, 1 owner link.
SELECT
    (SELECT count(*) FROM bank_users
     WHERE username IN ('present.employee', 'present.taylor', 'present.david')) AS presentation_logins_ready,
    (SELECT count(*) FROM bank_accounts a JOIN bank_users u ON u.id = a.user_id
     WHERE u.username IN ('present.employee', 'present.taylor', 'present.david')) AS presentation_accounts_ready,
    (SELECT count(*) FROM bank_account_owners o JOIN bank_users u ON u.id = o.user_id
     WHERE u.username IN ('present.employee', 'present.taylor', 'present.david')) AS presentation_owner_links_ready;

-- Copy the current numeric IDs into the walkthrough before starting the timer.
SELECT 'D' AS demo_label,
       a.id AS account_id, u.username, a.status, a.balance
FROM bank_accounts a JOIN bank_users u ON u.id = a.user_id
WHERE u.username IN ('present.taylor', 'present.david')
ORDER BY a.id;
