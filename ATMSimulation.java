// ╔══════════════════════════════════════════════════════════════════════════╗
// ║          ATM SIMULATION — COMPLETE SINGLE FILE (MySQL + JDBC)           ║
// ║                                                                          ║
// ║  HOW TO COMPILE & RUN:                                                   ║
// ║  1. Download MySQL Connector/J:                                          ║
// ║     https://dev.mysql.com/downloads/connector/j/                         ║
// ║     Place: mysql-connector-j-8.x.x.jar in same folder as this file      ║
// ║                                                                          ║
// ║  2. Run the MySQL Workbench script first:  atm_mysql_workbench.sql      ║
// ║                                                                          ║
// ║  3. Update DB credentials below (search for: ── DB CONFIG ──)           ║
// ║                                                                          ║
// ║  4. Compile:                                                             ║
// ║     javac -cp ".;mysql-connector-j-8.x.x.jar" ATMSimulation.java        ║
// ║     (Linux/macOS: use : instead of ;)                                    ║
// ║                                                                          ║
// ║  5. Run:                                                                 ║
// ║     java -cp ".;mysql-connector-j-8.x.x.jar" ATMSimulation              ║
// ╚══════════════════════════════════════════════════════════════════════════╝

import java.io.IOException;
import java.io.InputStream;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

// ═════════════════════════════════════════════════════════════════════════════
//  ENTRY POINT
// ═════════════════════════════════════════════════════════════════════════════

public class ATMSimulation {
    public static void main(String[] args) {
        // Initialize DB schema + seed demo accounts
        DatabaseInitializer.initialize();

        // Launch ATM console UI
        ATMController atm = new ATMController();
        atm.start();
    }
}

// ═════════════════════════════════════════════════════════════════════════════
//  ── DB CONFIG ── (edit these to match your MySQL server)
// ═════════════════════════════════════════════════════════════════════════════

class DatabaseConfig {
    static final String DRIVER   = "com.mysql.cj.jdbc.Driver";
    static final String URL      = "jdbc:mysql://localhost:3306/atm_db"
                                 + "?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true";
    static final String USERNAME = "root";          // ← change me
    static final String PASSWORD = "your_password"; // ← change me
    static final int    MAX_POOL = 10;

    private DatabaseConfig() {}
}

// ═════════════════════════════════════════════════════════════════════════════
//  CONNECTION POOL  (thread-safe singleton)
// ═════════════════════════════════════════════════════════════════════════════

class ConnectionPool {

    private static volatile ConnectionPool instance;
    private final List<Connection> available = new ArrayList<>();
    private final List<Connection> inUse     = new ArrayList<>();

    private ConnectionPool() {
        try {
            Class.forName(DatabaseConfig.DRIVER);
        } catch (ClassNotFoundException e) {
            throw new RuntimeException("MySQL JDBC driver not found. "
                    + "Add mysql-connector-j-*.jar to classpath.", e);
        }
    }

    static ConnectionPool getInstance() {
        if (instance == null) {
            synchronized (ConnectionPool.class) {
                if (instance == null) instance = new ConnectionPool();
            }
        }
        return instance;
    }

    synchronized Connection getConnection() throws SQLException {
        if (!available.isEmpty()) {
            Connection c = available.remove(available.size() - 1);
            if (isValid(c)) { inUse.add(c); return wrap(c); }
        }
        if (inUse.size() < DatabaseConfig.MAX_POOL) {
            Connection c = newConnection();
            inUse.add(c);
            return wrap(c);
        }
        // Pool exhausted — wait and retry
        try { Thread.sleep(300); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        return getConnection();
    }

    synchronized void release(Connection raw) {
        inUse.remove(raw);
        available.add(raw);
    }

    synchronized void shutdown() {
        close(available); close(inUse);
        available.clear(); inUse.clear();
        System.out.println("[Pool] Shutdown complete.");
    }

    synchronized int availableCount() { return available.size(); }
    synchronized int inUseCount()     { return inUse.size(); }

    private Connection newConnection() throws SQLException {
        Connection c = DriverManager.getConnection(
                DatabaseConfig.URL, DatabaseConfig.USERNAME, DatabaseConfig.PASSWORD);
        c.setAutoCommit(false);
        return c;
    }

    private boolean isValid(Connection c) {
        try { return c != null && !c.isClosed() && c.isValid(2); }
        catch (SQLException e) { return false; }
    }

    private void close(List<Connection> list) {
        for (Connection c : list) try { if (c != null) c.close(); } catch (SQLException ignored) {}
    }

    private Connection wrap(Connection raw) { return new PooledConnection(raw); }
}

// ═════════════════════════════════════════════════════════════════════════════
//  POOLED CONNECTION  (close() returns to pool instead of closing)
// ═════════════════════════════════════════════════════════════════════════════

class PooledConnection implements Connection {

    private final Connection d;   // delegate
    private boolean closed = false;

    PooledConnection(Connection d) { this.d = d; }

