package ua.kpi.ircclient.ui.controller;

import static ua.kpi.ircclient.service.IrcClientService.tr;
import static ua.kpi.ircclient.ui.controller.ChatCells.FULL_DATE_FORMAT;
import static ua.kpi.ircclient.ui.controller.ChatCells.ctcpBody;
import static ua.kpi.ircclient.ui.controller.ChatCells.formatDuration;
import static ua.kpi.ircclient.ui.controller.ChatCells.formatEpoch;
import static ua.kpi.ircclient.ui.controller.ChatCells.isAction;
import static ua.kpi.ircclient.ui.controller.ChatCells.isCtcp;
import static ua.kpi.ircclient.ui.controller.ChatCells.reasonSuffix;
import static ua.kpi.ircclient.ui.controller.ChatCells.stripFormatting;
import static ua.kpi.ircclient.ui.controller.ChatCells.userHost;
import static ua.kpi.ircclient.ui.controller.MainController.SYS_ERROR;
import static ua.kpi.ircclient.ui.controller.MainController.SYS_INFO;
import static ua.kpi.ircclient.ui.controller.MainController.SYS_JOIN;
import static ua.kpi.ircclient.ui.controller.MainController.SYS_PART;
import static ua.kpi.ircclient.ui.controller.MainController.SYS_TOPIC;
import static ua.kpi.ircclient.ui.controller.MainController.key;

import ua.kpi.ircclient.data.Message;
import ua.kpi.ircclient.protocol.IrcMessage;
import ua.kpi.ircclient.service.IrcClientService;

import javafx.animation.PauseTransition;
import javafx.scene.control.TextInputDialog;
import javafx.util.Duration;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

final class ServerEventHandler {

    private static final Duration METADATA_TIMEOUT = Duration.seconds(5);
    private static final int METADATA_BANS_SHOWN = 5;

    private final MainController ui;
    private final ChannelListWindow channelList;

    private final Map<String, List<String>> pendingNames = new HashMap<>();
    private final Set<String> namesRequested = new HashSet<>();
    private final Set<String> modesRequested = new HashSet<>();
    private final Map<String, Map<String, String>> metadata = new HashMap<>();
    private final Map<String, Set<String>> metadataAwaiting = new HashMap<>();
    private final Set<String> metadataCancelled = new HashSet<>();
    private boolean nickPromptOpen;

    ServerEventHandler(MainController ui, ChannelListWindow channelList) {
        this.ui = ui;
        this.channelList = channelList;
    }

    private IrcClientService service() {
        return ui.getService();
    }

    private void sendSilently(String command, String... params) {
        if (ui.isConnected()) {
            try {
                service().sendCommand(command, params);
            } catch (IOException | IllegalArgumentException ignored) {
            }
        }
    }

    private boolean mentionsMe(String text) {
        String myNick = ui.getMyNick();
        if (myNick.isEmpty() || text == null) {
            return false;
        }
        return Pattern.compile("(?i)(^|[^A-Za-z0-9_\\-\\[\\]\\\\`^{|}])" + Pattern.quote(myNick)
                + "($|[^A-Za-z0-9_\\-\\[\\]\\\\`^{|}])").matcher(text).find();
    }

    void reset() {
        pendingNames.clear();
        namesRequested.clear();
        modesRequested.clear();
        metadata.clear();
        metadataAwaiting.clear();
        metadataCancelled.clear();
    }

    void expectNames(String channel) {
        namesRequested.add(key(channel));
    }

    void expectModes(String channel) {
        modesRequested.add(key(channel));
    }


