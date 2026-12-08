package ua.kpi.ircclient.repository;

import ua.kpi.ircclient.model.Message;

import static ua.kpi.ircclient.service.IrcClientService.tr;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MessageHistoryStore implements AutoCloseable {

    private final DatabaseContext context;

    public MessageHistoryStore() {
        this.context = new DatabaseContext();
    }

    public synchronized void save(Message message) {
        String sql = """
                INSERT INTO message_history
                    (profile_id, target, sender, message_text, message_type, sent_at, is_delivered)
                VALUES (?, ?, ?, ?, ?, ?, ?)""";
        try (PreparedStatement ps = context.getConnection()
                .prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, message.getProfileId());
            ps.setString(2, message.getTarget());
            ps.setString(3, message.getSender());
            ps.setString(4, message.getText());
            ps.setString(5, toDbType(message.getType()));
            ps.setString(6, DatabaseContext.toDbTime(message.getSentAt()));
            ps.setInt(7, message.isDelivered() ? 1 : 0);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    message.setId(keys.getLong(1));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException(tr("Не вдалося зберегти повідомлення в історії"), e);
        }
    }

    public synchronized List<Message> findAll() {
        return query("SELECT * FROM message_history ORDER BY sent_at", List.of());
    }

    public synchronized List<Message> findBy(String target) {
        return query("SELECT * FROM message_history WHERE target = ? COLLATE NOCASE ORDER BY sent_at",
                List.of(target));
    }

    public synchronized List<Message> findByTarget(long profileId, String target, LocalDateTime before, int limit) {
        String sql = """
                SELECT * FROM message_history
                WHERE profile_id = ? AND target = ? COLLATE NOCASE AND sent_at < ?
                ORDER BY sent_at DESC
                LIMIT ?""";
        List<Message> result = query(sql, List.of(profileId, target, DatabaseContext.toDbTime(before), limit));
        Collections.reverse(result);
        return result;
    }

    public synchronized void clear() {
        try (Statement st = context.getConnection().createStatement()) {
            st.executeUpdate("DELETE FROM message_history");
        } catch (SQLException e) {
            throw new IllegalStateException(tr("Не вдалося очистити історію"), e);
        }
    }

    @Override
    public void close() {
        context.close();
    }

    private static String toDbType(String type) {
        return type.toLowerCase(Locale.ROOT);
    }

    private static String fromDbType(String type) {
        return type.toUpperCase(Locale.ROOT);
    }

    private List<Message> query(String sql, List<Object> params) {
        List<Message> result = new ArrayList<>();
        try (PreparedStatement ps = context.getConnection().prepareStatement(sql)) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Message message = new Message(
                            rs.getLong("profile_id"),
                            rs.getString("target"),
                            rs.getString("sender"),
                            rs.getString("message_text"),
                            fromDbType(rs.getString("message_type")),
                            DatabaseContext.fromDbTime(rs.getString("sent_at")),
                            rs.getInt("is_delivered") == 1);
                    message.setId(rs.getLong("message_id"));
                    result.add(message);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException(tr("Не вдалося прочитати історію повідомлень"), e);
        }
        return result;
    }
}