    @Override
    public void close() throws SQLException {
        if (!closed) {
            try { if (!d.getAutoCommit()) d.rollback(); } catch (SQLException ignored) {}
            d.setAutoCommit(false);
            ConnectionPool.getInstance().release(d);
            closed = true;
        }
    }

    @Override public boolean isClosed() throws SQLException { return closed || d.isClosed(); }
    @Override public Statement createStatement() throws SQLException { return d.createStatement(); }
    @Override public PreparedStatement prepareStatement(String sql) throws SQLException { return d.prepareStatement(sql); }
    @Override public CallableStatement prepareCall(String sql) throws SQLException { return d.prepareCall(sql); }
    @Override public String nativeSQL(String sql) throws SQLException { return d.nativeSQL(sql); }
    @Override public void setAutoCommit(boolean b) throws SQLException { d.setAutoCommit(b); }
    @Override public boolean getAutoCommit() throws SQLException { return d.getAutoCommit(); }
    @Override public void commit() throws SQLException { d.commit(); }
    @Override public void rollback() throws SQLException { d.rollback(); }
    @Override public DatabaseMetaData getMetaData() throws SQLException { return d.getMetaData(); }
    @Override public void setReadOnly(boolean b) throws SQLException { d.setReadOnly(b); }
    @Override public boolean isReadOnly() throws SQLException { return d.isReadOnly(); }
    @Override public void setCatalog(String c) throws SQLException { d.setCatalog(c); }
    @Override public String getCatalog() throws SQLException { return d.getCatalog(); }
    @Override public void setTransactionIsolation(int l) throws SQLException { d.setTransactionIsolation(l); }
    @Override public int getTransactionIsolation() throws SQLException { return d.getTransactionIsolation(); }
    @Override public SQLWarning getWarnings() throws SQLException { return d.getWarnings(); }
    @Override public void clearWarnings() throws SQLException { d.clearWarnings(); }
    @Override public Statement createStatement(int rt, int rc) throws SQLException { return d.createStatement(rt, rc); }
    @Override public PreparedStatement prepareStatement(String sql, int rt, int rc) throws SQLException { return d.prepareStatement(sql, rt, rc); }
    @Override public CallableStatement prepareCall(String sql, int rt, int rc) throws SQLException { return d.prepareCall(sql, rt, rc); }
    @Override public Map<String, Class<?>> getTypeMap() throws SQLException { return d.getTypeMap(); }
    @Override public void setTypeMap(Map<String, Class<?>> m) throws SQLException { d.setTypeMap(m); }
    @Override public void setHoldability(int h) throws SQLException { d.setHoldability(h); }
    @Override public int getHoldability() throws SQLException { return d.getHoldability(); }
    @Override public Savepoint setSavepoint() throws SQLException { return d.setSavepoint(); }
    @Override public Savepoint setSavepoint(String name) throws SQLException { return d.setSavepoint(name); }
    @Override public void rollback(Savepoint s) throws SQLException { d.rollback(s); }
    @Override public void releaseSavepoint(Savepoint s) throws SQLException { d.releaseSavepoint(s); }
    @Override public Statement createStatement(int rt, int rc, int rh) throws SQLException { return d.createStatement(rt, rc, rh); }
    @Override public PreparedStatement prepareStatement(String s, int rt, int rc, int rh) throws SQLException { return d.prepareStatement(s, rt, rc, rh); }
    @Override public CallableStatement prepareCall(String s, int rt, int rc, int rh) throws SQLException { return d.prepareCall(s, rt, rc, rh); }
    @Override public PreparedStatement prepareStatement(String s, int[] ci) throws SQLException { return d.prepareStatement(s, ci); }
    @Override public PreparedStatement prepareStatement(String s, String[] cn) throws SQLException { return d.prepareStatement(s, cn); }
    @Override public PreparedStatement prepareStatement(String s, int ag) throws SQLException { return d.prepareStatement(s, ag); }
    @Override public Clob createClob() throws SQLException { return d.createClob(); }
    @Override public Blob createBlob() throws SQLException { return d.createBlob(); }
    @Override public NClob createNClob() throws SQLException { return d.createNClob(); }
    @Override public SQLXML createSQLXML() throws SQLException { return d.createSQLXML(); }
    @Override public boolean isValid(int t) throws SQLException { return d.isValid(t); }
    @Override public void setClientInfo(String n, String v) throws SQLClientInfoException { try { d.setClientInfo(n, v); } catch (SQLClientInfoException e) { throw e; } }
    @Override public void setClientInfo(Properties p) throws SQLClientInfoException { try { d.setClientInfo(p); } catch (SQLClientInfoException e) { throw e; } }
    @Override public String getClientInfo(String n) throws SQLException { return d.getClientInfo(n); }
    @Override public Properties getClientInfo() throws SQLException { return d.getClientInfo(); }
    @Override public Array createArrayOf(String t, Object[] e) throws SQLException { return d.createArrayOf(t, e); }
    @Override public Struct createStruct(String t, Object[] a) throws SQLException { return d.createStruct(t, a); }
    @Override public void setSchema(String s) throws SQLException { d.setSchema(s); }
    @Override public String getSchema() throws SQLException { return d.getSchema(); }
    @Override public void abort(java.util.concurrent.Executor e) throws SQLException { d.abort(e); }
    @Override public void setNetworkTimeout(java.util.concurrent.Executor e, int ms) throws SQLException { d.setNetworkTimeout(e, ms); }
    @Override public int getNetworkTimeout() throws SQLException { return d.getNetworkTimeout(); }
    @Override public <T> T unwrap(Class<T> i) throws SQLException { return d.unwrap(i); }
    @Override public boolean isWrapperFor(Class<?> i) throws SQLException { return d.isWrapperFor(i); }
}

// ═════════════════════════════════════════════════════════════════════════════
//  DATABASE INITIALIZER  (creates tables if they don't exist)
// ═════════════════════════════════════════════════════════════════════════════

class DatabaseInitializer {