    void handle(IrcMessage m) {
        if (service() == null) {
            return;
        }
        if (m.isNumeric()) {
            handleNumeric(m);
            return;
        }
        switch (m.getCommand()) {
            case "PRIVMSG" -> onPrivmsg(m);
            case "NOTICE" -> onNotice(m);
            case "JOIN" -> onJoin(m);
            case "PART" -> onPart(m);
            case "QUIT" -> onQuit(m);
            case "NICK" -> onNick(m);
            case "KICK" -> onKick(m);
            case "MODE" -> onMode(m);
            case "TOPIC" -> onTopic(m);
            case "INVITE" -> ui.systemLine(ui.activeOrServer(), SYS_INFO, tr("{0} запрошує вас до каналу {1}. Щоб "
                    + "приєднатися: /join {2}", m.getSender(), m.getText(), m.getText()));
            case "ERROR" -> ui.systemLine(ui.getServerBuffer(), ui.isQuitRequested() ? SYS_INFO : SYS_ERROR,
                    tr("Сервер закрив з'єднання: {0}", m.getText()));
            default -> {
            }
        }
    }

    private void onPrivmsg(IrcMessage m) {
        String text = m.getText();
        String sender = m.getSender();
        boolean toChannel = IrcClientService.isChannelName(m.getTarget());
        if (isCtcp(text) && !isAction(text)) {
            ui.systemLine(ui.activeOrServer(), SYS_INFO,
                    tr("CTCP-запит {0} від {1}", ctcpBody(text).split(" ")[0], sender));
            return;
        }
        String buffer = ui.openBuffer(toChannel ? m.getTarget() : sender, false);
        boolean mention = !toChannel || mentionsMe(text);
        ui.appendMessage(buffer, new Message(0, buffer, sender, text, "PRIVMSG", LocalDateTime.now(), true), mention);
    }

    private void onNotice(IrcMessage m) {
        String text = m.getText();
        if (isCtcp(text)) {
            ui.systemLine(ui.activeOrServer(), SYS_INFO, tr("CTCP-відповідь від {0}: {1}", m.getSender(), ctcpBody(text)));
            return;
        }
        boolean fromUser = m.getPrefix() != null && m.getPrefix().contains("!");
        String buffer;
        if (!fromUser || !service().isRegistered()) {
            buffer = ui.getServerBuffer();
        } else if (IrcClientService.isChannelName(m.getTarget())) {
            buffer = ui.openBuffer(m.getTarget(), false);
        } else {
            buffer = ui.activeOrServer();
        }
        ui.appendMessage(buffer, new Message(0, buffer, m.getSender(), text, "NOTICE", LocalDateTime.now(), true),
                false);
    }

    private void onJoin(IrcMessage m) {
        String channel = m.getTarget();
        String nick = m.getSender();
        if (nick.equalsIgnoreCase(ui.getMyNick())) {
            String buffer = ui.openBuffer(channel, true);
            ui.setJoined(buffer, true);
            ui.getMembers().of(buffer).clear();
            ui.systemLine(buffer, SYS_JOIN, tr("Ви приєдналися до каналу {0}", channel));
            sendSilently("MODE", channel);
            return;
        }
        String buffer = ui.findBuffer(channel);
        if (buffer != null) {
            ui.getMembers().add(buffer, nick);
            ui.systemLine(buffer, SYS_JOIN, tr("{0} ({1}) приєднався до каналу", nick, userHost(m)));
        }
    }

    private void onPart(IrcMessage m) {
        String buffer = ui.findBuffer(m.getTarget());
        if (buffer == null) {
            return;
        }
        String reason = reasonSuffix(m.getText());
        if (m.getSender().equalsIgnoreCase(ui.getMyNick())) {
            ui.setJoined(buffer, false);
            ui.getMembers().of(buffer).clear();
            if (ui.finishClosing(buffer)) {
                ui.removeBuffer(buffer);
            } else {
                ui.systemLine(buffer, SYS_PART, tr("Ви покинули канал{0}", reason));
                ui.updateHeader();
            }
            return;
        }
        ui.getMembers().remove(buffer, m.getSender());
        ui.systemLine(buffer, SYS_PART, tr("{0} покинув канал{1}", m.getSender(), reason));
    }

