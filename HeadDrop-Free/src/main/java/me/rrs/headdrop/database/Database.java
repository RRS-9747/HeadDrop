package me.rrs.headdrop.database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import dev.dejvokep.boostedyaml.YamlDocument;
import me.rrs.headdrop.HeadDrop;
import org.bukkit.Bukkit;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;

public class Database {

    @FunctionalInterface
    private interface RowMapper<T> {
        T map(ResultSet rs) throws SQLException;
    }

    public record MarketEntry(int id, UUID sellerUuid, String sellerName, String headType,
                              double price, String status, String category, String itemData) {}

    public record SoldNotification(int id, String headType, double price, String buyerName) {}

    public record PlayerBountySummary(UUID targetUuid, String targetName, double totalAmount, int bountyCount) {}

    private final YamlDocument config = HeadDrop.getInstance().getConfiguration();
    private final Logger logger = HeadDrop.getInstance().getLogger();
    private boolean isSQLite;
    private HikariDataSource dataSource;

    public void setupDataSource() {
        String connectionString = config.getString("Database.URL", "jdbc:sqlite:HeadDrop.sqlite");
        if (connectionString == null || connectionString.isBlank()) {
            connectionString = "jdbc:sqlite:HeadDrop.sqlite";
        }
        String username = config.getString("Database.User");
        String password = config.getString("Database.Password");

        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setPoolName("HeadDrop-Hikari");

        if (connectionString.contains("mysql")) {
            isSQLite = false;
            hikariConfig.setDriverClassName("com.mysql.cj.jdbc.Driver");
            hikariConfig.setJdbcUrl(connectionString);
            hikariConfig.setUsername(username);
            hikariConfig.setPassword(password);
            hikariConfig.setMaximumPoolSize(10);
            hikariConfig.addDataSourceProperty("cachePrepStmts", "true");
            hikariConfig.addDataSourceProperty("prepStmtCacheSize", "250");
            hikariConfig.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        } else if (connectionString.contains("sqlite")) {
            isSQLite = true;
            hikariConfig.setDriverClassName("org.sqlite.JDBC");
            File dataFolder = HeadDrop.getInstance().getDataFolder();
            File dbFile = new File(dataFolder, connectionString.replace("jdbc:sqlite:", ""));
            hikariConfig.setJdbcUrl("jdbc:sqlite:" + dbFile.getAbsolutePath());
            hikariConfig.setMaximumPoolSize(1);
        } else {
            throw new IllegalArgumentException("Unsupported database type: " + connectionString);
        }

        hikariConfig.setConnectionTimeout(30000);
        hikariConfig.setIdleTimeout(600000);
        hikariConfig.setMaxLifetime(1800000);
        hikariConfig.setLeakDetectionThreshold(2000);

        this.dataSource = new HikariDataSource(hikariConfig);

        if (isSQLite) {
            try (Connection conn = dataSource.getConnection();
                 Statement stmt = conn.createStatement()) {
                stmt.execute("PRAGMA journal_mode=WAL;");
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to enable SQLite WAL mode", e);
            }
        }
    }

