package ua.kpi.ircclient.ui.controller;

import static ua.kpi.ircclient.service.IrcClientService.tr;
import static ua.kpi.ircclient.ui.controller.MainController.SYSTEM;
import static ua.kpi.ircclient.ui.controller.MainController.SYS_ERROR;
import static ua.kpi.ircclient.ui.controller.MainController.SYS_JOIN;
import static ua.kpi.ircclient.ui.controller.MainController.SYS_PART;
import static ua.kpi.ircclient.ui.controller.MainController.SYS_TOPIC;

import javafx.geometry.Pos;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import ua.kpi.ircclient.data.Message;
import ua.kpi.ircclient.protocol.IrcMessage;
import ua.kpi.ircclient.service.IrcClientService;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Pattern;

final class ChatCells {

    static final DateTimeFormatter FULL_DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    private static final double NICK_COLUMN_WIDTH = 130;
    private static final double TIME_COLUMN_WIDTH = 76;
    private static final char CTCP = '\u0001';
    private static final Pattern IRC_FORMATTING =
            Pattern.compile("\\x03(\\d{1,2}(,\\d{1,2})?)?|[\\x02\\x0F\\x11\\x16\\x1D\\x1E\\x1F]");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("dd.MM HH:mm");

    private ChatCells() {
    }


    static boolean isCtcp(String text) {
        return text != null && text.length() > 1 && text.charAt(0) == CTCP;
    }

    static boolean isAction(String text) {
        return text != null && text.startsWith(CTCP + "ACTION ");
    }

    static String ctcpBody(String text) {
        int end = text.charAt(text.length() - 1) == CTCP ? text.length() - 1 : text.length();
        return text.substring(1, Math.max(1, end));
    }

    static String stripFormatting(String text) {
        return text == null ? "" : IRC_FORMATTING.matcher(text).replaceAll("");
    }

    static String reasonSuffix(String reason) {
        return reason == null || reason.isBlank() ? "" : " (" + stripFormatting(reason) + ")";
    }

    static String userHost(IrcMessage m) {
        String prefix = m.getPrefix();
        int bang = prefix == null ? -1 : prefix.indexOf('!');
        return bang < 0 ? "" : prefix.substring(bang + 1);
    }

    static String formatEpoch(String seconds) {
        return formatEpoch(seconds, DATE_TIME_FORMAT);
    }

    static String formatEpoch(String seconds, DateTimeFormatter format) {
        try {
            return format.format(LocalDateTime.ofInstant(
                    Instant.ofEpochSecond(Long.parseLong(seconds)), ZoneId.systemDefault()));
        } catch (RuntimeException e) {
            return "";
        }
    }

    static String formatDuration(String seconds) {
        try {
            long total = Long.parseLong(seconds);
            return total >= 3600 ? tr("{0} год {1} хв", total / 3600, total % 3600 / 60)
                    : total >= 60 ? tr("{0} хв {1} с", total / 60, total % 60)
                    : tr("{0} с", total);
        } catch (NumberFormatException e) {
            return seconds;
        }
    }

    private static String formatTime(LocalDateTime time) {
        if (time == null) {
            return "";
        }
        return time.toLocalDate().equals(LocalDate.now()) ? TIME_FORMAT.format(time) : DATE_TIME_FORMAT.format(time);
    }

    private static String nickColorClass(String nick) {
        return "nick-color-" + Math.floorMod(nick.toLowerCase(Locale.ROOT).hashCode(), 8);
    }


    static final class MessageCell extends ListCell<Message> {

        private final MainController ui;
        private final Label time = new Label();
        private final Label nick = new Label();
        private final Label text = new Label();
        private final HBox row = new HBox(time, nick, text);

        MessageCell(MainController ui, ListView<Message> list) {
            this.ui = ui;
            time.setMinWidth(TIME_COLUMN_WIDTH);
            nick.setMinWidth(NICK_COLUMN_WIDTH);
            nick.setPrefWidth(NICK_COLUMN_WIDTH);
            nick.setMaxWidth(NICK_COLUMN_WIDTH);
            nick.setAlignment(Pos.TOP_RIGHT);
            text.setWrapText(true);
            text.setMinHeight(Region.USE_PREF_SIZE);
            text.prefWidthProperty().bind(list.widthProperty().subtract(TIME_COLUMN_WIDTH + NICK_COLUMN_WIDTH + 80));
            HBox.setHgrow(text, Priority.ALWAYS);
            setPrefWidth(0);
        }