    static void initialize() {
        System.out.println("[DB] Initializing MySQL schema...");
        try (Connection conn = ConnectionPool.getInstance().getConnection();
             Statement stmt = conn.createStatement()) {

            stmt.execute("""
                CREATE TABLE IF NOT EXISTS accounts (
                    account_number  VARCHAR(20)                        PRIMARY KEY,
                    pin             VARCHAR(60)                        NOT NULL,
                    holder_name     VARCHAR(100)                       NOT NULL,
                    balance         DECIMAL(15,2)                      NOT NULL DEFAULT 0.00,
                    account_type    ENUM('SAVINGS','CHECKING')         NOT NULL DEFAULT 'SAVINGS',
                    is_locked       TINYINT(1)                         NOT NULL DEFAULT 0,
                    failed_attempts TINYINT UNSIGNED                   NOT NULL DEFAULT 0,
                    created_at      DATETIME                           DEFAULT CURRENT_TIMESTAMP,
                    updated_at      DATETIME                           DEFAULT CURRENT_TIMESTAMP
                                                                       ON UPDATE CURRENT_TIMESTAMP
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
            """);

            stmt.execute("""
                CREATE TABLE IF NOT EXISTS transactions (
                    id              BIGINT UNSIGNED    AUTO_INCREMENT PRIMARY KEY,
                    account_number  VARCHAR(20)        NOT NULL,
                    type            ENUM('DEPOSIT','WITHDRAWAL','TRANSFER','BALANCE_INQUIRY') NOT NULL,
                    amount          DECIMAL(15,2)      NOT NULL,
                    balance_after   DECIMAL(15,2)      NOT NULL,
                    description     VARCHAR(200),
                    created_at      DATETIME           DEFAULT CURRENT_TIMESTAMP,
                    FOREIGN KEY (account_number) REFERENCES accounts(account_number) ON DELETE CASCADE,
                    INDEX idx_acc_date (account_number, created_at DESC)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
            """);

            conn.commit();
            System.out.println("[DB] Tables ready.");
            seedDemoData(conn);

        } catch (SQLException e) {
            throw new RuntimeException("DB init failed: " + e.getMessage(), e);
        }
    }

