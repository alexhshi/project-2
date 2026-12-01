-- Run manually against the intended Project 1 schema when upgrading an existing database.
-- The transaction preserves the old constraint if adding the replacement fails.
BEGIN;
ALTER TABLE bank_users DROP CONSTRAINT IF EXISTS bank_users_role_valid;
ALTER TABLE bank_users ADD CONSTRAINT bank_users_role_valid
    CHECK (role IN ('CUSTOMER', 'EMPLOYEE', 'ADMIN'));
COMMIT;