        @Override
        protected void updateItem(Message message, boolean empty) {
            super.updateItem(message, empty);
            if (empty || message == null) {
                setGraphic(null);
                setText(null);
                return;
            }
            render(message);
            setGraphic(row);
        }

        private void render(Message m) {
            time.getStyleClass().setAll("label", "msg-time");
            nick.getStyleClass().setAll("label", "msg-nick");
            text.getStyleClass().setAll("label", "msg-text");
            row.getStyleClass().setAll("msg-row");
            time.setText(formatTime(m.getSentAt()));

            String body = stripFormatting(m.getText());
            if (SYSTEM.equals(m.getType())) {
                String kind = switch (m.getSender()) {
                    case SYS_JOIN -> "msg-join";
                    case SYS_PART -> "msg-part";
                    case SYS_ERROR -> "msg-error";
                    case SYS_TOPIC -> "msg-topic";
                    default -> "msg-info";
                };
                nick.setText(m.getSender());
                nick.getStyleClass().add(kind);
                text.getStyleClass().add(kind);
            } else if (isAction(m.getText())) {
                nick.setText("*");
                nick.getStyleClass().add("msg-action");
                body = m.getSender() + " " + stripFormatting(ctcpBody(m.getText()).substring(7));
                text.getStyleClass().add("msg-action");
            } else if ("NOTICE".equals(m.getType())) {
                nick.setText("-" + m.getSender() + "-");
                nick.getStyleClass().add("msg-notice");
                text.getStyleClass().add("msg-notice");
            } else {
                nick.setText(m.getSender());
                nick.getStyleClass().add(m.getSender().equalsIgnoreCase(ui.getMyNick())
                        ? "msg-own" : nickColorClass(m.getSender()));
            }
            if (!m.isDelivered()) {
                body += tr("  (не доставлено)");
                text.getStyleClass().add("msg-undelivered");
            }
            if (ui.isHighlighted(m)) {
                row.getStyleClass().add("msg-highlight");
            }
            text.setText(body);
        }
    }

    static final class BufferCell extends ListCell<String> {

        private final MainController ui;
        private final Label name = new Label();
        private final Label badge = new Label();
        private final Region spacer = new Region();
        private final HBox box = new HBox(6, name, spacer, badge);
        private final ContextMenu menu = new ContextMenu();

        BufferCell(MainController ui) {
            this.ui = ui;
            name.getStyleClass().add("buffer-name");
            badge.getStyleClass().add("badge");
            HBox.setHgrow(spacer, Priority.ALWAYS);
            box.setAlignment(Pos.CENTER_LEFT);
            MenuItem close = new MenuItem(tr("Закрити вкладку"));
            close.setOnAction(e -> ui.closeBufferFromMenu(getItem()));
            menu.getItems().add(close);
        }

        @Override
        protected void updateItem(String buffer, boolean empty) {
            super.updateItem(buffer, empty);
            getStyleClass().removeAll("buffer-server", "buffer-channel", "buffer-query", "buffer-unread");
            if (empty || buffer == null) {
                setGraphic(null);
                setContextMenu(null);
                return;
            }
            boolean server = buffer.equals(ui.getServerBuffer());
            name.setText(buffer);
            getStyleClass().add(server ? "buffer-server"
                    : IrcClientService.isChannelName(buffer) ? "buffer-channel" : "buffer-query");
            int count = ui.unreadCount(buffer);
            badge.setVisible(count > 0);
            badge.setText(count > 99 ? "99+" : String.valueOf(count));
            badge.getStyleClass().remove("mention");
            if (ui.isMentioned(buffer)) {
                badge.getStyleClass().add("mention");
            }
            if (count > 0) {
                getStyleClass().add("buffer-unread");
            }
            setContextMenu(server ? null : menu);
            setGraphic(box);
        }
    }

    static final class MemberCell extends ListCell<String> {

        @Override
        protected void updateItem(String member, boolean empty) {
            super.updateItem(member, empty);
            getStyleClass().removeAll("member-op", "member-voice", "member-regular");
            if (empty || member == null) {
                setText(null);
                return;
            }
            setText(member);
            char prefix = member.isEmpty() ? ' ' : member.charAt(0);
            getStyleClass().add("~&@%".indexOf(prefix) >= 0 ? "member-op" : prefix == '+' ? "member-voice"
                    : "member-regular");
        }
    }
}