    public void createTable() {
        String createHeadDrop = isSQLite
                ? """
                  CREATE TABLE IF NOT EXISTS headdrop (
                      name TEXT,
                      uuid TEXT,
                      data INTEGER,
                      last_updated TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                      PRIMARY KEY (name, uuid)
                  );
                  """
                : """
                  CREATE TABLE IF NOT EXISTS headdrop (
                      name VARCHAR(16),
                      uuid VARCHAR(36),
                      data INT,
                      last_updated TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                      PRIMARY KEY (name, uuid)
                  );
                  """;

        String createBounties = """
                CREATE TABLE IF NOT EXISTS premium_bounties (
                    uuid VARCHAR(36),
                    mob_type VARCHAR(32),
                    kills INTEGER DEFAULT 0,
                    completed BOOLEAN DEFAULT FALSE,
                    PRIMARY KEY (uuid, mob_type)
                );
                """;

        String createAchievements = """
                CREATE TABLE IF NOT EXISTS premium_achievements (
                    uuid VARCHAR(36),
                    achievement_id VARCHAR(64),
                    unlocked_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (uuid, achievement_id)
                );
                """;

        String createCollectedHeads = """
                CREATE TABLE IF NOT EXISTS premium_collected_heads (
                    uuid VARCHAR(36),
                    head_type VARCHAR(64),
                    PRIMARY KEY (uuid, head_type)
                );
                """;

        String autoInc = isSQLite ? "AUTOINCREMENT" : "AUTO_INCREMENT";
        String createMarket = """
                CREATE TABLE IF NOT EXISTS premium_market (
                    id INTEGER PRIMARY KEY %s,
                    seller_uuid VARCHAR(36),
                    seller_name VARCHAR(16),
                    head_type VARCHAR(64),
                    price DOUBLE,
                    status VARCHAR(16) DEFAULT 'ACTIVE',
                    category VARCHAR(32) DEFAULT 'MOB',
                    item_data TEXT,
                    buyer_name VARCHAR(16),
                    notified BOOLEAN DEFAULT FALSE,
                    listed_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                );
                """.formatted(autoInc);

        String createPlayerBounties = """
                CREATE TABLE IF NOT EXISTS premium_player_bounties (
                    id INTEGER PRIMARY KEY %s,
                    target_uuid VARCHAR(36),
                    target_name VARCHAR(16),
                    placer_uuid VARCHAR(36),
                    placer_name VARCHAR(16),
                    amount DOUBLE,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                );
                """.formatted(autoInc);

        execute(createHeadDrop);
        execute(createBounties);
        execute(createAchievements);
        execute(createCollectedHeads);
        execute(createMarket);
        execute(createPlayerBounties);
        addMissingColumns();
    }

    private void addMissingColumns() {
        if (dataSource == null) return;
        try (Connection conn = dataSource.getConnection()) {
            Set<String> headDropCols = getColumns(conn, "headdrop");
            if (!headDropCols.contains("last_updated")) {
                if (isSQLite) {
                    executeOn(conn, "ALTER TABLE headdrop ADD COLUMN last_updated TIMESTAMP");
                    executeOn(conn, "UPDATE headdrop SET last_updated = datetime('now') WHERE last_updated IS NULL");
                    logger.info("Column 'last_updated' added to SQLite database.");
                } else {
                    executeOn(conn, "ALTER TABLE headdrop ADD COLUMN last_updated TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP");
                    logger.info("Column 'last_updated' added to MySQL database.");
                }
            }

            Set<String> marketCols = getColumns(conn, "premium_market");
            ensureColumn(conn, "premium_market", marketCols, "status", "VARCHAR(16) DEFAULT 'ACTIVE'");
            ensureColumn(conn, "premium_market", marketCols, "category", "VARCHAR(32) DEFAULT 'MOB'");
            ensureColumn(conn, "premium_market", marketCols, "item_data", "TEXT");
            ensureColumn(conn, "premium_market", marketCols, "buyer_name", "VARCHAR(16)");
            ensureColumn(conn, "premium_market", marketCols, "notified", "BOOLEAN DEFAULT FALSE");
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Error verifying database column migrations.", e);
        }
    }

