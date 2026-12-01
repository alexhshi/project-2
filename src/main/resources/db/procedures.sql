-- PostgreSQL 11 or newer. Run after schema.sql in the same application schema.
-- Historical JDBC joint-application procedure. The archived JdbcAccountDao invokes it using CALL.
-- Current JPA joint applications manage the ownership mapping directly and do not require this routine.
-- The caller owns the transaction: no transaction is committed inside the routine.
CREATE OR REPLACE PROCEDURE bank_add_joint_owner(IN p_account_id BIGINT, IN p_user_id BIGINT)
LANGUAGE plpgsql
AS $procedure$
DECLARE
    applicant_id BIGINT;
    application_status VARCHAR(20);
BEGIN
    IF p_account_id IS NULL OR p_user_id IS NULL OR p_account_id <= 0 OR p_user_id <= 0 THEN
        RAISE EXCEPTION USING ERRCODE = 'P0001', MESSAGE = 'Account and co-owner IDs must be positive.';
    END IF;

    SELECT user_id, status INTO applicant_id, application_status
    FROM bank_accounts
    WHERE id = p_account_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'P0001', MESSAGE = 'Account application not found.';
    END IF;
    IF application_status <> 'PENDING' THEN
        RAISE EXCEPTION USING ERRCODE = 'P0001', MESSAGE = 'Only pending applications can add a co-owner.';
    END IF;
    IF applicant_id = p_user_id THEN
        RAISE EXCEPTION USING ERRCODE = 'P0001', MESSAGE = 'The co-owner must be a different customer.';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM bank_users WHERE id = applicant_id AND role = 'CUSTOMER')
       OR NOT EXISTS (SELECT 1 FROM bank_users WHERE id = p_user_id AND role = 'CUSTOMER') THEN
        RAISE EXCEPTION USING ERRCODE = 'P0001', MESSAGE = 'Both account holders must be registered customers.';
    END IF;
    IF EXISTS (SELECT 1 FROM bank_account_owners WHERE account_id = p_account_id AND user_id = p_user_id) THEN
        RAISE EXCEPTION USING ERRCODE = 'P0001', MESSAGE = 'That customer already owns this account.';
    END IF;

    INSERT INTO bank_account_owners (account_id, user_id) VALUES (p_account_id, p_user_id);
END;
$procedure$;