    private void onQuit(IrcMessage m) {
        String nick = m.getSender();
        String line = tr("{0} вийшов з мережі{1}", nick, reasonSuffix(m.getText()));
        for (String buffer : ui.getBufferNames()) {
            if (IrcClientService.isChannelName(buffer) ? ui.getMembers().remove(buffer, nick) : buffer.equalsIgnoreCase(nick)) {
                ui.systemLine(buffer, SYS_PART, line);
            }
        }
    }

    private void onNick(IrcMessage m) {
        String oldNick = m.getSender();
        String newNick = m.getText();
        boolean own = oldNick.equalsIgnoreCase(ui.getMyNick());
        if (own) {
            ui.setMyNick(newNick);
        }
        String line = own ? tr("Ви тепер відомі як {0}", newNick) : tr("{0} тепер відомий як {1}", oldNick, newNick);
        boolean shown = false;
        for (String buffer : ui.getBufferNames()) {
            if (IrcClientService.isChannelName(buffer) && ui.getMembers().rename(buffer, oldNick, newNick)) {
                ui.systemLine(buffer, SYS_INFO, line);
                shown = true;
            } else if (buffer.equalsIgnoreCase(oldNick)) {
                ui.renameBuffer(buffer, newNick);
                ui.systemLine(newNick, SYS_INFO, line);
                shown = true;
            }
        }
        if (own && !shown) {
            ui.systemLine(ui.getServerBuffer(), SYS_INFO, line);
        }
    }

    private void onKick(IrcMessage m) {
        String buffer = ui.findBuffer(m.getTarget());
        if (buffer == null) {
            return;
        }
        String kicked = m.getParam(1);
        String reason = reasonSuffix(m.getText());
        if (kicked != null && kicked.equalsIgnoreCase(ui.getMyNick())) {
            ui.setJoined(buffer, false);
            ui.getMembers().of(buffer).clear();
            ui.systemLine(buffer, SYS_PART, tr("Вас вигнав з каналу {0}{1}", m.getSender(), reason));
            ui.updateHeader();
            return;
        }
        ui.getMembers().remove(buffer, kicked);
        ui.systemLine(buffer, SYS_PART, tr("{0} вигнаний з каналу користувачем {1}{2}", kicked, m.getSender(), reason));
    }

    private void onMode(IrcMessage m) {
        String target = m.getTarget();
        if (!IrcClientService.isChannelName(target)) {
            ui.systemLine(ui.getServerBuffer(), SYS_INFO, tr("Режим користувача {0}: {1}", target, m.getText()));
            return;
        }
        String buffer = ui.findBuffer(target);
        if (buffer == null) {
            return;
        }
        ui.systemLine(buffer, SYS_TOPIC, tr("{0} встановлює режим {1}", m.getSender(), m.getText()));
        String flags = m.getParam(1) == null ? "" : m.getParam(1);
        if (flags.matches(".*[qaohv].*")) {
            sendSilently("NAMES", target);
        }
        if (!flags.replaceAll("[+\\-qaohvbeI]", "").isEmpty()) {
            sendSilently("MODE", target);
        }
    }

    private void onTopic(IrcMessage m) {
        String buffer = ui.findBuffer(m.getTarget());
        if (buffer == null) {
            return;
        }
        ui.setTopic(buffer, m.getText());
        ui.systemLine(buffer, SYS_TOPIC, tr("{0} змінив топік на: {1}", m.getSender(), m.getText()));
        ui.updateHeader();
    }


