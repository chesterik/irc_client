package ua.kpi.ircclient.ui.controller;

import static ua.kpi.ircclient.service.IrcClientService.tr;
import static ua.kpi.ircclient.ui.controller.ChatCells.FULL_DATE_FORMAT;
import static ua.kpi.ircclient.ui.controller.ChatCells.ctcpBody;
import static ua.kpi.ircclient.ui.controller.ChatCells.isAction;
import static ua.kpi.ircclient.ui.controller.ChatCells.stripFormatting;
import static ua.kpi.ircclient.ui.controller.ConnectionPanel.parsePort;
import static ua.kpi.ircclient.ui.controller.MainController.SYSTEM;
import static ua.kpi.ircclient.ui.controller.MainController.SYS_INFO;

import ua.kpi.ircclient.data.Message;
import ua.kpi.ircclient.service.IrcClientService;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.GridPane;
import javafx.stage.FileChooser;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class CommandHandler {

    private static final DateTimeFormatter EXPORT_TIME_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss");

    private static final Map<String, String[]> COMMANDS = new LinkedHashMap<>();

    static {
        command("help", "/help [команда]", "список команд або довідка щодо однієї команди");
        command("server", "/server <адреса> [порт|+порт]", "підключитися до сервера (+порт - з TLS)");
        command("quit", "/quit [повідомлення]", "відключитися від сервера (також /disconnect)");
        command("register", "/register <пароль> <email>", "зареєструвати поточний нікнейм у NickServ");
        command("identify", "/identify [обліковий_запис] <пароль>", "увійти в обліковий запис через NickServ");
        command("nick", "/nick <нікнейм>", "змінити нікнейм");
        command("join", "/join <#канал>[,#канал2] [пароль]", "приєднатися до каналу або створити його");
        command("part", "/part [#канал] [причина]", "покинути канал (також /leave)");
        command("close", "/close", "закрити поточну вкладку (з каналу - вийти)");
        command("msg", "/msg <нікнейм|#канал> <текст>", "надіслати повідомлення");
        command("query", "/query <нікнейм> [текст]", "відкрити приватний діалог");
        command("me", "/me <дія>", "описати дію від третьої особи");
        command("notice", "/notice <нікнейм|#канал> <текст>", "надіслати сповіщення (NOTICE)");
        command("list", "/list [маска]", "переглянути та шукати канали сервера");
        command("topic", "/topic [#канал] [новий топік]", "показати або змінити топік каналу");
        command("names", "/names [#канал]", "список учасників каналу");
        command("metadata", "/metadata [#канал]",
                "метадані каналу: топік, дата створення, режими, кількість учасників, блокування (також /metadates)");
        command("whois", "/whois <нікнейм>", "інформація про користувача");
        command("invite", "/invite <нікнейм> [#канал]", "запросити користувача до каналу");
        command("kick", "/kick <нікнейм> [причина]", "вигнати учасника з каналу");
        command("ban", "/ban <нікнейм|маска>", "заборонити вхід до каналу (+b)");
        command("unban", "/unban <маска>", "зняти заборону входу (-b)");
        command("kickban", "/kickban <нікнейм> [причина]", "заблокувати й вигнати учасника");
        command("op", "/op <нікнейм> [...]", "надати права оператора (+o)");
        command("deop", "/deop <нікнейм> [...]", "зняти права оператора (-o)");
        command("voice", "/voice <нікнейм> [...]", "надати право голосу (+v)");
        command("devoice", "/devoice <нікнейм> [...]", "зняти право голосу (-v)");
        command("mode", "/mode [ціль] [+|-режими] [параметри]",
                "режими каналу: +p приватний, +s секретний, +i за запрошенням, +k пароль, +m, +t, +n, +l");
        command("away", "/away [повідомлення]", "позначити себе відсутнім (без тексту - повернутися)");
        command("raw", "/raw <рядок протоколу>", "надіслати серверу команду без змін (також /quote)");
        command("export", "/export", "зберегти історію поточного каналу чи приватного діалогу у файл .txt (UTF-8)");
        command("clear", "/clear", "очистити поточну вкладку");
        command("theme", "/theme <light|dark>", "змінити тему інтерфейсу: light - світла, dark - темна");
        command("lang", "/lang <uk|en>", "змінити мову інтерфейсу: uk - українська, en - English (також /language)");
    }

    private static void command(String name, String usage, String description) {
        COMMANDS.put(name, new String[]{usage, description});
    }

    private static final String COMMAND_HINTS_SETTING = "command_hints";

    private final MainController ui;
    private final InterfaceSettings settings;
    private final ServerEventHandler events;
    private final ChannelListWindow channelList;
    private final TextField inputField;

    private boolean commandHints;

    CommandHandler(MainController ui, InterfaceSettings settings, ServerEventHandler events,
                   ChannelListWindow channelList, TextField inputField) {
        this.ui = ui;
        this.settings = settings;
        this.events = events;
        this.channelList = channelList;
        this.inputField = inputField;
        commandHints = "on".equals(IrcClientService.loadSetting(COMMAND_HINTS_SETTING, "off"));
        inputField.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.TAB) {
                completeInput();
                event.consume();
            }
        });
    }

    static Set<String> names() {
        return COMMANDS.keySet();
    }

    private IrcClientService service() {
        return ui.getService();
    }

    void execute(String line) {
        if (line.isEmpty()) {
            return;
        }
        String[] parts = line.split("\\s+", 2);
        String cmd = parts[0].toLowerCase(Locale.ROOT);
        String args = parts.length > 1 ? parts[1].trim() : "";
        try {
            switch (cmd) {
                case "help" -> showHelp(args);
                case "clear" -> ui.clearActiveBuffer();
                case "export" -> exportHistory();
                case "theme" -> commandTheme(args);
                case "lang", "language" -> commandLang(args);
                case "server" -> commandServer(args);
                case "quit", "disconnect" -> ui.disconnectAsync(args);
                case "close" -> ui.closeBuffer(ui.getActiveBuffer());
                case "nick" -> commandNick(args);
                case "join" -> commandJoin(args);
                case "part", "leave" -> commandPart(args);
                case "msg" -> commandMsg(args);
                case "query" -> commandQuery(args);
                case "me" -> commandMe(args);
                case "notice" -> commandNotice(args);
                case "list" -> channelList.open(args);
                case "topic" -> commandTopic(args);
                case "names" -> commandNames(args);
                case "metadata", "metadates" -> commandMetadata(args);
                case "whois" -> commandWhois(args);
                case "invite" -> commandInvite(args);
                case "kick" -> commandKick(args);
                case "ban", "unban" -> commandBan(args, "ban".equals(cmd));
                case "kickban" -> commandKickBan(args);
                case "op", "deop", "voice", "devoice" -> commandUserMode(cmd, args);
                case "mode" -> commandMode(args);
                case "away" -> commandAway(args);
                case "register" -> commandRegister(args);
                case "identify" -> commandIdentify(args);
                case "raw", "quote" -> commandRaw(args);
                default -> ui.errorLine(tr("Невідома команда /{0}. Список команд: /help", cmd));
            }
        } catch (IOException e) {
            ui.errorLine(e.getMessage());
        } catch (IllegalArgumentException | IllegalStateException e) {
            ui.errorLine(e.getMessage());
        }
    }


    void sendText(String text) {
        String buffer = ui.getActiveBuffer();
        if (buffer == null || buffer.equals(ui.getServerBuffer())) {
            ui.errorLine(tr("Це вкладка сервера. Приєднайтеся до каналу (/join #канал) або відкрийте діалог (/query "
                    + "нікнейм)"));
            return;
        }
        if (!ui.isConnected()) {
            ui.errorLine(tr("Немає з'єднання з сервером. Повідомлення не надіслано"));
            return;
        }
        if (IrcClientService.isChannelName(buffer) && !ui.isJoined(buffer)) {
            ui.errorLine(tr("Ви не перебуваєте в каналі {0}. Приєднатися: /join {1}", buffer, buffer));
            return;
        }
        appendSent(buffer, service().sendMessage(buffer, text));
    }

    private void appendSent(String buffer, List<Message> sent) {
        String target = ui.findBuffer(buffer);
        for (Message message : sent) {
            if (target != null) {
                ui.appendMessage(target, message, false);
            } else {
                ui.systemLine(ui.activeOrServer(), SYS_INFO, "→ " + buffer + ": " + message.getText()
                        + (message.isDelivered() ? "" : tr(" (не доставлено)")));
            }
        }
    }


    boolean isHintsEnabled() {
        return commandHints;
    }

    void setHintsEnabled(boolean enabled) {
        commandHints = enabled;
        if (!IrcClientService.saveSetting(COMMAND_HINTS_SETTING, enabled ? "on" : "off")) {
            ui.errorLine(tr("Не вдалося зберегти налаштування в базі даних"));
        }
        if (enabled) {
            inputField.setPromptText(tr("Тут з'являтиметься IRC-команда для кожної дії з меню чи кнопки"));
            markHint();
        } else {
            clearHint();
        }
    }


    void showHint(String command, String ircLine) {
        if (!commandHints) {
            return;
        }
        String hint = ircLine == null
                ? tr("Команда: {0}   (лише в клієнті, на сервер не надсилається)", command)
                : tr("Команда: {0}   →   IRC: {1}", command, ircLine);
        inputField.setPromptText(hint);
        inputField.setTooltip(new Tooltip(hint));
        markHint();
    }

    private void markHint() {
        if (!inputField.getStyleClass().contains("command-hint")) {
            inputField.getStyleClass().add("command-hint");
        }
    }

    void clearHint() {
        if (inputField.getStyleClass().remove("command-hint")) {
            inputField.setTooltip(null);
            String original = InterfaceSettings.originalText(inputField.getProperties(), "i18n.prompt",
                    inputField.getPromptText());
            inputField.setPromptText(tr(original));
        }
    }

    private void completeInput() {
        String text = inputField.getText();
        int caret = inputField.getCaretPosition();
        int start = text.lastIndexOf(' ', Math.max(0, caret - 1)) + 1;
        if (start > caret) {
            return;
        }
        String prefix = text.substring(start, caret);
        if (prefix.isEmpty()) {
            return;
        }
        String completion = null;
        String active = ui.getActiveBuffer();
        if (start == 0 && prefix.startsWith("/")) {
            for (String name : COMMANDS.keySet()) {
                if (name.startsWith(prefix.substring(1).toLowerCase(Locale.ROOT))) {
                    completion = "/" + name + " ";
                    break;
                }
            }
        } else if (active != null) {
            List<String> candidates = new ArrayList<>();
            if (IrcClientService.isChannelName(active)) {
                candidates.addAll(ui.getMembers().nicks(active));
            } else if (!active.equals(ui.getServerBuffer())) {
                candidates.add(active);
            }
            for (String nick : candidates) {
                if (nick.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))
                        && !nick.equalsIgnoreCase(ui.getMyNick())) {
                    completion = nick + (start == 0 ? ": " : " ");
                    break;
                }
            }
        }
        if (completion != null) {
            inputField.setText(text.substring(0, start) + completion + text.substring(caret));
            inputField.positionCaret(start + completion.length());
        }
    }

    void showJoinDialog() {
        if (!ui.isConnected()) {
            ui.errorLine(tr("Спочатку підключіться до сервера"));
            return;
        }
        List<String> recent;
        try {
            recent = service().getRecentChannels();
        } catch (RuntimeException e) {
            recent = List.of();
        }
        ComboBox<String> channelBox = new ComboBox<>(FXCollections.observableArrayList(recent));
        channelBox.setEditable(true);
        channelBox.setPromptText(tr("#назва"));
        channelBox.setMaxWidth(Double.MAX_VALUE);
        PasswordField keyField = new PasswordField();
        keyField.setPromptText(tr("якщо канал захищений паролем"));
        Label error = new Label();
        error.getStyleClass().add("form-error");
        error.setWrapText(true);

        GridPane grid = InterfaceSettings.formGrid();
        grid.addRow(0, new Label(tr("Канал")), channelBox);
        grid.addRow(1, new Label(tr("Пароль")), keyField);
        grid.add(error, 0, 2, 2, 1);

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(tr("Приєднатися до каналу"));
        dialog.setHeaderText(tr("Якщо канал не існує, сервер створить його,\nа ви отримаєте права оператора."));
        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        Button ok = (Button) dialog.getDialogPane().lookupButton(ButtonType.OK);
        ok.setText(tr("Приєднатися"));
        ok.addEventFilter(ActionEvent.ACTION, e -> {
            String channel = normalizeChannel(channelBox.getEditor().getText());
            String key = keyField.getText();
            if (!IrcClientService.isValidChannelName(channel)) {
                error.setText(tr("Назва каналу: #назва, до 50 символів, без пробілів і ком"));
                e.consume();
            } else if (key.contains(" ")) {
                error.setText(tr("Пароль каналу не може містити пробіли"));
                e.consume();
            }
        });
        settings.styleDialog(dialog);
        Platform.runLater(channelBox::requestFocus);
        dialog.showAndWait()
                .filter(button -> button == ButtonType.OK)
                .ifPresent(button -> {
                    String channel = normalizeChannel(channelBox.getEditor().getText());
                    String key = keyField.getText();
                    // пароль каналу в підказці не показуємо
                    String keyHint = key.isEmpty() ? "" : " " + tr("<пароль>");
                    showHint("/join " + channel + keyHint, "JOIN " + channel + keyHint);
                    ui.run(() -> service().joinChannel(channel, key));
                });
    }

    private void applyTheme(String name) {
        settings.applyTheme(name, true);
        channelList.applyTheme();
    }

    void openChannelList() {
        showHint("/list", "LIST");
        try {
            channelList.open("");
        } catch (IOException | IllegalArgumentException e) {
            ui.errorLine(e.getMessage());
        }
    }

    void showMetadata() {
        execute("metadata");
        String channel = ui.getActiveBuffer();
        if (channel != null && IrcClientService.isChannelName(channel)) {
            showHint("/metadata " + channel, "TOPIC " + channel + ", MODE " + channel + ", NAMES " + channel
                    + ", MODE " + channel + " +b");
        }
    }

    void showHelpFromMenu() {
        showHint("/help", null);
        if (ui.activeOrServer() == null) {
            showHelpWindow();
        } else {
            showHelp("");
        }
    }

    void selectTheme(String name) {
        applyTheme(name);
        showHint("/theme " + name, null);
    }

    void showTopicDialog() {
        String channel = ui.getActiveBuffer();
        if (channel == null || !IrcClientService.isChannelName(channel)) {
            ui.errorLine(tr("Відкрийте вкладку каналу, щоб змінити топік"));
            return;
        }
        TextInputDialog dialog = new TextInputDialog(ui.getTopic(channel));
        dialog.setTitle(tr("Топік каналу"));
        dialog.setHeaderText(tr("Новий топік каналу {0}", channel));
        dialog.setContentText(tr("Топік:"));
        dialog.getEditor().setPrefColumnCount(40);
        settings.styleDialog(dialog);
        dialog.showAndWait().ifPresent(topic -> {
            showHint("/topic " + topic, "TOPIC " + channel + " :" + topic);
            ui.run(() -> service().sendCommand("TOPIC", channel, topic));
        });
    }

    void setAccessMode(String modes, String description) {
        String channel = ui.getActiveBuffer();
        if (channel == null || !IrcClientService.isChannelName(channel)) {
            ui.errorLine(tr("Відкрийте вкладку каналу, щоб змінити режим доступу"));
            return;
        }
        showHint("/mode " + modes, "MODE " + channel + " " + modes);
        ui.run(() -> service().sendCommand("MODE", channel, modes));
        ui.systemLine(channel, SYS_INFO, tr("Запит: зробити канал {0}", description));
    }

    void showNickDialog() {
        TextInputDialog dialog = new TextInputDialog(ui.getMyNick());
        dialog.setTitle(tr("Зміна нікнейму"));
        dialog.setHeaderText(tr("Новий нікнейм"));
        dialog.setContentText(tr("Нікнейм:"));
        settings.styleDialog(dialog);
        dialog.showAndWait().map(String::trim).filter(nick -> !nick.isEmpty())
                .ifPresent(nick -> {
                    execute("nick " + nick);
                    showHint("/nick " + nick, "NICK " + nick);
                });
    }

    void showHelp(String args) {
        String name = args.startsWith("/") ? args.substring(1) : args;
        String buffer = ui.activeOrServer();
        if (!name.isEmpty()) {
            String[] info = COMMANDS.get(name.toLowerCase(Locale.ROOT));
            if (info == null) {
                throw new IllegalArgumentException(tr("Команди /{0} немає. Список команд: /help", name));
            }
            ui.systemLine(buffer, SYS_INFO, tr(info[0]) + " - " + tr(info[1]));
            return;
        }
        if (buffer == null) {
            showHelpWindow();
            return;
        }
        ui.systemLine(buffer, SYS_INFO, tr("Доступні команди (Tab - доповнення):"));
        COMMANDS.values().forEach(info -> ui.systemLine(buffer, SYS_INFO, tr(info[0]) + " - " + tr(info[1])));
    }

    void showHelpWindow() {
        StringBuilder text = new StringBuilder();
        COMMANDS.values().forEach(info -> text.append(tr(info[0])).append(" - ").append(tr(info[1])).append('\n'));
        TextArea area = new TextArea(text.toString());
        area.setEditable(false);
        area.setWrapText(true);
        area.setPrefSize(640, 460);
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(tr("Команди"));
        alert.setHeaderText(tr("Команди IRC-клієнта"));
        alert.getDialogPane().setContent(area);
        settings.styleDialog(alert);
        alert.showAndWait();
    }

    private static String usage(String command) {
        return tr("Використання: {0}", tr(COMMANDS.get(command)[0]));
    }


    static String normalizeChannel(String name) {
        String channel = name.trim();
        if (!channel.isEmpty() && !IrcClientService.isChannelName(channel)) {
            channel = "#" + channel;
        }
        return channel;
    }

    static String banMask(String nickOrMask) {
        return nickOrMask.contains("!") || nickOrMask.contains("@") ? nickOrMask : nickOrMask + "!*@*";
    }

    private static void validateChannel(String channel) {
        if (!IrcClientService.isValidChannelName(channel)) {
            throw new IllegalArgumentException(tr("Некоректна назва каналу «{0}»: назва починається з #, &, + або !, "
                    + "містить до 50 символів, без пробілів і ком", channel));
        }
    }

    private static void validateNick(String nick) {
        if (!IrcClientService.isValidNickname(nick)) {
            throw new IllegalArgumentException(tr("Некоректний нікнейм «{0}»", nick));
        }
    }

    private static void validateTarget(String target) {
        if (IrcClientService.isChannelName(target)) {
            validateChannel(target);
        } else {
            validateNick(target);
        }
    }

    private void commandLang(String args) {
        if (args.isEmpty()) {
            ui.systemLine(ui.activeOrServer(), SYS_INFO,
                    tr("Мова інтерфейсу: {0}", InterfaceSettings.languageName(IrcClientService.getLanguage())));
            ui.systemLine(ui.activeOrServer(), SYS_INFO, usage("lang"));
            return;
        }
        String code = IrcClientService.normalizeLanguage(args);
        if (code == null) {
            throw new IllegalArgumentException(tr("Невідома мова «{0}». Доступні: uk, en", args));
        }
        settings.applyLanguage(code, true);
        ui.systemLine(ui.activeOrServer(), SYS_INFO, tr("Мову змінено на {0}", InterfaceSettings.languageName(code)));
    }

    private void commandTheme(String args) {
        String name = args.toLowerCase(Locale.ROOT);
        if (!InterfaceSettings.THEME_LIGHT.equals(name) && !InterfaceSettings.THEME_DARK.equals(name)) {
            throw new IllegalArgumentException(usage("theme"));
        }
        applyTheme(name);
        ui.systemLine(ui.activeOrServer(), SYS_INFO,
                tr("Тему змінено на {0}", InterfaceSettings.themeName(settings.getTheme())));
    }

    private void commandServer(String args) {
        String[] tokens = args.split("\\s+");
        if (args.isEmpty() || tokens.length > 2) {
            throw new IllegalArgumentException(usage("server"));
        }
        boolean tls = true;
        String port = "6697";
        if (tokens.length == 2) {
            tls = tokens[1].startsWith("+");
            port = tls ? tokens[1].substring(1) : tokens[1];
            tls = tls || "6697".equals(port);
        }
        if (parsePort(port) < 0) {
            throw new IllegalArgumentException(tr("Некоректний порт «{0}»", port));
        }
        ui.getConnection().connectTo(tokens[0], tls, port, ui.getMyNick());
    }

    private void commandNick(String args) throws IOException {
        if (args.isEmpty() || args.contains(" ")) {
            throw new IllegalArgumentException(usage("nick"));
        }
        validateNick(args);
        if (!ui.isConnected()) {
            ui.getConnection().setNick(args);
            ui.setMyNick(args);
            ui.systemLine(ui.activeOrServer(), SYS_INFO, tr("Нікнейм {0} буде використано під час підключення", args));
            return;
        }
        service().changeNickname(args);
    }

    private void commandRegister(String args) throws IOException {
        String[] tokens = args.split("\\s+");
        if (tokens.length != 2 || !tokens[1].contains("@")) {
            throw new IllegalArgumentException(tr("{0} (вкажіть пароль і коректну email-адресу)", usage("register")));
        }
        ui.requireConnection();
        service().sendToService("NickServ", "REGISTER " + tokens[0] + " " + tokens[1]);
        ui.systemLine(ui.activeOrServer(), SYS_INFO, tr("Запит на реєстрацію нікнейму {0} надіслано до NickServ. "
                + "Підтвердіть реєстрацію за листом на {1}", ui.getMyNick(), tokens[1]));
    }

    private void commandIdentify(String args) throws IOException {
        String[] tokens = args.split("\\s+");
        if (args.isEmpty() || tokens.length > 2) {
            throw new IllegalArgumentException(usage("identify"));
        }
        ui.requireConnection();
        service().sendToService("NickServ", "IDENTIFY " + String.join(" ", tokens));
        ui.systemLine(ui.activeOrServer(), SYS_INFO, tr("Запит на вхід в обліковий запис надіслано до NickServ"));
    }


    private void commandJoin(String args) throws IOException {
        if (args.isEmpty()) {
            throw new IllegalArgumentException(usage("join"));
        }
        ui.requireConnection();
        String[] tokens = args.split("\\s+", 2);
        String key = tokens.length > 1 ? tokens[1].trim() : null;
        if (key != null && key.contains(" ")) {
            throw new IllegalArgumentException(tr("Пароль каналу не може містити пробіли"));
        }
        for (String name : tokens[0].split(",")) {
            String channel = normalizeChannel(name);
            validateChannel(channel);
            service().joinChannel(channel, key);
        }
    }

    private void commandPart(String args) throws IOException {
        ui.requireConnection();
        String[] tokens = args.split("\\s+", 2);
        String channel;
        String reason;
        if (!args.isEmpty() && IrcClientService.isChannelName(tokens[0])) {
            channel = tokens[0];
            reason = tokens.length > 1 ? tokens[1] : null;
        } else {
            channel = ui.requireChannel();
            reason = args.isEmpty() ? null : args;
        }
        service().partChannel(channel, reason);
    }

    private void commandMsg(String args) throws IOException {
        String[] tokens = args.split("\\s+", 2);
        if (tokens.length < 2 || tokens[1].isBlank()) {
            throw new IllegalArgumentException(usage("msg"));
        }
        ui.requireConnection();
        validateTarget(tokens[0]);
        appendSent(tokens[0], service().sendMessage(tokens[0], tokens[1]));
    }

    private void commandQuery(String args) throws IOException {
        String[] tokens = args.split("\\s+", 2);
        if (args.isEmpty()) {
            throw new IllegalArgumentException(usage("query"));
        }
        validateNick(tokens[0]);
        String buffer = ui.openBuffer(tokens[0], true);
        if (tokens.length > 1 && !tokens[1].isBlank()) {
            ui.requireConnection();
            appendSent(buffer, service().sendMessage(buffer, tokens[1]));
        }
    }

    private void commandMe(String args) throws IOException {
        if (args.isEmpty()) {
            throw new IllegalArgumentException(usage("me"));
        }
        ui.requireConnection();
        String buffer = ui.getActiveBuffer();
        if (buffer == null || buffer.equals(ui.getServerBuffer())) {
            throw new IllegalArgumentException(tr("Команда /me працює у вкладці каналу або діалогу"));
        }
        appendSent(buffer, service().sendAction(buffer, args));
    }

    private void commandNotice(String args) throws IOException {
        String[] tokens = args.split("\\s+", 2);
        if (tokens.length < 2 || tokens[1].isBlank()) {
            throw new IllegalArgumentException(usage("notice"));
        }
        ui.requireConnection();
        validateTarget(tokens[0]);
        appendSent(tokens[0], service().sendNotice(tokens[0], tokens[1]));
    }

    private void commandTopic(String args) throws IOException {
        ui.requireConnection();
        String[] tokens = args.split("\\s+", 2);
        if (!args.isEmpty() && IrcClientService.isChannelName(tokens[0])) {
            if (tokens.length > 1) {
                service().sendCommand("TOPIC", tokens[0], tokens[1]);
            } else {
                service().sendCommand("TOPIC", tokens[0]);
            }
        } else if (args.isEmpty()) {
            service().sendCommand("TOPIC", ui.requireChannel());
        } else {
            service().sendCommand("TOPIC", ui.requireChannel(), args);
        }
    }

    private void commandNames(String args) throws IOException {
        ui.requireConnection();
        String channel = args.isEmpty() ? ui.requireChannel() : normalizeChannel(args);
        validateChannel(channel);
        events.expectNames(channel);
        service().sendCommand("NAMES", channel);
    }


    private void commandMetadata(String args) throws IOException {
        ui.requireConnection();
        String channel = args.isEmpty() ? ui.requireChannel() : normalizeChannel(args);
        validateChannel(channel);
        events.beginMetadata(channel);
        try {
            service().sendCommand("TOPIC", channel);
            service().sendCommand("MODE", channel);
            service().sendCommand("NAMES", channel);
            service().sendCommand("MODE", channel, "+b");
        } catch (IOException | RuntimeException e) {
            events.cancelMetadata(channel);
            throw e;
        }
        events.startMetadataTimeout(channel);
    }

    private void commandWhois(String args) throws IOException {
        if (args.isEmpty() || args.contains(" ")) {
            throw new IllegalArgumentException(usage("whois"));
        }
        ui.requireConnection();
        validateNick(args);
        service().sendCommand("WHOIS", args);
    }

    private void commandInvite(String args) throws IOException {
        String[] tokens = args.split("\\s+");
        if (args.isEmpty() || tokens.length > 2) {
            throw new IllegalArgumentException(usage("invite"));
        }
        ui.requireConnection();
        validateNick(tokens[0]);
        String channel = tokens.length > 1 ? normalizeChannel(tokens[1]) : ui.requireChannel();
        validateChannel(channel);
        service().sendCommand("INVITE", tokens[0], channel);
    }

    private void commandAway(String args) throws IOException {
        ui.requireConnection();
        if (args.isEmpty()) {
            service().sendCommand("AWAY");
        } else {
            service().sendCommand("AWAY", args);
        }
    }

    private void commandRaw(String args) throws IOException {
        if (args.isEmpty()) {
            throw new IllegalArgumentException(usage("raw"));
        }
        ui.requireConnection();
        service().sendRaw(args);
        ui.systemLine(ui.activeOrServer(), SYS_INFO, "→ " + args);
    }


    private void commandKick(String args) throws IOException {
        String[] tokens = args.split("\\s+", 2);
        if (args.isEmpty()) {
            throw new IllegalArgumentException(usage("kick"));
        }
        ui.requireConnection();
        String channel = ui.requireChannel();
        validateNick(tokens[0]);
        String reason = tokens.length > 1 ? tokens[1] : tokens[0];
        service().sendCommand("KICK", channel, tokens[0], reason);
    }

    private void commandBan(String args, boolean ban) throws IOException {
        if (args.isEmpty() || args.contains(" ")) {
            throw new IllegalArgumentException(usage(ban ? "ban" : "unban"));
        }
        ui.requireConnection();
        service().sendCommand("MODE", ui.requireChannel(), ban ? "+b" : "-b", banMask(args));
    }

    private void commandKickBan(String args) throws IOException {
        String[] tokens = args.split("\\s+", 2);
        if (args.isEmpty()) {
            throw new IllegalArgumentException(usage("kickban"));
        }
        ui.requireConnection();
        String channel = ui.requireChannel();
        validateNick(tokens[0]);
        service().sendCommand("MODE", channel, "+b", banMask(tokens[0]));
        service().sendCommand("KICK", channel, tokens[0], tokens.length > 1 ? tokens[1] : tokens[0]);
    }

    private void commandUserMode(String cmd, String args) throws IOException {
        if (args.isEmpty()) {
            throw new IllegalArgumentException(usage(cmd));
        }
        ui.requireConnection();
        String channel = ui.requireChannel();
        String mode = (cmd.startsWith("de") ? "-" : "+") + (cmd.endsWith("op") ? "o" : "v");
        for (String nick : args.split("\\s+")) {
            validateNick(nick);
            service().sendCommand("MODE", channel, mode, nick);
        }
    }

    private void commandMode(String args) throws IOException {
        ui.requireConnection();
        if (args.isEmpty()) {
            String channel = ui.requireChannel();
            events.expectModes(channel);
            service().sendCommand("MODE", channel);
            return;
        }
        String[] tokens = args.split("\\s+");
        List<String> params = new ArrayList<>();
        if (tokens[0].startsWith("+") || tokens[0].startsWith("-")) {
            params.add(ui.requireChannel());
        }
        params.addAll(List.of(tokens));
        if (params.size() == 1 && IrcClientService.isChannelName(params.get(0))) {
            events.expectModes(params.get(0));
        }
        service().sendCommand("MODE", params.toArray(String[]::new));
    }

    void exportHistory() {
        String buffer = ui.getActiveBuffer();
        if (buffer == null || buffer.equals(ui.getServerBuffer())) {
            ui.errorLine(tr("Відкрийте вкладку каналу або приватного діалогу, щоб експортувати історію"));
            return;
        }
        List<Message> lines = ui.linesOf(buffer);
        if (lines.isEmpty()) {
            ui.errorLine(tr("У вкладці {0} ще немає повідомлень", buffer));
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle(tr("Експорт історії {0}", buffer));
        chooser.setInitialFileName(exportFileName(buffer));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(tr("Текстовий файл (*.txt)"), "*.txt"));
        File file = chooser.showSaveDialog(settings.window());
        if (file == null) {
            return;
        }
        if (!file.getName().toLowerCase(Locale.ROOT).endsWith(".txt")) {
            file = new File(file.getParentFile(), file.getName() + ".txt");
        }
        List<String> text = new ArrayList<>();
        text.add(tr("Історія {0} на сервері {1}", buffer, ui.getServerBuffer()));
        text.add(tr("Експортовано {0}, рядків: {1}", LocalDateTime.now().format(FULL_DATE_FORMAT), lines.size()));
        text.add("");
        for (Message message : lines) {
            text.add(exportLine(message));
        }
        try {
            Files.write(file.toPath(), text, StandardCharsets.UTF_8);
            ui.systemLine(buffer, SYS_INFO, tr("Історію збережено у файл {0}", file.getAbsolutePath()));
        } catch (IOException | SecurityException e) {
            ui.errorLine(tr("Не вдалося зберегти файл {0}: {1}", file.getName(), e.getMessage()));
        }
    }

    private static String exportFileName(String buffer) {
        return buffer.replaceAll("[\\\\/:*?\"<>|]", "_") + "_" + LocalDate.now() + ".txt";
    }

    private static String exportLine(Message m) {
        String time = m.getSentAt() == null ? "" : "[" + m.getSentAt().format(EXPORT_TIME_FORMAT) + "] ";
        String body;
        if (SYSTEM.equals(m.getType())) {
            body = m.getSender() + " " + stripFormatting(m.getText());
        } else if (isAction(m.getText())) {
            body = "* " + m.getSender() + " " + stripFormatting(ctcpBody(m.getText()).substring(7));
        } else if ("NOTICE".equals(m.getType())) {
            body = "-" + m.getSender() + "- " + stripFormatting(m.getText());
        } else {
            body = "<" + m.getSender() + "> " + stripFormatting(m.getText());
        }
        return time + body + (m.isDelivered() ? "" : tr("  (не доставлено)"));
    }
}
