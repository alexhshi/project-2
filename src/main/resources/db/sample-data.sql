-- Optional practice data: run AFTER schema.sql in the application's database/schema.
-- These are fictional application logins, not PostgreSQL or master credentials.
-- Both use the demo password SampleBank2026!, stored below only as salted PBKDF2 hashes.
-- Re-running preserves existing sample logins, accounts, passwords, and balances.
-- No present.* logins are created here: reset-presentation.sql prepares the demo logins.
BEGIN;
SET LOCAL lock_timeout = '10s';
LOCK TABLE bank_users, bank_accounts, bank_account_owners IN SHARE ROW EXCLUSIVE MODE;

DO $seed$
DECLARE
    sample_user_id BIGINT;
BEGIN
    -- Refuse a username collision rather than modifying an unrelated customer.
    IF EXISTS (
        SELECT 1 FROM bank_users u
        JOIN (VALUES
            ('sample.ava', 'Ava', 'Morgan', 'ava.sample@example.com'),
            ('sample.noah', 'Noah', 'Reed', 'noah.sample@example.com')
        ) AS expected(username, first_name, last_name, email) ON expected.username = u.username
        WHERE u.role <> 'CUSTOMER' OR u.first_name <> expected.first_name
           OR u.last_name <> expected.last_name OR u.email <> expected.email
    ) THEN
        RAISE EXCEPTION 'Sample username collision: no sample data was changed.';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM bank_users WHERE username = 'sample.ava') THEN
        INSERT INTO bank_users (username, password_hash, first_name, last_name, email, role)
        VALUES ('sample.ava',
            'pbkdf2_sha256$210000$sQkhbDG/Y6oGz5Lvue1JqA==$BIb3tFt8HT3xnFQGYSVxk2rXWIaUnqPkcC8XZ7PUf9w=',
            'Ava', 'Morgan', 'ava.sample@example.com', 'CUSTOMER')
        RETURNING id INTO sample_user_id;

        WITH created_accounts AS (
            INSERT INTO bank_accounts (user_id, balance, status)
            VALUES (sample_user_id, 1250.00, 'APPROVED'), (sample_user_id, 0.00, 'PENDING')
            RETURNING id
        )
        INSERT INTO bank_account_owners (account_id, user_id)
        SELECT id, sample_user_id FROM created_accounts;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM bank_users WHERE username = 'sample.noah') THEN
        INSERT INTO bank_users (username, password_hash, first_name, last_name, email, role)
        VALUES ('sample.noah',
            'pbkdf2_sha256$210000$MdeCFvV0WoEPRFUTwCDsBg==$ZWhlUzwl2dql2xDr6KzmX1XwOWxfTfDAo//LoJfikWM=',
            'Noah', 'Reed', 'noah.sample@example.com', 'CUSTOMER')
        RETURNING id INTO sample_user_id;

        WITH created_accounts AS (
            INSERT INTO bank_accounts (user_id, balance, status)
            VALUES (sample_user_id, 500.00, 'APPROVED'), (sample_user_id, 0.00, 'DENIED')
            RETURNING id
        )
        INSERT INTO bank_account_owners (account_id, user_id)
        SELECT id, sample_user_id FROM created_accounts;
    END IF;

    RAISE NOTICE 'Sample customers ready: sample.ava and sample.noah. Existing sample balances preserved.';
END;
$seed$;
COMMIT;

-- Show generated IDs; do not assume that IDs start at 1.
SELECT u.username, a.id AS account_id, a.status, a.balance
FROM bank_users u JOIN bank_accounts a ON a.user_id = u.id
WHERE u.username IN ('sample.ava', 'sample.noah')
ORDER BY u.username, a.id;