    private void handleNumeric(IrcMessage m) {
        int code = m.getCode();
        String text = m.getText();
        String serverBuffer = ui.getServerBuffer();
        if (m.isError()) {
            handleErrorReply(m);
            return;
        }
        switch (code) {
            case 1 -> {
                ui.setMyNick(m.getParam(0));
                ui.systemLine(serverBuffer, SYS_INFO, text);
                showRecentChannelsHint();
            }
            case 301 -> ui.systemLine(ui.bufferOrActive(m.getParam(1)), SYS_INFO,
                    tr("{0} відсутній: {1}", m.getParam(1), m.getLastParam()));
            case 305 -> ui.systemLine(ui.activeOrServer(), SYS_INFO, tr("Ви більше не позначені як відсутній"));
            case 306 -> ui.systemLine(ui.activeOrServer(), SYS_INFO, tr("Вас позначено як відсутнього"));
            case 311 -> whoisLine(m.getParam(1), m.getParam(2) + "@" + m.getParam(3) + " - " + m.getLastParam());
            case 312 -> whoisLine(m.getParam(1), tr("сервер: {0}", m.getParam(2)));
            case 313 -> whoisLine(m.getParam(1), tr("IRC-оператор мережі"));
            case 317 -> whoisLine(m.getParam(1), tr("неактивний {0}{1}", formatDuration(m.getParam(2)),
                    (m.getParams().size() > 4 ? tr(", у мережі з {0}", formatEpoch(m.getParam(3))) : "")));
            case 318 -> whoisLine(m.getParam(1), tr("кінець відомостей"));
            case 319 -> whoisLine(m.getParam(1), tr("канали: {0}", m.getLastParam()));
            case 330 -> whoisLine(m.getParam(1), tr("увійшов як {0}", m.getParam(2)));
            case 671 -> whoisLine(m.getParam(1), tr("використовує захищене з'єднання"));
            case 321 -> channelList.clear();
            case 322 -> channelList.addRow(m.getParam(1), m.getParam(2), stripFormatting(m.getLastParam()));
            case 323 -> channelList.flush();
            case 324 -> {
                String channel = m.getParam(1);
                String modes = hideChannelKey(String.join(" ", m.getParams().subList(2, m.getParams().size())));
                ui.setChannelModes(channel, modes);
                if (metaActive(channel)) {
                    metaPut(channel, "modes", modes);
                    metaDone(channel, "modes");
                } else if (modesRequested.remove(key(channel))) {
                    ui.systemLine(ui.bufferOrActive(channel), SYS_TOPIC, tr("Режими каналу {0}: {1}", channel, modes));
                }
                ui.updateHeader();
            }
            case 329 -> metaPut(m.getParam(1), "created", m.getParam(2));
            case 366 -> finishNames(m.getParam(1));
            case 331 -> {
                ui.setTopic(m.getParam(1), "");
                if (metaActive(m.getParam(1))) {
                    metaDone(m.getParam(1), "topic");
                } else {
                    ui.systemLine(ui.bufferOrActive(m.getParam(1)), SYS_TOPIC, tr("Топік каналу не встановлено"));
                }
                ui.updateHeader();
            }
            case 332 -> {
                ui.setTopic(m.getParam(1), m.getLastParam());
                if (metaActive(m.getParam(1))) {
                    metaPut(m.getParam(1), "topic", stripFormatting(m.getLastParam()));
                    metaDone(m.getParam(1), "topic");
                } else {
                    ui.systemLine(ui.bufferOrActive(m.getParam(1)), SYS_TOPIC,
                            tr("Топік: {0}", stripFormatting(m.getLastParam())));
                }
                ui.updateHeader();
            }
            case 333 -> {
                if (metaActive(m.getParam(1))) {
                    metaPut(m.getParam(1), "topicBy", m.getParam(2) + ", " + formatEpoch(m.getParam(3)));
                } else {
                    ui.systemLine(ui.bufferOrActive(m.getParam(1)), SYS_TOPIC,
                            tr("Топік встановив {0} {1}", m.getParam(2), formatEpoch(m.getParam(3))));
                }
            }
            case 341 -> ui.systemLine(ui.activeOrServer(), SYS_INFO,
                    tr("Запрошення для {0} до каналу {1} надіслано", m.getParam(1), m.getParam(2)));
            case 353 -> {
                String channel = m.getParam(2);
                List<String> names = List.of(m.getLastParam().trim().split("\\s+"));
                pendingNames.computeIfAbsent(key(channel), k -> new ArrayList<>()).addAll(names);
                if (namesRequested.contains(key(channel))) {
                    ui.systemLine(ui.bufferOrActive(channel), SYS_INFO,
                            tr("Учасники {0}: {1}", channel, m.getLastParam()));
                }
            }
            case 367 -> {
                if (metaActive(m.getParam(1))) {
                    Map<String, String> data = metadata.get(key(m.getParam(1)));
                    data.merge("bans", m.getParam(2), (old, mask) -> old + "\n" + mask);
                } else {
                    ui.systemLine(ui.bufferOrActive(m.getParam(1)), SYS_INFO, tr("Бан: {0}", m.getParam(2)));
                }
            }
            case 368 -> {
                if (metaActive(m.getParam(1))) {
                    metaDone(m.getParam(1), "bans");
                } else {
                    ui.systemLine(ui.bufferOrActive(m.getParam(1)), SYS_INFO, tr("Кінець списку банів"));
                }
            }
            case 900 -> ui.systemLine(serverBuffer, SYS_INFO, tr("Ви увійшли в обліковий запис {0}", m.getParam(2)));
            case 903 -> ui.systemLine(serverBuffer, SYS_INFO, tr("Автентифікацію SASL виконано успішно"));
            default -> {
                if (text != null && !text.isBlank()) {
                    ui.systemLine(serverBuffer, SYS_INFO, stripFormatting(text));
                }
            }
        }
    }