    private static void seedDemoData(Connection conn) throws SQLException {
        try (PreparedStatement check = conn.prepareStatement("SELECT COUNT(*) FROM accounts");
             ResultSet rs = check.executeQuery()) {
            rs.next();
            if (rs.getInt(1) > 0) {
                System.out.println("[DB] Demo data already exists, skipping seed.");
                return;
            }
        }

        String sql = "INSERT IGNORE INTO accounts (account_number, pin, holder_name, balance, account_type) VALUES (?,?,?,?,?)";
        Object[][] data = {
            {"1234567890", "1234", "Ravi Kumar",    50000.00, "SAVINGS"},
            {"9876543210", "5678", "Priya Sharma", 120000.00, "CHECKING"},
            {"1111222233", "0000", "Arjun Mehta",    8500.50, "SAVINGS"},
        };
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (Object[] row : data) {
                ps.setString(1, (String) row[0]);
                ps.setString(2, (String) row[1]);
                ps.setString(3, (String) row[2]);
                ps.setDouble(4, (Double) row[3]);
                ps.setString(5, (String) row[4]);
                ps.addBatch();
            }
            ps.executeBatch();
            conn.commit();
            System.out.println("[DB] Demo accounts seeded.");
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
//  MODEL — Account
// ═════════════════════════════════════════════════════════════════════════════

class Account {
    enum AccountType { SAVINGS, CHECKING }

    private final String accountNumber;
    private String pin;
    private final String holderName;
    private double balance;
    private final AccountType type;
    private final List<Transaction> history = new ArrayList<>();
    private boolean locked;
    private int failedAttempts;

    Account(String accountNumber, String pin, String holderName,
            double balance, AccountType type) {
        this.accountNumber = accountNumber;
        this.pin = pin;
        this.holderName = holderName;
        this.balance = balance;
        this.type = type;
    }

    boolean validatePin(String p)    { return this.pin.equals(p); }
    boolean deposit(double amt)      { if (amt <= 0) return false; balance += amt; return true; }
    boolean withdraw(double amt)     { if (amt <= 0 || amt > balance) return false; balance -= amt; return true; }
    void addHistory(Transaction t)   { history.add(t); }

    void incrementFailed() { failedAttempts++; if (failedAttempts >= 3) locked = true; }
    void resetFailed()     { failedAttempts = 0; locked = false; }

    // Getters
    String getAccountNumber()        { return accountNumber; }
    String getHolderName()           { return holderName; }
    double getBalance()              { return balance; }
    AccountType getType()            { return type; }
    boolean isLocked()               { return locked; }
    int getFailedAttempts()          { return failedAttempts; }
    String getMasked()               { return "**** **** " + accountNumber.substring(accountNumber.length() - 4); }
    List<Transaction> getHistory()   { return history; }
    String getPinRaw()               { return pin; }

    // Setters (DAO use)
    void setLocked(boolean v)        { this.locked = v; }
    void setFailedAttempts(int v)    { this.failedAttempts = v; }
    void setPin(String v)            { this.pin = v; }
}

// ═════════════════════════════════════════════════════════════════════════════
//  MODEL — Transaction
// ═════════════════════════════════════════════════════════════════════════════

class Transaction {
    enum Type { DEPOSIT, WITHDRAWAL, TRANSFER, BALANCE_INQUIRY }

    private final Type type;
    private final double amount;
    private final double balanceAfter;
    private final String description;
    private final LocalDateTime timestamp;

    Transaction(Type type, double amount, double balanceAfter, String description) {
        this(type, amount, balanceAfter, description, LocalDateTime.now());
    }

    Transaction(Type type, double amount, double balanceAfter, String description, LocalDateTime ts) {
        this.type = type; this.amount = amount;
        this.balanceAfter = balanceAfter; this.description = description;
        this.timestamp = ts;
    }

    Type   getType()        { return type; }
    double getAmount()      { return amount; }
    double getBalanceAfter(){ return balanceAfter; }
    String getDescription() { return description; }
    LocalDateTime getTimestamp() { return timestamp; }

    String formatted() {
        return timestamp.format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss"));
    }

    @Override
    public String toString() {
        String sign = switch (type) {
            case DEPOSIT         -> "+";
            case WITHDRAWAL, TRANSFER -> "-";
            case BALANCE_INQUIRY -> " ";
        };
        return String.format("%-22s %-16s %s%-10.2f  Balance: ₹%.2f",
                formatted(), type, sign, amount, balanceAfter);
    }
}

// ═════════════════════════════════════════════════════════════════════════════
//  DAO — AccountDAO
// ═════════════════════════════════════════════════════════════════════════════

class AccountDAO {

    Optional<Account> findByNumber(String num) {
        try (Connection c = ConnectionPool.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT * FROM accounts WHERE account_number = ?")) {
            ps.setString(1, num);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return Optional.of(map(rs));
            }
        } catch (SQLException e) { throw new RuntimeException("findByNumber: " + e.getMessage(), e); }
        return Optional.empty();
    }

    List<Account> findAll() {
        List<Account> list = new ArrayList<>();
        try (Connection c = ConnectionPool.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT * FROM accounts ORDER BY holder_name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(map(rs));
        } catch (SQLException e) { throw new RuntimeException("findAll: " + e.getMessage(), e); }
        return list;
    }

    void updateBalance(Connection c, String num, double bal) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE accounts SET balance = ? WHERE account_number = ?")) {
            ps.setDouble(1, bal); ps.setString(2, num); ps.executeUpdate();
        }
    }

    void updateLock(String num, boolean locked, int failed) {
        try (Connection c = ConnectionPool.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE accounts SET is_locked = ?, failed_attempts = ? WHERE account_number = ?")) {
            ps.setBoolean(1, locked); ps.setInt(2, failed); ps.setString(3, num);
            ps.executeUpdate(); c.commit();
        } catch (SQLException e) { throw new RuntimeException("updateLock: " + e.getMessage(), e); }
    }

    void updatePin(String num, String pin) {
        try (Connection c = ConnectionPool.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE accounts SET pin = ? WHERE account_number = ?")) {
            ps.setString(1, pin); ps.setString(2, num);
            ps.executeUpdate(); c.commit();
        } catch (SQLException e) { throw new RuntimeException("updatePin: " + e.getMessage(), e); }
    }

    private Account map(ResultSet rs) throws SQLException {
        Account a = new Account(
            rs.getString("account_number"), rs.getString("pin"),
            rs.getString("holder_name"),    rs.getDouble("balance"),
            Account.AccountType.valueOf(rs.getString("account_type"))
        );
        a.setLocked(rs.getBoolean("is_locked"));
        a.setFailedAttempts(rs.getInt("failed_attempts"));
        return a;
    }
}

