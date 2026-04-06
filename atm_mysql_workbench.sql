-- ╔══════════════════════════════════════════════════════════════════════════╗
-- ║             ATM SIMULATION — MySQL Workbench Script                     ║
-- ║                                                                          ║
-- ║  HOW TO USE:                                                             ║
-- ║  1. Open MySQL Workbench                                                 ║
-- ║  2. Connect to your MySQL server                                         ║
-- ║  3. File → Open SQL Script → select this file                           ║
-- ║  4. Click ⚡ (Execute All) or press Ctrl+Shift+Enter                    ║
-- ║                                                                          ║
-- ║  What this script does:                                                  ║
-- ║  • Creates the atm_db database                                           ║
-- ║  • Creates accounts and transactions tables                              ║
-- ║  • Inserts 3 demo accounts                                               ║
-- ║  • Creates a stored procedure for each ATM operation                     ║
-- ║  • Creates views for reporting                                           ║
-- ║  • Creates a dedicated app user (optional)                               ║
-- ╚══════════════════════════════════════════════════════════════════════════╝

-- ─────────────────────────────────────────────────────────────────────────────
-- SECTION 1 : DATABASE SETUP
-- ─────────────────────────────────────────────────────────────────────────────

DROP DATABASE IF EXISTS atm_db;

CREATE DATABASE atm_db
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE atm_db;

SELECT 'Database atm_db created.' AS status;

-- ─────────────────────────────────────────────────────────────────────────────
-- SECTION 2 : TABLE — accounts
-- ─────────────────────────────────────────────────────────────────────────────