    private void handleErrorReply(IrcMessage m) {
        int code = m.getCode();
        String text = m.getText();
        String errorChannel = m.getParam(1);
        if (errorChannel != null && code == 403 && metadataCancelled.contains(key(errorChannel))) {
            return;
        }
        if (metaActive(errorChannel)) {
            if (code == 403) {
                metadata.remove(key(errorChannel));
                metadataAwaiting.remove(key(errorChannel));
                metadataCancelled.add(key(errorChannel));
            } else {
                metaPut(errorChannel, "bansDenied", text);
                metaDone(errorChannel, "bans");
            }
        }
        switch (code) {
            case 432, 433, 436, 437 -> {
                ui.errorLine(text);
                if (!service().isRegistered()) {
                    promptNewNickname(text);
                }
            }
            case 475 -> {
                String channel = m.getParam(1);
                ui.errorLine(text);
                ui.getSettings().promptPassword(tr("Пароль каналу"), tr("Канал {0} захищений паролем (+k).\nВведіть пароль, щоб "
                                + "приєднатися:", channel))
                        .ifPresent(key -> {
                            ui.showCommandHint("/join " + channel + " " + tr("<пароль>"),
                                    "JOIN " + channel + " " + tr("<пароль>"));
                            ui.run(() -> service().joinChannel(channel, key));
                        });
            }
            case 482, 441, 442, 467, 471, 473, 474, 477, 478 -> ui.systemLine(ui.bufferOrActive(m.getParam(1)),
                    SYS_ERROR, text);
            case 401, 406 -> ui.systemLine(ui.bufferOrActive(m.getParam(1)), SYS_ERROR, text);
            default -> ui.errorLine(text);
        }
    }

    private void promptNewNickname(String reason) {
        if (nickPromptOpen) {
            return;
        }
        nickPromptOpen = true;
        try {
            String myNick = ui.getMyNick();
            String suggestion = myNick.length() < 30 ? myNick + "_" : myNick;
            while (true) {
                TextInputDialog dialog = new TextInputDialog(suggestion);
                dialog.setTitle(tr("Нікнейм недоступний"));
                dialog.setHeaderText(tr("{0}.\nВкажіть інший нікнейм:", reason));
                dialog.setContentText(tr("Нікнейм:"));
                ui.getSettings().styleDialog(dialog);
                Optional<String> result = dialog.showAndWait();
                if (result.isEmpty()) {
                    ui.systemLine(ui.getServerBuffer(), SYS_INFO, tr("Реєстрацію скасовано"));
                    ui.disconnectAsync(null);
                    return;
                }
                String nick = result.get().trim();
                if (IrcClientService.isValidNickname(nick)) {
                    ui.setMyNick(nick);
                    ui.showCommandHint("/nick " + nick, "NICK " + nick);
                    ui.run(() -> service().changeNickname(nick));
                    return;
                }
                reason = tr("Некоректний нікнейм «{0}»", nick);
                suggestion = nick;
            }
        } finally {
            nickPromptOpen = false;
        }
    }

