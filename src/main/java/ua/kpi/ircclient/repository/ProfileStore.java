package ua.kpi.ircclient.repository;

import ua.kpi.ircclient.model.ServerProfile;

import static ua.kpi.ircclient.service.IrcClientService.tr;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class ProfileStore implements AutoCloseable {

    private final DatabaseContext context;

    public ProfileStore() {
        this.context = new DatabaseContext();
    }

    public synchronized void save(ServerProfile profile) {
        String upsert = """
                INSERT INTO connection_profiles
                    (host, port, use_tls, nickname, username, real_name, last_connected_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (host, port, nickname) DO UPDATE SET
                    use_tls = excluded.use_tls,
                    username = excluded.username,
                    real_name = excluded.real_name,
                    last_connected_at = excluded.last_connected_at""";
        String selectId = "SELECT profile_id FROM connection_profiles WHERE host = ? AND port = ? AND nickname = ?";
        try (PreparedStatement ps = context.getConnection().prepareStatement(upsert);
             PreparedStatement idPs = context.getConnection().prepareStatement(selectId)) {
            ps.setString(1, profile.getHost());
            ps.setInt(2, profile.getPort());
            ps.setInt(3, profile.isUseTls() ? 1 : 0);
            ps.setString(4, profile.getNickname());
            ps.setString(5, profile.getUsername());
            ps.setString(6, profile.getRealName());
            ps.setString(7, DatabaseContext.toDbTime(profile.getLastConnectedAt()));
            ps.executeUpdate();

            idPs.setString(1, profile.getHost());
            idPs.setInt(2, profile.getPort());
            idPs.setString(3, profile.getNickname());
            try (ResultSet rs = idPs.executeQuery()) {
                if (rs.next()) {
                    profile.setId(rs.getLong(1));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException(tr("Не вдалося зберегти профіль підключення"), e);
        }
    }

    public synchronized List<ServerProfile> findAll() {
        return query("SELECT * FROM connection_profiles ORDER BY last_connected_at DESC", null);
    }

    public synchronized List<ServerProfile> findBy(String host) {
        return query("SELECT * FROM connection_profiles WHERE host = ? ORDER BY last_connected_at DESC", host);
    }

    public synchronized boolean delete(long profileId) {
        try (PreparedStatement ps = context.getConnection()
                .prepareStatement("DELETE FROM connection_profiles WHERE profile_id = ?")) {
            ps.setLong(1, profileId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new IllegalStateException(tr("Не вдалося видалити профіль підключення"), e);
        }
    }

    public synchronized void clear() {
        try (Statement st = context.getConnection().createStatement()) {
            st.executeUpdate("DELETE FROM connection_profiles");
        } catch (SQLException e) {
            throw new IllegalStateException(tr("Не вдалося очистити профілі"), e);
        }
    }

    public synchronized void saveChannel(long profileId, String name, String topic, String modes,
                                         LocalDateTime lastJoinedAt) {
        String sql = """
                INSERT INTO channels (profile_id, name, topic, modes, last_joined_at)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (profile_id, name) DO UPDATE SET
                    topic = COALESCE(excluded.topic, topic),
                    modes = COALESCE(excluded.modes, modes),
                    last_joined_at = COALESCE(excluded.last_joined_at, last_joined_at)""";
        try (PreparedStatement ps = context.getConnection().prepareStatement(sql)) {
            ps.setLong(1, profileId);
            ps.setString(2, name);
            ps.setString(3, topic);
            ps.setString(4, modes);
            ps.setString(5, DatabaseContext.toDbTime(lastJoinedAt));
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(tr("Не вдалося зберегти інформацію про канал {0}", name), e);
        }
    }

    public synchronized List<String> findChannels(long profileId) {
        String sql = """
                SELECT name FROM channels
                WHERE profile_id = ? AND last_joined_at IS NOT NULL
                ORDER BY last_joined_at DESC""";
        List<String> channels = new ArrayList<>();
        try (PreparedStatement ps = context.getConnection().prepareStatement(sql)) {
            ps.setLong(1, profileId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    channels.add(rs.getString(1));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException(tr("Не вдалося прочитати список каналів"), e);
        }
        return channels;
    }

    public synchronized String getSetting(String key) {
        try (PreparedStatement ps = context.getConnection()
                .prepareStatement("SELECT setting_value FROM settings WHERE setting_key = ?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        } catch (SQLException e) {
            throw new IllegalStateException(tr("Не вдалося прочитати налаштування {0}", key), e);
        }
    }

    public synchronized void saveSetting(String key, String value) {
        String sql = """
                INSERT INTO settings (setting_key, setting_value) VALUES (?, ?)
                ON CONFLICT (setting_key) DO UPDATE SET setting_value = excluded.setting_value""";
        try (PreparedStatement ps = context.getConnection().prepareStatement(sql)) {
            ps.setString(1, key);
            ps.setString(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(tr("Не вдалося зберегти налаштування {0}", key), e);
        }
    }

    @Override
    public void close() {
        context.close();
    }

    private List<ServerProfile> query(String sql, String param) {
        List<ServerProfile> result = new ArrayList<>();
        try (PreparedStatement ps = context.getConnection().prepareStatement(sql)) {
            if (param != null) {
                ps.setString(1, param);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ServerProfile profile = new ServerProfile(
                            rs.getString("host"),
                            rs.getInt("port"),
                            rs.getInt("use_tls") == 1,
                            rs.getString("nickname"),
                            rs.getString("username"),
                            rs.getString("real_name"));
                    profile.setId(rs.getLong("profile_id"));
                    profile.setLastConnectedAt(DatabaseContext.fromDbTime(rs.getString("last_connected_at")));
                    result.add(profile);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException(tr("Не вдалося прочитати профілі підключення"), e);
        }
        return result;
    }
}