CREATE TABLE accounts (
    account_number  VARCHAR(20)                        NOT NULL,
    pin             VARCHAR(60)                        NOT NULL
                        COMMENT 'Store BCrypt hash in production, plain text for demo only',
    holder_name     VARCHAR(100)                       NOT NULL,
    balance         DECIMAL(15, 2)                     NOT NULL DEFAULT 0.00,
    account_type    ENUM('SAVINGS', 'CHECKING')        NOT NULL DEFAULT 'SAVINGS',
    is_locked       TINYINT(1)                         NOT NULL DEFAULT 0,
    failed_attempts TINYINT UNSIGNED                   NOT NULL DEFAULT 0,
    created_at      DATETIME                           NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME                           NOT NULL DEFAULT CURRENT_TIMESTAMP
                                                               ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT pk_accounts          PRIMARY KEY (account_number),
    CONSTRAINT chk_balance_positive CHECK (balance >= 0),
    CONSTRAINT chk_failed_range     CHECK (failed_attempts BETWEEN 0 AND 3),

    INDEX idx_holder_name (holder_name),
    INDEX idx_account_type (account_type)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COMMENT = 'Bank customer accounts';

SELECT 'Table accounts created.' AS status;

-- ─────────────────────────────────────────────────────────────────────────────
-- SECTION 3 : TABLE — transactions
-- ─────────────────────────────────────────────────────────────────────────────

CREATE TABLE transactions (
    id              BIGINT UNSIGNED    NOT NULL AUTO_INCREMENT,
    account_number  VARCHAR(20)        NOT NULL,
    type            ENUM('DEPOSIT', 'WITHDRAWAL', 'TRANSFER', 'BALANCE_INQUIRY')
                                       NOT NULL,
    amount          DECIMAL(15, 2)     NOT NULL DEFAULT 0.00,
    balance_after   DECIMAL(15, 2)     NOT NULL,
    description     VARCHAR(200)           NULL,
    created_at      DATETIME           NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_transactions  PRIMARY KEY (id),
    CONSTRAINT fk_txn_account   FOREIGN KEY (account_number)
                                REFERENCES accounts(account_number)
                                ON DELETE CASCADE
                                ON UPDATE CASCADE,
    CONSTRAINT chk_amount_nn    CHECK (amount >= 0),

    INDEX idx_account_date (account_number, created_at DESC),
    INDEX idx_type         (type)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COMMENT = 'All ATM transaction records';

SELECT 'Table transactions created.' AS status;

-- ─────────────────────────────────────────────────────────────────────────────
-- SECTION 4 : DEMO DATA
-- ─────────────────────────────────────────────────────────────────────────────

INSERT INTO accounts (account_number, pin, holder_name, balance, account_type) VALUES
    ('1234567890', '1234', 'Ravi Kumar',     50000.00, 'SAVINGS'),
    ('9876543210', '5678', 'Priya Sharma',  120000.00, 'CHECKING'),
    ('1111222233', '0000', 'Arjun Mehta',    8500.50,  'SAVINGS');

-- Sample historical transactions for mini-statement demo
INSERT INTO transactions (account_number, type, amount, balance_after, description) VALUES
    ('1234567890', 'DEPOSIT',          10000.00,  60000.00, 'Opening deposit'),
    ('1234567890', 'WITHDRAWAL',        5000.00,  55000.00, 'Cash Withdrawal'),
    ('1234567890', 'TRANSFER',          5000.00,  50000.00, 'Transfer to **** 3210'),
    ('9876543210', 'DEPOSIT',          50000.00, 170000.00, 'Salary credit'),
    ('9876543210', 'WITHDRAWAL',       20000.00, 150000.00, 'Cash Withdrawal'),
    ('9876543210', 'DEPOSIT',           5000.00, 155000.00, 'Transfer from **** 7890'),
    ('9876543210', 'BALANCE_INQUIRY',      0.00, 155000.00, 'Balance Inquiry'),
    ('1111222233', 'DEPOSIT',          10000.00,  18500.50, 'Cash Deposit'),
    ('1111222233', 'WITHDRAWAL',       10000.00,   8500.50, 'Cash Withdrawal');

SELECT 'Demo data inserted.' AS status;

-- ─────────────────────────────────────────────────────────────────────────────
-- SECTION 5 : STORED PROCEDURES
-- ─────────────────────────────────────────────────────────────────────────────

DELIMITER $$

-- 5a. Deposit
CREATE PROCEDURE sp_deposit(
    IN  p_account_number VARCHAR(20),
    IN  p_amount         DECIMAL(15,2),
    OUT p_new_balance    DECIMAL(15,2),
    OUT p_result         VARCHAR(50)
)
BEGIN
    DECLARE v_balance DECIMAL(15,2);
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        SET p_result = 'ERROR';
    END;

    START TRANSACTION;

    SELECT balance INTO v_balance
    FROM accounts
    WHERE account_number = p_account_number
    FOR UPDATE;

    IF v_balance IS NULL THEN
        SET p_result = 'ACCOUNT_NOT_FOUND';
        ROLLBACK;
    ELSEIF p_amount <= 0 THEN
        SET p_result = 'INVALID_AMOUNT';
        ROLLBACK;
    ELSE
        SET v_balance = v_balance + p_amount;
        UPDATE accounts SET balance = v_balance WHERE account_number = p_account_number;
        INSERT INTO transactions (account_number, type, amount, balance_after, description)
            VALUES (p_account_number, 'DEPOSIT', p_amount, v_balance, 'Cash Deposit');
        SET p_new_balance = v_balance;
        SET p_result = 'SUCCESS';
        COMMIT;
    END IF;
END$$

-- 5b. Withdrawal
CREATE PROCEDURE sp_withdraw(
    IN  p_account_number VARCHAR(20),
    IN  p_amount         DECIMAL(15,2),
    OUT p_new_balance    DECIMAL(15,2),
    OUT p_result         VARCHAR(50)
)
BEGIN
    DECLARE v_balance DECIMAL(15,2);
    DECLARE v_locked  TINYINT(1);
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        SET p_result = 'ERROR';
    END;

    START TRANSACTION;

    SELECT balance, is_locked INTO v_balance, v_locked
    FROM accounts
    WHERE account_number = p_account_number
    FOR UPDATE;

    IF v_balance IS NULL THEN
        SET p_result = 'ACCOUNT_NOT_FOUND'; ROLLBACK;
    ELSEIF v_locked = 1 THEN
        SET p_result = 'ACCOUNT_LOCKED'; ROLLBACK;
    ELSEIF p_amount <= 0 OR p_amount > 20000 THEN
        SET p_result = 'INVALID_AMOUNT'; ROLLBACK;
    ELSEIF p_amount > v_balance THEN
        SET p_result = 'INSUFFICIENT_FUNDS'; ROLLBACK;
    ELSE
        SET v_balance = v_balance - p_amount;
        UPDATE accounts SET balance = v_balance WHERE account_number = p_account_number;
        INSERT INTO transactions (account_number, type, amount, balance_after, description)
            VALUES (p_account_number, 'WITHDRAWAL', p_amount, v_balance, 'Cash Withdrawal');
        SET p_new_balance = v_balance;
        SET p_result = 'SUCCESS';
        COMMIT;
    END IF;
END$$

-- 5c. Fund Transfer
CREATE PROCEDURE sp_transfer(
    IN  p_from    VARCHAR(20),
    IN  p_to      VARCHAR(20),
    IN  p_amount  DECIMAL(15,2),
    OUT p_result  VARCHAR(50)
)
BEGIN
    DECLARE v_from_bal DECIMAL(15,2);
    DECLARE v_to_bal   DECIMAL(15,2);
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        SET p_result = 'ERROR';
    END;

    START TRANSACTION;

    SELECT balance INTO v_from_bal FROM accounts WHERE account_number = p_from FOR UPDATE;
    SELECT balance INTO v_to_bal   FROM accounts WHERE account_number = p_to   FOR UPDATE;

    IF v_from_bal IS NULL THEN
        SET p_result = 'SOURCE_NOT_FOUND'; ROLLBACK;
    ELSEIF v_to_bal IS NULL THEN
        SET p_result = 'DESTINATION_NOT_FOUND'; ROLLBACK;
    ELSEIF p_from = p_to THEN
        SET p_result = 'SAME_ACCOUNT'; ROLLBACK;
    ELSEIF p_amount <= 0 THEN
        SET p_result = 'INVALID_AMOUNT'; ROLLBACK;
    ELSEIF p_amount > v_from_bal THEN
        SET p_result = 'INSUFFICIENT_FUNDS'; ROLLBACK;
    ELSE
        UPDATE accounts SET balance = balance - p_amount WHERE account_number = p_from;
        UPDATE accounts SET balance = balance + p_amount WHERE account_number = p_to;

        INSERT INTO transactions (account_number, type, amount, balance_after, description)
            VALUES (p_from, 'TRANSFER', p_amount, v_from_bal - p_amount,
                    CONCAT('Transfer to acct ending ', RIGHT(p_to, 4)));
        INSERT INTO transactions (account_number, type, amount, balance_after, description)
            VALUES (p_to, 'DEPOSIT', p_amount, v_to_bal + p_amount,
                    CONCAT('Transfer from acct ending ', RIGHT(p_from, 4)));

        SET p_result = 'SUCCESS';
        COMMIT;
    END IF;
END$$

-- 5d. Validate PIN + lock handling
CREATE PROCEDURE sp_validate_pin(
    IN  p_account_number VARCHAR(20),
    IN  p_pin            VARCHAR(60),
    OUT p_result         VARCHAR(50),
    OUT p_holder_name    VARCHAR(100),
    OUT p_balance        DECIMAL(15,2),
    OUT p_account_type   VARCHAR(10)
)
BEGIN
    DECLARE v_pin     VARCHAR(60);
    DECLARE v_locked  TINYINT(1);
    DECLARE v_failed  TINYINT UNSIGNED;

    SELECT pin, is_locked, failed_attempts, holder_name, balance, account_type
    INTO   v_pin, v_locked, v_failed, p_holder_name, p_balance, p_account_type
    FROM   accounts
    WHERE  account_number = p_account_number;

    IF v_pin IS NULL THEN
        SET p_result = 'ACCOUNT_NOT_FOUND';
    ELSEIF v_locked = 1 THEN
        SET p_result = 'ACCOUNT_LOCKED';
    ELSEIF v_pin = p_pin THEN
        -- Correct PIN: reset counter
        UPDATE accounts SET failed_attempts = 0 WHERE account_number = p_account_number;
        SET p_result = 'SUCCESS';
    ELSE
        -- Wrong PIN: increment or lock
        SET v_failed = v_failed + 1;
        IF v_failed >= 3 THEN
            UPDATE accounts SET failed_attempts = v_failed, is_locked = 1
            WHERE account_number = p_account_number;
            SET p_result = 'LOCKED_NOW';
        ELSE
            UPDATE accounts SET failed_attempts = v_failed
            WHERE account_number = p_account_number;
            SET p_result = CONCAT('WRONG_PIN_ATTEMPTS_', v_failed);
        END IF;
    END IF;
END$$

DELIMITER ;

SELECT 'Stored procedures created.' AS status;

-- ─────────────────────────────────────────────────────────────────────────────
-- SECTION 6 : VIEWS  (useful for MySQL Workbench reporting)
-- ─────────────────────────────────────────────────────────────────────────────

-- 6a. Account summary view
CREATE OR REPLACE VIEW vw_account_summary AS
SELECT
    a.account_number,
    a.holder_name,
    a.account_type,
    a.balance                                   AS current_balance,
    COALESCE(d.total_deposited,  0)             AS total_deposited,
    COALESCE(w.total_withdrawn,  0)             AS total_withdrawn,
    COALESCE(t.total_transferred, 0)            AS total_transferred,
    COALESCE(cnt.tx_count, 0)                   AS total_transactions,
    a.is_locked,
    a.created_at
FROM accounts a
LEFT JOIN (SELECT account_number, SUM(amount) AS total_deposited
           FROM transactions WHERE type = 'DEPOSIT' GROUP BY account_number)   d ON d.account_number = a.account_number
LEFT JOIN (SELECT account_number, SUM(amount) AS total_withdrawn
           FROM transactions WHERE type = 'WITHDRAWAL' GROUP BY account_number) w ON w.account_number = a.account_number
LEFT JOIN (SELECT account_number, SUM(amount) AS total_transferred
           FROM transactions WHERE type = 'TRANSFER' GROUP BY account_number)  t ON t.account_number = a.account_number
LEFT JOIN (SELECT account_number, COUNT(*) AS tx_count
           FROM transactions GROUP BY account_number)                           cnt ON cnt.account_number = a.account_number;

-- 6b. Recent transactions view (last 50 across all accounts)
CREATE OR REPLACE VIEW vw_recent_transactions AS
SELECT
    t.id,
    t.account_number,
    a.holder_name,
    t.type,
    t.amount,
    t.balance_after,
    t.description,
    t.created_at
FROM transactions t
JOIN accounts a ON a.account_number = t.account_number
ORDER BY t.created_at DESC
LIMIT 50;

-- 6c. Daily transaction summary
CREATE OR REPLACE VIEW vw_daily_summary AS
SELECT
    DATE(created_at)            AS txn_date,
    type,
    COUNT(*)                    AS count,
    SUM(amount)                 AS total_amount
FROM transactions
GROUP BY DATE(created_at), type
ORDER BY txn_date DESC, type;

SELECT 'Views created.' AS status;

-- ─────────────────────────────────────────────────────────────────────────────
-- SECTION 7 : TRIGGERS
-- ─────────────────────────────────────────────────────────────────────────────

DELIMITER $$

-- Prevent negative balance via direct UPDATE (safety net)
CREATE TRIGGER trg_prevent_negative_balance
BEFORE UPDATE ON accounts
FOR EACH ROW
BEGIN
    IF NEW.balance < 0 THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Balance cannot be negative';
    END IF;
END$$

DELIMITER ;

SELECT 'Triggers created.' AS status;

-- ─────────────────────────────────────────────────────────────────────────────
-- SECTION 8 : APPLICATION USER (optional — run as root)
-- ─────────────────────────────────────────────────────────────────────────────

-- Uncomment to create a least-privilege user for the Java app:
--
-- CREATE USER IF NOT EXISTS 'atm_app'@'localhost' IDENTIFIED BY 'ChangeMe@123!';
-- GRANT SELECT, INSERT, UPDATE ON atm_db.accounts        TO 'atm_app'@'localhost';
-- GRANT SELECT, INSERT         ON atm_db.transactions    TO 'atm_app'@'localhost';
-- GRANT EXECUTE                ON atm_db.*               TO 'atm_app'@'localhost';
-- FLUSH PRIVILEGES;
-- SELECT 'App user atm_app created.' AS status;

-- ─────────────────────────────────────────────────────────────────────────────
-- SECTION 9 : VERIFICATION QUERIES  (run after setup to confirm everything)
-- ─────────────────────────────────────────────────────────────────────────────

-- Show all tables
SHOW TABLES;

-- Confirm demo accounts
SELECT account_number, holder_name, account_type, balance, is_locked FROM accounts;

-- Confirm transactions
SELECT id, account_number, type, amount, balance_after, description FROM transactions;

-- Account summary view
SELECT * FROM vw_account_summary;

-- Test the deposit stored procedure:
-- CALL sp_deposit('1234567890', 5000.00, @new_bal, @res);
-- SELECT @res AS result, @new_bal AS new_balance;

-- Test the withdrawal stored procedure:
-- CALL sp_withdraw('1234567890', 1000.00, @new_bal, @res);
-- SELECT @res AS result, @new_bal AS new_balance;

-- Test the transfer stored procedure:
-- CALL sp_transfer('1234567890', '9876543210', 2000.00, @res);
-- SELECT @res AS result;

SELECT '✔ ATM database setup complete! Ready for Java connection.' AS final_status;