    private void finishNames(String channel) {
        String buffer = ui.findBuffer(channel);
        List<String> names = pendingNames.remove(key(channel));
        namesRequested.remove(key(channel));
        if (metaActive(channel)) {
            List<String> all = names == null ? List.of() : names;
            long ops = all.stream().filter(n -> "~&@%".indexOf(n.charAt(0)) >= 0).count();
            long voiced = all.stream().filter(n -> n.charAt(0) == '+').count();
            metaPut(channel, "members", tr("{0} (операторів: {1}, з голосом: {2})", all.size(), ops, voiced));
            metaDone(channel, "names");
        }
        if (buffer == null || names == null) {
            return;
        }
        ui.getMembers().setAll(buffer, names);
    }

    private void whoisLine(String nick, String text) {
        ui.systemLine(ui.bufferOrActive(nick), SYS_INFO, "[" + nick + "] " + text);
    }

    private void showRecentChannelsHint() {
        if (ui.getBufferNames().size() > 1) {
            return;
        }
        try {
            List<String> recent = service().getRecentChannels();
            if (!recent.isEmpty()) {
                ui.systemLine(ui.getServerBuffer(), SYS_INFO, tr("Нещодавні канали: {0}. Приєднатися: /join #канал або "
                        + "Канал → Приєднатися", String.join(", ", recent.subList(0, Math.min(8, recent.size())))));
            }
        } catch (RuntimeException e) {
            ui.errorLine(tr("Не вдалося прочитати список каналів: {0}", e.getMessage()));
        }
    }


    void beginMetadata(String channel) {
        String k = key(channel);
        if (metadata.containsKey(k)) {
            throw new IllegalStateException(tr("Метадані каналу {0} вже запитано, зачекайте відповіді", channel));
        }
        metadata.put(k, new HashMap<>());
        metadataAwaiting.put(k, new HashSet<>(List.of("topic", "modes", "names", "bans")));
    }

    void cancelMetadata(String channel) {
        metadata.remove(key(channel));
        metadataAwaiting.remove(key(channel));
    }

    void startMetadataTimeout(String channel) {
        String k = key(channel);
        PauseTransition timeout = new PauseTransition(METADATA_TIMEOUT);
        timeout.setOnFinished(e -> {
            metadataCancelled.remove(k);
            if (metadataAwaiting.containsKey(k)) {
                printMetadata(channel, true);
            }
        });
        timeout.play();
    }

    private boolean metaActive(String channel) {
        return channel != null && metadata.containsKey(key(channel));
    }

    private void metaPut(String channel, String field, String value) {
        Map<String, String> data = channel == null ? null : metadata.get(key(channel));
        if (data != null) {
            data.put(field, value);
        }
    }

    private void metaDone(String channel, String token) {
        Set<String> waiting = metadataAwaiting.get(key(channel));
        if (waiting != null && waiting.remove(token) && waiting.isEmpty()) {
            printMetadata(channel, false);
        }
    }