// ═════════════════════════════════════════════════════════════════════════════
//  DAO — TransactionDAO
// ═════════════════════════════════════════════════════════════════════════════

class TransactionDAO {

    void insert(Connection c, String accNum, Transaction t) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO transactions (account_number, type, amount, balance_after, description) VALUES (?,?,?,?,?)")) {
            ps.setString(1, accNum);
            ps.setString(2, t.getType().name());
            ps.setDouble(3, t.getAmount());
            ps.setDouble(4, t.getBalanceAfter());
            ps.setString(5, t.getDescription());
            ps.executeUpdate();
        }
    }

    List<Transaction> findRecent(String accNum, int limit) {
        List<Transaction> list = new ArrayList<>();
        String sql = "SELECT type,amount,balance_after,description,created_at FROM transactions "
                   + "WHERE account_number=? ORDER BY created_at DESC LIMIT ?";
        try (Connection c = ConnectionPool.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, accNum); ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Transaction(
                        Transaction.Type.valueOf(rs.getString("type")),
                        rs.getDouble("amount"), rs.getDouble("balance_after"),
                        rs.getString("description"),
                        rs.getTimestamp("created_at").toLocalDateTime()
                    ));
                }
            }
        } catch (SQLException e) { throw new RuntimeException("findRecent: " + e.getMessage(), e); }
        return list;
    }
}

// ═════════════════════════════════════════════════════════════════════════════
//  SERVICE — BankService  (all operations + atomic DB commits)
// ═════════════════════════════════════════════════════════════════════════════

class BankService {
    private final AccountDAO     accDAO = new AccountDAO();
    private final TransactionDAO txDAO  = new TransactionDAO();

    Optional<Account> findAccount(String num)    { return accDAO.findByNumber(num); }
    List<Account>     getAllAccounts()            { return accDAO.findAll(); }

    boolean deposit(Account acc, double amt) {
        if (!acc.deposit(amt)) return false;
        try (Connection c = ConnectionPool.getInstance().getConnection()) {
            accDAO.updateBalance(c, acc.getAccountNumber(), acc.getBalance());
            Transaction t = new Transaction(Transaction.Type.DEPOSIT, amt, acc.getBalance(), "Cash Deposit");
            txDAO.insert(c, acc.getAccountNumber(), t);
            c.commit(); acc.addHistory(t); return true;
        } catch (SQLException e) { acc.deposit(-amt); throw new RuntimeException(e); }
    }

    boolean withdraw(Account acc, double amt) {
        if (amt > 20_000) { System.out.println("  [!] Max withdrawal is ₹20,000."); return false; }
        if (!acc.withdraw(amt)) return false;
        try (Connection c = ConnectionPool.getInstance().getConnection()) {
            accDAO.updateBalance(c, acc.getAccountNumber(), acc.getBalance());
            Transaction t = new Transaction(Transaction.Type.WITHDRAWAL, amt, acc.getBalance(), "Cash Withdrawal");
            txDAO.insert(c, acc.getAccountNumber(), t);
            c.commit(); acc.addHistory(t); return true;
        } catch (SQLException e) { acc.deposit(amt); throw new RuntimeException(e); }
    }

    boolean transfer(Account from, String toNum, double amt) {
        Optional<Account> toOpt = findAccount(toNum);
        if (toOpt.isEmpty()) return false;
        Account to = toOpt.get();
        if (!from.withdraw(amt)) return false;
        to.deposit(amt);
        try (Connection c = ConnectionPool.getInstance().getConnection()) {
            accDAO.updateBalance(c, from.getAccountNumber(), from.getBalance());
            accDAO.updateBalance(c, to.getAccountNumber(),   to.getBalance());
            Transaction tf = new Transaction(Transaction.Type.TRANSFER, amt, from.getBalance(), "Transfer to "   + to.getMasked());
            Transaction tt = new Transaction(Transaction.Type.DEPOSIT,  amt, to.getBalance(),   "Transfer from " + from.getMasked());
            txDAO.insert(c, from.getAccountNumber(), tf);
            txDAO.insert(c, to.getAccountNumber(),   tt);
            c.commit(); from.addHistory(tf); to.addHistory(tt); return true;
        } catch (SQLException e) { from.deposit(amt); to.withdraw(amt); throw new RuntimeException(e); }
    }

    void recordBalanceInquiry(Account acc) {
        try (Connection c = ConnectionPool.getInstance().getConnection()) {
            Transaction t = new Transaction(Transaction.Type.BALANCE_INQUIRY, 0, acc.getBalance(), "Balance Inquiry");
            txDAO.insert(c, acc.getAccountNumber(), t);
            c.commit(); acc.addHistory(t);
        } catch (SQLException e) { System.err.println("[WARN] Balance inquiry not logged: " + e.getMessage()); }
    }

    void handleFailedPin(Account acc) {
        acc.incrementFailed();
        accDAO.updateLock(acc.getAccountNumber(), acc.isLocked(), acc.getFailedAttempts());
    }

