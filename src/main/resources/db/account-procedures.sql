-- PostgreSQL 11+. Set the active schema/search_path to project_1 before running this script.
-- SECURITY INVOKER uses the application's existing database privileges; HTTP authorization
-- remains in BankingService. No COMMIT: the procedure participates in the caller's transaction.
CREATE OR REPLACE PROCEDURE close_bank_account(IN p_account_id BIGINT)
LANGUAGE plpgsql
AS $$
DECLARE
    current_balance NUMERIC(19, 2);
BEGIN
    SELECT balance INTO current_balance FROM bank_accounts
        WHERE id = p_account_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Account not found.' USING ERRCODE = 'P0002';
    END IF;
    IF current_balance <> 0 THEN
        RAISE EXCEPTION 'An account must have a zero balance before closure.'
            USING ERRCODE = '23514';
    END IF;
    UPDATE bank_accounts SET status = 'CLOSED' WHERE id = p_account_id;
END;
$$;
