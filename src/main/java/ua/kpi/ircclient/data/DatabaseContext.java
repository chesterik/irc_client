package ua.kpi.ircclient.data;

import static ua.kpi.ircclient.service.IrcClientService.tr;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class DatabaseContext implements AutoCloseable {

    public static final String DEFAULT_URL = "jdbc:sqlite:irc_client.db";

    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS");

    public static String toDbTime(LocalDateTime time) {
        return time == null ? null : TIMESTAMP.format(time);
    }

    public static LocalDateTime fromDbTime(String value) {
        return value == null ? null : LocalDateTime.parse(value);
    }

    private static final String CREATE_CONNECTION_PROFILES = """
            CREATE TABLE IF NOT EXISTS connection_profiles (
                profile_id        INTEGER PRIMARY KEY AUTOINCREMENT,
                host              TEXT    NOT NULL,
                port              INTEGER NOT NULL CHECK (port BETWEEN 1 AND 65535),
                use_tls           INTEGER NOT NULL DEFAULT 1 CHECK (use_tls IN (0, 1)),
                nickname          TEXT    NOT NULL,
                username          TEXT    NOT NULL,
                real_name         TEXT,
                last_connected_at TEXT,
                UNIQUE (host, port, nickname)
            )""";

    private static final String CREATE_CHANNELS = """
            CREATE TABLE IF NOT EXISTS channels (
                channel_id     INTEGER PRIMARY KEY AUTOINCREMENT,
                profile_id     INTEGER NOT NULL
                               REFERENCES connection_profiles (profile_id) ON DELETE CASCADE,
                name           TEXT    NOT NULL,
                topic          TEXT,
                modes          TEXT,
                last_joined_at TEXT,
                UNIQUE (profile_id, name)
            )""";

    private static final String CREATE_MESSAGE_HISTORY = """
            CREATE TABLE IF NOT EXISTS message_history (
                message_id   INTEGER PRIMARY KEY AUTOINCREMENT,
                profile_id   INTEGER NOT NULL
                             REFERENCES connection_profiles (profile_id) ON DELETE CASCADE,
                target       TEXT    NOT NULL,
                sender       TEXT    NOT NULL,
                message_text TEXT    NOT NULL,
                message_type TEXT    NOT NULL DEFAULT 'privmsg'
                             CHECK (message_type IN ('privmsg', 'notice', 'system')),
                sent_at      TEXT    NOT NULL,
                is_delivered INTEGER NOT NULL DEFAULT 1 CHECK (is_delivered IN (0, 1))
            )""";

    private static final String CREATE_MESSAGE_HISTORY_INDEX = """
            CREATE INDEX IF NOT EXISTS ix_message_history_profile_target_sent_at
                ON message_history (profile_id, target, sent_at)""";

    private static final String CREATE_SETTINGS = """
            CREATE TABLE IF NOT EXISTS settings (
                setting_key   TEXT PRIMARY KEY,
                setting_value TEXT NOT NULL
            )""";

    private static final String[][] TABLES = {
            {"connection_profiles", "ConnectionProfiles", CREATE_CONNECTION_PROFILES},
            {"channels", "Channels", CREATE_CHANNELS},
            {"message_history", "MessageHistory", CREATE_MESSAGE_HISTORY},
            {"settings", "Settings", CREATE_SETTINGS}
    };

    private final Connection connection;

    public DatabaseContext() {
        this(DEFAULT_URL);
    }

    public DatabaseContext(String url) {
        try {
            connection = DriverManager.getConnection(url);
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON");
                st.execute("PRAGMA busy_timeout = 3000");
            }
        } catch (SQLException e) {
            throw new IllegalStateException(tr("Не вдалося відкрити базу даних: {0}", url), e);
        }
    }

    private String findTableName(String... names) throws SQLException {
        String sql = "SELECT name FROM sqlite_master WHERE type = 'table' AND lower(name) = lower(?)";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            for (String name : names) {
                ps.setString(1, name);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getString(1);
                    }
                }
            }
        }
        return null;
    }

    private static List<String> columnsOf(Statement st, String table) throws SQLException {
        List<String> columns = new ArrayList<>();
        try (ResultSet rs = st.executeQuery("PRAGMA table_info(\"" + table + "\")")) {
            while (rs.next()) {
                columns.add(rs.getString("name"));
            }
        }
        return columns;
    }

    private static String plainName(String name) {
        return name.replace("_", "").toLowerCase(Locale.ROOT);
    }

    public Connection getConnection() {
        return connection;
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (SQLException ignored) {
        }
    }
}