    void handleSuccessfulLogin(Account acc) {
        acc.resetFailed();
        accDAO.updateLock(acc.getAccountNumber(), false, 0);
    }

    void changePin(Account acc, String newPin) {
        accDAO.updatePin(acc.getAccountNumber(), newPin);
        acc.setPin(newPin);
    }

    List<Transaction> getMiniStatement(Account acc, int limit) {
        return txDAO.findRecent(acc.getAccountNumber(), limit);
    }
}

// ═════════════════════════════════════════════════════════════════════════════
//  SERVICE — ATMSession
// ═════════════════════════════════════════════════════════════════════════════

class ATMSession {
    private Account current;
    private boolean auth = false;
    private int txCount  = 0;

    void start(Account a) { current = a; auth = true; txCount = 0; }
    void end()            { current = null; auth = false; txCount = 0; }
    void tick()           { txCount++; }

    boolean   isAuthenticated()   { return auth; }
    Account   getCurrent()        { return current; }
    int       getTxCount()        { return txCount; }
}

// ═════════════════════════════════════════════════════════════════════════════
//  UTIL — Display  (ANSI colors, formatted output)
// ═════════════════════════════════════════════════════════════════════════════

class Display {
    static final String RESET  = "\u001B[0m";
    static final String BOLD   = "\u001B[1m";
    static final String DIM    = "\u001B[2m";
    static final String GREEN  = "\u001B[32m";
    static final String CYAN   = "\u001B[36m";
    static final String YELLOW = "\u001B[33m";
    static final String RED    = "\u001B[31m";
    static final String BLUE   = "\u001B[34m";
    static final String WHITE  = "\u001B[37m";
    private static final int W = 56;

    static void clearScreen() { System.out.print("\033[H\033[2J"); System.out.flush(); }

    static void banner() {
        System.out.println(CYAN + BOLD);
        System.out.println("  ╔══════════════════════════════════════════════════════╗");
        System.out.println("  ║        🏦  JAVA NATIONAL BANK ATM  🏦               ║");
        System.out.println("  ║          Secure · Reliable · MySQL Powered           ║");
        System.out.println("  ╚══════════════════════════════════════════════════════╝");
        System.out.println(RESET);
    }

    static void sep()                  { System.out.println(DIM + "  " + "─".repeat(W) + RESET); }
    static void header(String t)       { System.out.println("\n" + BLUE + BOLD + "  ┌─ " + t.toUpperCase() + " " + "─".repeat(Math.max(0, W - t.length() - 5)) + "┐" + RESET); }
    static void ok(String m)           { System.out.println(GREEN  + BOLD + "  ✔  " + m + RESET); }
    static void err(String m)          { System.out.println(RED    + BOLD + "  ✘  " + m + RESET); }
    static void info(String m)         { System.out.println(CYAN   + "  ℹ  " + m + RESET); }
    static void warn(String m)         { System.out.println(YELLOW + "  ⚠  " + m + RESET); }
    static void prompt(String m)       { System.out.print(WHITE + BOLD + "  ➤  " + m + ": " + RESET); }
    static void menuItem(int n, String l) { System.out.printf(YELLOW + "  [%d] " + WHITE + "%s%n" + RESET, n, l); }
    static void blank()                { System.out.println(); }

    static void receipt(String acc, String name, String type, double amt, double bal) {
        System.out.println(WHITE + BOLD);
        System.out.println("  ┌────────────── TRANSACTION RECEIPT ──────────────┐");
        System.out.printf ("  │  Account   : %-34s│%n", acc);
        System.out.printf ("  │  Name      : %-34s│%n", name);
        System.out.printf ("  │  Type      : %-34s│%n", type);
        System.out.printf ("  │  Amount    : ₹%-33.2f│%n", amt);
        System.out.printf ("  │  Balance   : ₹%-33.2f│%n", bal);
        System.out.println("  │  Status    : SUCCESS ✔                          │");
        System.out.println("  └──────────────────────────────────────────────────┘");
        System.out.print(RESET);
    }

    static void loading(String msg) {
        System.out.print(DIM + "  " + msg);
        for (int i = 0; i < 3; i++) { System.out.print("."); sleep(400); }
        System.out.println(RESET);
    }

    static void sleep(int ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) {} }
}

// ═════════════════════════════════════════════════════════════════════════════
//  UTIL — InputValidator
// ═════════════════════════════════════════════════════════════════════════════

class InputValidator {
    private final Scanner sc;
    InputValidator(Scanner sc) { this.sc = sc; }

    String readNonEmpty(String msg) {
        Display.prompt(msg); String v = sc.nextLine().trim();
        while (v.isEmpty()) { Display.err("Cannot be empty."); Display.prompt(msg); v = sc.nextLine().trim(); }
        return v;
    }

    String readPin(String msg) { Display.prompt(msg); return sc.nextLine().trim(); }

