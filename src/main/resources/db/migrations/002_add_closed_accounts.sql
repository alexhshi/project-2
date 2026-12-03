-- Run in the intended Project 1 schema. Retains all account rows, balances and ownership links.
BEGIN;
ALTER TABLE bank_accounts DROP CONSTRAINT IF EXISTS bank_accounts_status_valid;
-- Upgrade any accounts saved under the previous status name as well.
UPDATE bank_accounts SET status = 'CLOSED' WHERE status = 'CANCELLED';
ALTER TABLE bank_accounts ADD CONSTRAINT bank_accounts_status_valid
    CHECK (status IN ('PENDING', 'APPROVED', 'DENIED', 'CLOSED'));
COMMIT;