    private Set<String> getColumns(Connection conn, String table) {
        Set<String> columns = new HashSet<>();
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT * FROM " + table + " LIMIT 1")) {
            ResultSetMetaData meta = rs.getMetaData();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                columns.add(meta.getColumnName(i).toLowerCase(Locale.ROOT));
            }
        } catch (SQLException ignored) {
        }
        return columns;
    }

    private void ensureColumn(Connection conn, String table, Set<String> existingCols, String column, String definition) {
        if (!existingCols.contains(column.toLowerCase(Locale.ROOT))) {
            try {
                executeOn(conn, "ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
            } catch (SQLException ignored) {
            }
        }
    }

    private void executeOn(Connection conn, String sql) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.execute();
        }
    }

    private String nowSql() {
        return isSQLite ? "datetime('now')" : "NOW()";
    }

    // region Core Player Data
    public int getDataByUuid(String uuid) {
        return queryOne("SELECT data FROM headdrop WHERE uuid = ?", rs -> rs.getInt("data"), 0, uuid);
    }

    public Integer getDataByName(String name) {
        return queryOne("SELECT data FROM headdrop WHERE name = ?", rs -> rs.getInt("data"), 0, name);
    }

    public Set<String> getCollectedHeadNames(String uuid) {
        return querySet("SELECT head_type FROM premium_collected_heads WHERE uuid = ?", rs -> rs.getString("head_type"), uuid);
    }

    public void recordCollectedHead(UUID playerUuid, String headType) {
        if (playerUuid == null || headType == null || headType.isBlank()) return;
        String sql = isSQLite
                ? "INSERT OR IGNORE INTO premium_collected_heads (uuid, head_type) VALUES (?, ?)"
                : "INSERT IGNORE INTO premium_collected_heads (uuid, head_type) VALUES (?, ?)";
        execute(sql, playerUuid.toString(), headType.toUpperCase(Locale.ROOT));
    }

    public void updateDataByUuid(String uuid, String name, int data) {
        boolean exists = queryOne("SELECT 1 FROM headdrop WHERE uuid = ?", rs -> true, false, uuid);
        if (exists) {
            execute("UPDATE headdrop SET name = ?, data = ?, last_updated = " + nowSql() + " WHERE uuid = ?", name, data, uuid);
        } else {
            execute("INSERT INTO headdrop (name, uuid, data, last_updated) VALUES (?, ?, ?, " + nowSql() + ")", name, uuid, data);
        }
    }

    public void updateDataByName(String name, int data) {
        boolean exists = queryOne("SELECT 1 FROM headdrop WHERE name = ?", rs -> true, false, name);
        if (exists) {
            execute("UPDATE headdrop SET data = ?, last_updated = " + nowSql() + " WHERE name = ?", data, name);
        } else {
            var onlinePlayer = Bukkit.getPlayer(name);
            String uuidStr = onlinePlayer != null
                    ? onlinePlayer.getUniqueId().toString()
                    : UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)).toString();
            execute("INSERT INTO headdrop (name, uuid, data, last_updated) VALUES (?, ?, ?, " + nowSql() + ")", name, uuidStr, data);
        }
    }

    public Map<String, Integer> getPlayerData() {
        Map<String, Integer> playerData = new HashMap<>();
        if (dataSource == null) return playerData;
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement("SELECT name, data FROM headdrop");
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                playerData.put(rs.getString("name"), rs.getInt("data"));
            }
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Database error", e);
        }
        return playerData;
    }

    public void cleanupOldData(int days) {
        String sql = isSQLite
                ? "DELETE FROM headdrop WHERE last_updated < datetime('now', '-' || ? || ' days')"
                : "DELETE FROM headdrop WHERE last_updated < NOW() - INTERVAL ? DAY";
        int deleted = execute(sql, days);
        if (deleted > 0) {
            logger.info("Cleaned up " + deleted + " rows older than " + days + " days.");
        }
    }
    // endregion

    // region Bounties
    public int getBountyProgress(UUID playerUuid, String mobType) {
        return queryOne("SELECT kills FROM premium_bounties WHERE uuid = ? AND mob_type = ?",
                rs -> rs.getInt("kills"), 0, playerUuid.toString(), mobType);
    }

    public boolean isBountyCompleted(UUID playerUuid, String mobType) {
        return queryOne("SELECT completed FROM premium_bounties WHERE uuid = ? AND mob_type = ?",
                rs -> rs.getBoolean("completed"), false, playerUuid.toString(), mobType);
    }

    public void updateBountyProgress(UUID playerUuid, String mobType, int kills, boolean completed) {
        String sql = isSQLite
                ? "INSERT INTO premium_bounties (uuid, mob_type, kills, completed) VALUES (?, ?, ?, ?) "
                        + "ON CONFLICT(uuid, mob_type) DO UPDATE SET kills = excluded.kills, completed = excluded.completed"
                : "INSERT INTO premium_bounties (uuid, mob_type, kills, completed) VALUES (?, ?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE kills = VALUES(kills), completed = VALUES(completed)";
        execute(sql, playerUuid.toString(), mobType, kills, completed);
    }

    public void removeBountyData(String mobType) {
        execute("DELETE FROM premium_bounties WHERE mob_type = ?", mobType);
    }

    public void clearAllBountyData() {
        execute("DELETE FROM premium_bounties");
    }

    public void addPlayerBounty(UUID targetUuid, String targetName, UUID placerUuid, String placerName, double amount) {
        execute("INSERT INTO premium_player_bounties (target_uuid, target_name, placer_uuid, placer_name, amount) VALUES (?, ?, ?, ?, ?)",
                targetUuid.toString(), targetName, placerUuid.toString(), placerName, amount);
    }

    public List<PlayerBountySummary> getPlayerBountySummaries() {
        return queryList(
                "SELECT target_uuid, MAX(target_name) AS target_name, SUM(amount) AS total_amount, COUNT(*) AS bounty_count "
                        + "FROM premium_player_bounties GROUP BY target_uuid ORDER BY total_amount DESC",
                rs -> new PlayerBountySummary(
                        UUID.fromString(rs.getString("target_uuid")),
                        rs.getString("target_name"),
                        rs.getDouble("total_amount"),
                        rs.getInt("bounty_count")));
    }

    public double getTotalPlayerBounty(UUID targetUuid) {
        return queryOne(
                "SELECT COALESCE(SUM(amount), 0) FROM premium_player_bounties WHERE target_uuid = ?",
                rs -> rs.getDouble(1),
                0.0,
                targetUuid.toString());
    }

    public synchronized double claimPlayerBounties(UUID targetUuid) {
        if (dataSource == null || targetUuid == null) return 0.0;
        String uuidStr = targetUuid.toString();
        try (Connection conn = dataSource.getConnection()) {
            boolean prevAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                double total = 0.0;
                try (PreparedStatement sel = conn.prepareStatement(
                        "SELECT COALESCE(SUM(amount), 0) FROM premium_player_bounties WHERE target_uuid = ?")) {
                    sel.setString(1, uuidStr);
                    try (ResultSet rs = sel.executeQuery()) {
                        if (rs.next()) {
                            total = rs.getDouble(1);
                        }
                    }
                }
                if (total > 0.0) {
                    try (PreparedStatement del = conn.prepareStatement(
                            "DELETE FROM premium_player_bounties WHERE target_uuid = ?")) {
                        del.setString(1, uuidStr);
                        del.executeUpdate();
                    }
                }
                conn.commit();
                return total;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(prevAutoCommit);
            }
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Database error while claiming player bounties", e);
            return 0.0;
        }
    }
    // endregion

    // region Achievements
    public boolean isAchievementUnlocked(UUID playerUuid, String achievementId) {
        return queryOne("SELECT 1 FROM premium_achievements WHERE uuid = ? AND achievement_id = ?",
                rs -> true, false, playerUuid.toString(), achievementId);
    }

    public void unlockAchievement(UUID playerUuid, String achievementId) {
        String sql = isSQLite
                ? "INSERT OR IGNORE INTO premium_achievements (uuid, achievement_id) VALUES (?, ?)"
                : "INSERT IGNORE INTO premium_achievements (uuid, achievement_id) VALUES (?, ?)";
        execute(sql, playerUuid.toString(), achievementId);
    }

    public Set<String> getUnlockedAchievements(UUID playerUuid) {
        return querySet("SELECT achievement_id FROM premium_achievements WHERE uuid = ?",
                rs -> rs.getString("achievement_id"), playerUuid.toString());
    }
    // endregion

    // region Market
    public void addMarketListing(UUID sellerUuid, String sellerName, String headType, double price, String category) {
        addMarketListing(sellerUuid, sellerName, headType, price, category, null);
    }

    public void addMarketListing(UUID sellerUuid, String sellerName, String headType, double price, String category, String itemData) {
        execute("INSERT INTO premium_market (seller_uuid, seller_name, head_type, price, status, category, item_data) VALUES (?, ?, ?, ?, 'ACTIVE', ?, ?)",
                sellerUuid.toString(), sellerName, headType, price, category, itemData);
    }

    public void removeMarketListing(int id) {
        execute("DELETE FROM premium_market WHERE id = ?", id);
    }

    public boolean claimMarketListing(int id, UUID sellerUuid) {
        return execute("DELETE FROM premium_market WHERE id = ? AND seller_uuid = ? AND status IN ('EXPIRED', 'CANCELLED')",
                id, sellerUuid.toString()) > 0;
    }

    public void updateMarketStatus(int id, String status) {
        execute("UPDATE premium_market SET status = ? WHERE id = ?", status, id);
    }

    public boolean cancelActiveListing(int id) {
        return execute("UPDATE premium_market SET status = 'CANCELLED' WHERE id = ? AND status = 'ACTIVE'", id) > 0;
    }

    public List<MarketEntry> getMarketListings() {
        return queryList(
                "SELECT id, seller_uuid, seller_name, head_type, price, status, category, item_data FROM premium_market WHERE status = 'ACTIVE' ORDER BY id DESC",
                Database::mapMarketEntry);
    }

    public List<MarketEntry> getClaimableListings(UUID sellerUuid) {
        return queryList(
                "SELECT id, seller_uuid, seller_name, head_type, price, status, category, item_data FROM premium_market WHERE seller_uuid = ? AND status IN ('EXPIRED', 'CANCELLED') ORDER BY id DESC",
                Database::mapMarketEntry, sellerUuid.toString());
    }

    public boolean markSold(int id, String buyerName) {
        return execute("UPDATE premium_market SET status = 'SOLD', buyer_name = ?, notified = FALSE WHERE id = ? AND status = 'ACTIVE'",
                buyerName, id) > 0;
    }

    public List<SoldNotification> getUnnotifiedSales(UUID sellerUuid) {
        return queryList(
                "SELECT id, head_type, price, buyer_name FROM premium_market WHERE seller_uuid = ? AND status = 'SOLD' AND (notified IS NULL OR notified = FALSE)",
                rs -> new SoldNotification(rs.getInt("id"), rs.getString("head_type"), rs.getDouble("price"), rs.getString("buyer_name")),
                sellerUuid.toString());
    }

    public void markSaleNotified(int id) {
        execute("UPDATE premium_market SET notified = TRUE WHERE id = ?", id);
    }

    public int getPlayerListingCount(UUID sellerUuid) {
        return queryOne("SELECT COUNT(*) FROM premium_market WHERE seller_uuid = ? AND status = 'ACTIVE'",
                rs -> rs.getInt(1), 0, sellerUuid.toString());
    }

    public void expireOldListings(int days) {
        if (days <= 0) return;
        String sql = isSQLite
                ? "UPDATE premium_market SET status = 'EXPIRED' WHERE status = 'ACTIVE' AND listed_at < datetime('now', '-' || ? || ' days')"
                : "UPDATE premium_market SET status = 'EXPIRED' WHERE status = 'ACTIVE' AND listed_at < NOW() - INTERVAL ? DAY";
        execute(sql, days);
    }

    private static MarketEntry mapMarketEntry(ResultSet rs) throws SQLException {
        String status = rs.getString("status");
        String category = rs.getString("category");
        return new MarketEntry(
                rs.getInt("id"),
                UUID.fromString(rs.getString("seller_uuid")),
                rs.getString("seller_name"),
                rs.getString("head_type"),
                rs.getDouble("price"),
                status != null ? status : "ACTIVE",
                category != null ? category : "MOB",
                rs.getString("item_data")
        );
    }
    // endregion

    // region JDBC Helpers
    private int execute(String sql, Object... params) {
        if (dataSource == null) return 0;
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            bindParams(stmt, params);
            return stmt.executeUpdate();
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Database error", e);
            return 0;
        }
    }

    private <T> T queryOne(String sql, RowMapper<T> mapper, T defaultValue, Object... params) {
        if (dataSource == null) return defaultValue;
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            bindParams(stmt, params);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return mapper.map(rs);
                }
            }
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Database error", e);
        }
        return defaultValue;
    }

    private <T> List<T> queryList(String sql, RowMapper<T> mapper, Object... params) {
        List<T> list = new ArrayList<>();
        if (dataSource == null) return list;
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            bindParams(stmt, params);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    list.add(mapper.map(rs));
                }
            }
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Database error", e);
        }
        return list;
    }

    private <T> Set<T> querySet(String sql, RowMapper<T> mapper, Object... params) {
        Set<T> set = new HashSet<>();
        if (dataSource == null) return set;
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            bindParams(stmt, params);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    set.add(mapper.map(rs));
                }
            }
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Database error", e);
        }
        return set;
    }

    private static void bindParams(PreparedStatement stmt, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            stmt.setObject(i + 1, params[i]);
        }
    }
    // endregion

    public void close() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }

    public HikariDataSource getDataSource() {
        return dataSource;
    }
}