    double readAmount(String msg) {
        while (true) {
            Display.prompt(msg); String v = sc.nextLine().trim();
            try {
                double d = Double.parseDouble(v);
                if (d <= 0) { Display.err("Amount must be positive."); continue; }
                return Math.round(d * 100.0) / 100.0;
            } catch (NumberFormatException e) { Display.err("Enter a valid number."); }
        }
    }

    int readChoice(String msg, int min, int max) {
        while (true) {
            Display.prompt(msg); String v = sc.nextLine().trim();
            try {
                int n = Integer.parseInt(v);
                if (n >= min && n <= max) return n;
                Display.err("Enter " + min + "–" + max + ".");
            } catch (NumberFormatException e) { Display.err("Enter a number."); }
        }
    }

    String readLine() { return sc.nextLine().trim(); }
}

// ═════════════════════════════════════════════════════════════════════════════
//  UI — ATMController  (all menus and user interactions)
// ═════════════════════════════════════════════════════════════════════════════

class ATMController {
    private final BankService    bank  = new BankService();
    private final ATMSession     sess  = new ATMSession();
    private final Scanner        sc    = new Scanner(System.in);
    private final InputValidator inp   = new InputValidator(sc);

    void start() {
        Display.clearScreen();
        Display.banner();
        Display.info("Welcome! Please enter your account number to begin.");
        Display.blank();
        while (true) {
            if (!sess.isAuthenticated()) showLoginMenu();
            else showMainMenu();
        }
    }

    // ── Login ─────────────────────────────────────────────────────────────────

    private void showLoginMenu() {
        Display.sep();
        Display.menuItem(1, "Login");
        Display.menuItem(2, "View Demo Accounts");
        Display.menuItem(0, "Exit");
        Display.blank();
        switch (inp.readChoice("Option", 0, 2)) {
            case 1 -> login();
            case 2 -> showDemoAccounts();
            case 0 -> exit();
        }
    }

    private void login() {
        Display.blank();
        String num = inp.readNonEmpty("Account Number");
        Optional<Account> opt = bank.findAccount(num);

        if (opt.isEmpty()) { Display.err("Account not found."); Display.blank(); return; }
        Account acc = opt.get();

        if (acc.isLocked()) {
            Display.err("Account LOCKED — contact your branch.");
            Display.blank(); return;
        }

        String pin = inp.readPin("PIN");
        Display.loading("Verifying");

        if (acc.validatePin(pin)) {
            bank.handleSuccessfulLogin(acc);
            sess.start(acc);
            Display.ok("Welcome, " + acc.getHolderName() + "!");
        } else {
            bank.handleFailedPin(acc);
            int rem = 3 - acc.getFailedAttempts();
            if (acc.isLocked()) Display.err("Account LOCKED after 3 failed attempts.");
            else Display.err("Wrong PIN. " + rem + " attempt(s) left.");
        }
        Display.blank();
    }

    private void showDemoAccounts() {
        Display.blank();
        Display.header("Demo Accounts");
        System.out.println(Display.CYAN + "  Account No.    Name                  Balance" + Display.RESET);
        Display.sep();
        bank.getAllAccounts().forEach(a ->
            System.out.printf(Display.WHITE + "  %-14s %-22s ₹%.2f%n" + Display.RESET,
                a.getAccountNumber(), a.getHolderName(), a.getBalance())
        );
        System.out.println(Display.DIM + "  (Hint: PIN for 1234567890 is 1234)" + Display.RESET);
        Display.blank();
    }

    // ── Main Menu ─────────────────────────────────────────────────────────────

    private void showMainMenu() {
        Account acc = sess.getCurrent();
        Display.blank(); Display.banner();
        System.out.println(Display.CYAN + "  " + acc.getHolderName()
                + "  |  " + acc.getType() + "  |  " + acc.getMasked() + Display.RESET);
        Display.sep();
        Display.menuItem(1, "Check Balance");
        Display.menuItem(2, "Deposit Cash");
        Display.menuItem(3, "Withdraw Cash");
        Display.menuItem(4, "Fund Transfer");
        Display.menuItem(5, "Mini Statement");
        Display.menuItem(6, "Change PIN");
        Display.menuItem(0, "Logout");
        Display.blank();
        switch (inp.readChoice("Option", 0, 6)) {
            case 1 -> checkBalance();
            case 2 -> deposit();
            case 3 -> withdraw();
            case 4 -> transfer();
            case 5 -> miniStatement();
            case 6 -> changePin();
            case 0 -> logout();
        }
    }

    // ── Operations ────────────────────────────────────────────────────────────

    private void checkBalance() {
        Account acc = sess.getCurrent();
        bank.recordBalanceInquiry(acc);
        Display.blank(); Display.header("Balance");
        System.out.printf(Display.GREEN + Display.BOLD + "  Available : ₹%.2f%n" + Display.RESET, acc.getBalance());
        System.out.printf(Display.DIM   + "  Type      : %s%n  Account   : %s%n" + Display.RESET,
                acc.getType(), acc.getMasked());
        Display.blank(); sess.tick();
    }