    private void printMetadata(String channel, boolean incomplete) {
        Map<String, String> data = metadata.remove(key(channel));
        metadataAwaiting.remove(key(channel));
        if (data == null) {
            return;
        }
        String buffer = ui.bufferOrActive(channel);
        String topic = data.get("topic");
        String created = data.get("created");
        String bans = data.get("bans");
        ui.systemLine(buffer, SYS_TOPIC, tr("Метадані каналу {0}:", channel));
        ui.systemLine(buffer, SYS_INFO, tr("Топік: {0}", (topic == null || topic.isEmpty() ? tr("не встановлено") : topic)));
        if (data.containsKey("topicBy")) {
            ui.systemLine(buffer, SYS_INFO, tr("Топік встановив: {0}", data.get("topicBy")));
        }
        ui.systemLine(buffer, SYS_INFO, tr("Створено: {0}", (created == null ? tr("сервер не повідомив")
                : formatEpoch(created, FULL_DATE_FORMAT))));
        ui.systemLine(buffer, SYS_INFO, tr("Режими: {0}", describeModes(data.get("modes"))));
        ui.systemLine(buffer, SYS_INFO, tr("Учасників: {0}", data.getOrDefault("members", tr("немає даних"))));
        if (data.containsKey("bansDenied")) {
            ui.systemLine(buffer, SYS_INFO, tr("Блокувань: список недоступний ({0})", data.get("bansDenied")));
        } else if (bans == null) {
            ui.systemLine(buffer, SYS_INFO, tr("Блокувань: немає"));
        } else {
            String[] masks = bans.split("\n");
            String shown = String.join(", ", List.of(masks).subList(0, Math.min(masks.length, METADATA_BANS_SHOWN)));
            ui.systemLine(buffer, SYS_INFO, tr("Блокувань: {0} ({1}{2})", masks.length, shown,
                    (masks.length > METADATA_BANS_SHOWN ? ", ..." : "")));
        }
        if (incomplete) {
            ui.systemLine(buffer, SYS_ERROR, tr("Сервер відповів не на всі запити, частину даних не отримано"));
        }
    }

    private static String hideChannelKey(String modes) {
        String[] tokens = modes.trim().split("\\s+");
        int nextParam = 1;
        for (char flag : tokens[0].toCharArray()) {
            if (flag == 'k' && nextParam < tokens.length) {
                tokens[nextParam] = "***";
                return String.join(" ", tokens);
            }
            if (flag == 'l' || flag == 'f' || flag == 'j') {
                nextParam++;
            }
        }
        return modes;
    }

    private static String describeModes(String modes) {
        if (modes == null) {
            return tr("немає даних");
        }
        String[] tokens = modes.trim().split("\\s+");
        if (modes.isBlank() || tokens[0].replaceAll("[+\\-]", "").isEmpty()) {
            return tr("немає (звичайний публічний канал)");
        }
        List<String> parts = new ArrayList<>();
        int nextParam = 1;
        for (char flag : tokens[0].toCharArray()) {
            switch (flag) {
                case 'n' -> parts.add(tr("без повідомлень ззовні"));
                case 't' -> parts.add(tr("топік змінюють лише оператори"));
                case 'i' -> parts.add(tr("вхід за запрошенням"));
                case 'm' -> parts.add(tr("модерований"));
                case 's' -> parts.add(tr("секретний"));
                case 'p' -> parts.add(tr("приватний"));
                case 'k' -> {
                    nextParam++;
                    parts.add(tr("захищений паролем"));
                }
                case 'l' -> parts.add(tr("ліміт {0} учасників", (nextParam < tokens.length ? tokens[nextParam++] : "?")));
                case 'C' -> parts.add(tr("CTCP заборонено"));
                case 'c' -> parts.add(tr("без кольорів у тексті"));
                case 'r' -> parts.add(tr("лише для зареєстрованих"));
                case 'g' -> parts.add(tr("запрошувати можуть усі"));
                case 'z' -> parts.add(tr("обмежена модерація"));
                case 'P' -> parts.add(tr("постійний канал"));
                case 'f' -> parts.add(tr("перенаправлення в {0}", (nextParam < tokens.length ? tokens[nextParam++] : "?")));
                case 'j' -> {
                    String rate = nextParam < tokens.length ? tokens[nextParam++] : "?";
                    parts.add(rate.matches("\\d+:\\d+")
                            ? tr("не більше {0} входів за {1} с", rate.replaceAll(":.*", ""), rate.replaceAll(".*:", ""))
                            : tr("обмеження входів {0}", rate));
                }
                default -> {
                }
            }
        }
        return tokens[0] + (parts.isEmpty() ? "" : " (" + String.join("; ", parts) + ")");
    }
}