    private void deposit() {
        Account acc = sess.getCurrent();
        Display.blank(); Display.header("Cash Deposit");
        double amt = inp.readAmount("Amount (₹)");
        Display.loading("Processing");
        if (bank.deposit(acc, amt)) {
            Display.ok("Deposit of ₹" + String.format("%.2f", amt) + " successful!");
            Display.receipt(acc.getMasked(), acc.getHolderName(), "DEPOSIT", amt, acc.getBalance());
            sess.tick();
        } else { Display.err("Deposit failed."); }
        Display.blank();
    }

    private void withdraw() {
        Account acc = sess.getCurrent();
        Display.blank(); Display.header("Cash Withdrawal");
        Display.info("Max single withdrawal: ₹20,000  |  Multiples of ₹100 only");
        double amt = inp.readAmount("Amount (₹)");
        if (amt % 100 != 0) { Display.err("Must be a multiple of ₹100."); Display.blank(); return; }
        Display.loading("Processing");
        if (bank.withdraw(acc, amt)) {
            Display.ok("Withdrawal of ₹" + String.format("%.2f", amt) + " successful!");
            Display.receipt(acc.getMasked(), acc.getHolderName(), "WITHDRAWAL", amt, acc.getBalance());
            dispenseDenominations(amt);
            sess.tick();
        } else { Display.err("Insufficient balance or limit exceeded."); }
        Display.blank();
    }

    private void dispenseDenominations(double amount) {
        int amt = (int) amount;
        Display.blank(); Display.info("Dispensing notes:");
        for (int d : new int[]{2000, 500, 200, 100}) {
            int n = amt / d;
            if (n > 0) { System.out.printf(Display.WHITE + "  ₹%-6d × %d%n" + Display.RESET, d, n); amt -= n * d; }
        }
    }

    private void transfer() {
        Account acc = sess.getCurrent();
        Display.blank(); Display.header("Fund Transfer");
        String toNum = inp.readNonEmpty("Recipient Account Number");
        if (toNum.equals(acc.getAccountNumber())) { Display.err("Cannot transfer to same account."); Display.blank(); return; }

        Optional<Account> toOpt = bank.findAccount(toNum);
        if (toOpt.isEmpty()) { Display.err("Recipient not found."); Display.blank(); return; }
        Account to = toOpt.get();

        Display.info("To: " + to.getHolderName() + " (" + to.getMasked() + ")");
        double amt = inp.readAmount("Amount (₹)");

        Display.prompt("Confirm transfer of ₹" + String.format("%.2f", amt) + " to " + to.getHolderName() + "? (y/n)");
        if (!inp.readLine().equalsIgnoreCase("y")) { Display.warn("Cancelled."); Display.blank(); return; }

        Display.loading("Processing");
        if (bank.transfer(acc, toNum, amt)) {
            Display.ok("Transfer complete!");
            Display.receipt(acc.getMasked(), acc.getHolderName(), "TRANSFER", amt, acc.getBalance());
            sess.tick();
        } else { Display.err("Transfer failed — insufficient balance."); }
        Display.blank();
    }

    private void miniStatement() {
        Account acc = sess.getCurrent();
        Display.blank(); Display.header("Mini Statement — Last 10 Transactions");
        List<Transaction> txs = bank.getMiniStatement(acc, 10);
        if (txs.isEmpty()) {
            Display.info("No transactions found.");
        } else {
            System.out.println(Display.DIM + "  Date/Time              Type              Amount        Balance" + Display.RESET);
            Display.sep();
            txs.forEach(t -> {
                String color = switch (t.getType()) {
                    case DEPOSIT         -> Display.GREEN;
                    case WITHDRAWAL, TRANSFER -> Display.RED;
                    default              -> Display.CYAN;
                };
                System.out.println("  " + color + t + Display.RESET);
            });
        }
        Display.blank(); sess.tick();
    }

    private void changePin() {
        Account acc = sess.getCurrent();
        Display.blank(); Display.header("Change PIN");
        if (!acc.validatePin(inp.readPin("Current PIN"))) {
            Display.err("Incorrect PIN."); Display.blank(); return;
        }
        String np = inp.readPin("New PIN (4-6 digits)");
        if (!np.matches("\\d{4,6}")) { Display.err("PIN must be 4-6 digits."); Display.blank(); return; }
        if (!np.equals(inp.readPin("Confirm new PIN"))) { Display.err("PINs do not match."); Display.blank(); return; }
        bank.changePin(acc, np);
        Display.ok("PIN changed successfully!");
        Display.blank();
    }

    // ── Session ───────────────────────────────────────────────────────────────

    private void logout() {
        Display.blank();
        Display.info("Session transactions: " + sess.getTxCount());
        Display.loading("Logging out");
        sess.end();
        Display.ok("Logged out. Thank you for banking with us!");
        Display.blank(); Display.banner();
    }

    private void exit() {
        Display.blank();
        Display.ok("Thank you for using Java National Bank ATM. Goodbye!");
        ConnectionPool.getInstance().shutdown();
        sc.close();
        System.exit(0);
    }
}
