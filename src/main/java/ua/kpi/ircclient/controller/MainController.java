package ua.kpi.ircclient.controller;

import static ua.kpi.ircclient.service.IrcClientService.tr;

import ua.kpi.ircclient.model.Message;
import ua.kpi.ircclient.model.ServerProfile;
import ua.kpi.ircclient.protocol.IrcMessage;
import ua.kpi.ircclient.service.IMessageHandler;
import ua.kpi.ircclient.service.IrcClientService;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.*;

public class MainController implements IMessageHandler {

    private static final int MAX_LINES_PER_BUFFER = 1000;

    private static final KeyCombination COPY_KEYS = new KeyCodeCombination(KeyCode.C, KeyCombination.SHORTCUT_DOWN);

    static final String SYSTEM = "SYSTEM";
    static final String SYS_INFO = "*";
    static final String SYS_ERROR = "!";
    static final String SYS_JOIN = "-->";
    static final String SYS_PART = "<--";
    static final String SYS_TOPIC = "---";

    @FXML private BorderPane rootPane;
    @FXML private SplitPane splitPane;
    @FXML private Region statusDot;
    @FXML private Label serverLabel;
    @FXML private ListView<String> bufferList;
    @FXML private Label bufferTitleLabel;
    @FXML private Label topicLabel;
    @FXML private Label modesLabel;
    @FXML private ListView<Message> messageList;
    @FXML private Label nickLabel;
    @FXML private TextField inputField;
    @FXML private Button sendButton;
    @FXML private StackPane connectOverlay;
    @FXML private ComboBox<ServerProfile> profileCombo;
    @FXML private TextField hostField;
    @FXML private TextField portField;
    @FXML private CheckBox tlsCheckBox;
    @FXML private TextField nickField;
    @FXML private TextField usernameField;
    @FXML private TextField realNameField;
    @FXML private PasswordField passwordField;
    @FXML private Label connectErrorLabel;
    @FXML private Button connectButton;
    @FXML private Button deleteProfileButton;
    @FXML private VBox membersPane;
    @FXML private Label memberCountLabel;
    @FXML private ListView<String> memberList;
    @FXML private Label statusLabel;
    @FXML private MenuItem disconnectMenuItem;
    @FXML private RadioMenuItem themeLightItem;
    @FXML private RadioMenuItem themeDarkItem;
    @FXML private CheckMenuItem showMembersItem;
    @FXML private CheckMenuItem commandHintsItem;
    @FXML private MenuBar menuBar;
    @FXML private RadioMenuItem langUkItem;
    @FXML private RadioMenuItem langEnItem;
    @FXML private Button languageButton;


    private IrcClientService service;
    private InterfaceSettings settings;
    private ConnectionPanel connection;
    private MemberPanel members;
    private ChannelListWindow channelList;
    private ServerEventHandler events;
    private CommandHandler commands;
    private String myNick = "";
    private String serverBuffer;
    private String activeBuffer;
    private boolean online;
    private boolean quitRequested;

    private final ObservableList<String> bufferNames = FXCollections.observableArrayList();
    private final Map<String, ObservableList<Message>> buffers = new HashMap<>();
    private final Map<String, String> topics = new HashMap<>();
    private final Map<String, String> channelModes = new HashMap<>();
    private final Map<String, Integer> unread = new HashMap<>();
    private final Set<String> mentioned = new HashSet<>();
    private final Set<String> joinedChannels = new HashSet<>();
    private final Set<String> closingBuffers = new HashSet<>();
    private final Set<Message> highlighted = Collections.newSetFromMap(new WeakHashMap<>());
    private final ObservableList<Message> emptyBuffer = FXCollections.observableArrayList();


    @FXML
    private void initialize() {
        settings = new InterfaceSettings(this, rootPane, menuBar, membersPane,
                langUkItem, langEnItem, languageButton, themeLightItem, themeDarkItem);
        settings.loadSavedLanguage();
        connection = new ConnectionPanel(this, connectOverlay, profileCombo, hostField, portField, tlsCheckBox,
                nickField, usernameField, realNameField, passwordField, connectErrorLabel, connectButton,
                deleteProfileButton, statusDot, statusLabel, disconnectMenuItem);
        members = new MemberPanel(this, memberList, splitPane, membersPane, showMembersItem);
        channelList = new ChannelListWindow(this, settings);
        events = new ServerEventHandler(this, channelList);
        commands = new CommandHandler(this, settings, events, channelList, inputField);
        // елементи, тексти яких змінюються програмно: їх не перекладає translateInterface
        settings.markDynamic(serverLabel, statusLabel, bufferTitleLabel, topicLabel, modesLabel,
                nickLabel, memberCountLabel, languageButton, connectButton, connectErrorLabel,
                langUkItem, langEnItem);

        bufferList.setItems(bufferNames);
        bufferList.setCellFactory(list -> new ChatCells.BufferCell(this));
        bufferList.getSelectionModel().selectedItemProperty()
                .addListener((obs, old, selected) -> switchTo(selected));

        messageList.setItems(emptyBuffer);
        messageList.setPlaceholder(new Label(tr("Тут з'являться повідомлення")));
        messageList.setCellFactory(list -> new ChatCells.MessageCell(this, list));
        messageList.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        messageList.setOnKeyPressed(event -> {
            if (COPY_KEYS.match(event)) {
                copySelectedMessages();
                event.consume();
            }
        });
        messageList.setContextMenu(buildMessageMenu());

        commandHintsItem.setSelected(commands.isHintsEnabled());

        updateConnectionUi(false, tr("Не підключено"));
        updateHeader();
        members.updateVisibility(activeBuffer);
        connection.show();
        settings.applyLanguage(IrcClientService.getLanguage(), false);
    }


    public void applySavedTheme() {
        settings.applySavedTheme();
    }

    public void shutdown() {
        IrcClientService current = service;
        service = null;
        if (current != null) {
            current.removeMessageHandler(this);
            current.disconnect("Leaving");
            current.close();
        }
    }

    @Override
    public void onMessage(IrcMessage message) {
        Platform.runLater(() -> {
            try {
                events.handle(message);
            } catch (RuntimeException e) {
                errorLine(tr("Не вдалося показати повідомлення сервера: {0}", e.getMessage()));
            }
        });
    }

    @Override
    public void onConnectionStateChanged(boolean connected, String status) {
        Platform.runLater(() -> updateConnectionUi(connected, status));
    }

    @Override
    public void onError(String error) {
        Platform.runLater(() -> errorLine(error));
    }


    @FXML
    private void onShowConnect() {
        connection.show();
    }

    @FXML
    private void onHideConnect() {
        connection.hide();
        inputField.requestFocus();
    }

    @FXML
    private void onDeleteProfile() {
        connection.deleteSelectedProfile();
    }

    @FXML
    private void onConnect() {
        connection.connect();
    }

    IrcClientService startSession(IrcClientService next, String host, String nick) {
        IrcClientService previous = service;
        if (previous != null) {
            previous.removeMessageHandler(this);
        }
        service = next;
        next.addMessageHandler(this);
        resetSession(host, nick);
        return previous;
    }

    @FXML
    private void onDisconnect() {
        showCommandHint("/quit", "QUIT");
        disconnectAsync(null);
    }

    void disconnectAsync(String quitMessage) {
        IrcClientService current = service;
        if (current == null) {
            errorLine(tr("Немає активного підключення"));
            return;
        }
        quitRequested = true;
        runInBackground("irc-disconnect", () -> current.disconnect(quitMessage));
    }

    @FXML
    private void onExit() {
        Platform.exit();
    }

    private void resetSession(String host, String nick) {
        bufferList.getSelectionModel().clearSelection();
        bufferNames.clear();
        buffers.clear();
        members.clearAll();
        topics.clear();
        channelModes.clear();
        unread.clear();
        mentioned.clear();
        joinedChannels.clear();
        closingBuffers.clear();
        events.reset();
        activeBuffer = null;
        online = false;
        quitRequested = false;
        setMyNick(nick);
        serverBuffer = host;
        serverLabel.setText(host);
        openBuffer(host, true);
    }

    void updateConnectionUi(boolean connected, String status) {
        boolean registered = connected && service != null && service.isRegistered();
        connection.showState(connected, registered, status);
        if (registered) {
            setMyNick(service.getNickname());
        }
        if (connected) {
            online = true;
        } else {
            if (online && serverBuffer != null) {
                systemLine(serverBuffer, SYS_INFO, status);
            }
            joinedChannels.clear();
            members.emptyAll();
            updateHeader();
        }
    }

    void focusInput() {
        inputField.requestFocus();
    }


    static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    String findBuffer(String name) {
        if (name == null) {
            return null;
        }
        for (String buffer : bufferNames) {
            if (buffer.equalsIgnoreCase(name)) {
                return buffer;
            }
        }
        return null;
    }

    String openBuffer(String name, boolean select) {
        String buffer = findBuffer(name);
        if (buffer == null) {
            buffer = name;
            ObservableList<Message> lines = FXCollections.observableArrayList();
            buffers.put(key(name), lines);
            bufferNames.add(name);
            if (!name.equals(serverBuffer)) {
                loadHistory(name, lines);
            }
        }
        if (select) {
            bufferList.getSelectionModel().select(buffer);
        }
        return buffer;
    }

    private void loadHistory(String name, ObservableList<Message> lines) {
        if (service == null) {
            return;
        }
        try {
            List<Message> history = service.getHistory(name);
            if (!history.isEmpty()) {
                lines.add(systemMessage(name, SYS_TOPIC, tr("Історія повідомлень з попередніх сесій")));
                lines.addAll(history);
                lines.add(systemMessage(name, SYS_TOPIC, tr("Кінець історії")));
            }
        } catch (RuntimeException e) {
            lines.add(systemMessage(name, SYS_ERROR, tr("Не вдалося завантажити історію: {0}", e.getMessage())));
        }
    }

    void removeBuffer(String buffer) {
        boolean wasActive = buffer.equals(activeBuffer);
        bufferNames.remove(buffer);
        String k = key(buffer);
        buffers.remove(k);
        members.forget(buffer);
        topics.remove(k);
        channelModes.remove(k);
        unread.remove(k);
        mentioned.remove(k);
        if (wasActive && serverBuffer != null) {
            bufferList.getSelectionModel().select(serverBuffer);
        }
    }

    void renameBuffer(String buffer, String newName) {
        String oldKey = key(buffer);
        ObservableList<Message> lines = buffers.remove(oldKey);
        buffers.put(key(newName), lines);
        boolean wasActive = buffer.equals(activeBuffer);
        bufferNames.set(bufferNames.indexOf(buffer), newName);
        if (wasActive) {
            bufferList.getSelectionModel().select(newName);
        }
    }

    void closeBuffer(String buffer) {
        if (buffer == null) {
            return;
        }
        if (buffer.equals(serverBuffer)) {
            errorLine(tr("Вкладку сервера не можна закрити. Щоб відключитися: /quit"));
            return;
        }
        if (IrcClientService.isChannelName(buffer) && joinedChannels.contains(key(buffer)) && isConnected()) {
            closingBuffers.add(key(buffer));
            run(() -> service.partChannel(buffer, null));
        } else {
            removeBuffer(buffer);
        }
    }

    private void switchTo(String buffer) {
        if (buffer == null) {
            return;
        }
        activeBuffer = buffer;
        ObservableList<Message> lines = buffers.get(key(buffer));
        messageList.setItems(lines != null ? lines : emptyBuffer);
        unread.remove(key(buffer));
        mentioned.remove(key(buffer));
        bufferList.refresh();
        members.show(buffer);
        updateHeader();
        members.updateVisibility(activeBuffer);
        scrollToEnd();
        inputField.requestFocus();
    }

    void appendMessage(String buffer, Message message, boolean highlight) {
        ObservableList<Message> lines = buffers.get(key(buffer));
        if (lines == null) {
            return;
        }
        if (highlight && !SYSTEM.equals(message.getType())) {
            highlighted.add(message);
        }
        lines.add(message);
        if (lines.size() > MAX_LINES_PER_BUFFER) {
            lines.remove(0, lines.size() - MAX_LINES_PER_BUFFER);
        }
        if (buffer.equals(activeBuffer)) {
            scrollToEnd();
        } else if (!SYSTEM.equals(message.getType())) {
            unread.merge(key(buffer), 1, Integer::sum);
            if (highlight) {
                mentioned.add(key(buffer));
            }
            bufferList.refresh();
        }
    }

    void systemLine(String buffer, String symbol, String text) {
        String target = buffer != null && buffers.containsKey(key(buffer)) ? buffer : activeOrServer();
        if (target == null) {
            settings.showAlert(Alert.AlertType.INFORMATION, text);
            return;
        }
        appendMessage(target, systemMessage(target, symbol, text), false);
    }

    void errorLine(String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        if (activeOrServer() == null) {
            if (connection.isVisible()) {
                connection.showError(text);
            } else {
                settings.showAlert(Alert.AlertType.ERROR, text);
            }
            return;
        }
        systemLine(activeOrServer(), SYS_ERROR, text);
    }

    private static Message systemMessage(String buffer, String symbol, String text) {
        return new Message(0, buffer, symbol, text, SYSTEM, LocalDateTime.now(), true);
    }

    String activeOrServer() {
        return activeBuffer != null ? activeBuffer : serverBuffer;
    }

    String bufferOrActive(String name) {
        String buffer = findBuffer(name);
        return buffer != null ? buffer : activeOrServer();
    }

    private void scrollToEnd() {
        int size = messageList.getItems().size();
        if (size > 0) {
            messageList.scrollTo(size - 1);
        }
    }

    void updateHeader() {
        String buffer = activeBuffer;
        if (buffer == null) {
            bufferTitleLabel.setText("Strim");
            topicLabel.setText(tr("Підключіться до сервера, щоб почати спілкування"));
            modesLabel.setText("");
            memberCountLabel.setText("");
            return;
        }
        bufferTitleLabel.setText(buffer);
        if (buffer.equals(serverBuffer)) {
            topicLabel.setText(tr("Повідомлення сервера"));
            modesLabel.setText("");
        } else if (IrcClientService.isChannelName(buffer)) {
            String topic = ChatCells.stripFormatting(topics.getOrDefault(key(buffer), ""));
            boolean joined = joinedChannels.contains(key(buffer));
            topicLabel.setText(joined ? topic : tr("(ви не перебуваєте в каналі)"));
            topicLabel.setTooltip(topic.isEmpty() ? null : new Tooltip(topic));
            modesLabel.setText(channelModes.getOrDefault(key(buffer), ""));
        } else {
            topicLabel.setText(tr("Приватний діалог"));
            modesLabel.setText("");
        }
        ObservableList<String> list = members.listFor(buffer);
        long ops = list.stream().filter(n -> !n.isEmpty() && "~&@".indexOf(n.charAt(0)) >= 0).count();
        memberCountLabel.setText(tr("{0} учасн. · {1} оп.", list.size(), ops));
    }


    @FXML
    private void onSend() {
        String input = inputField.getText();
        if (input == null || input.isBlank()) {
            return;
        }
        inputField.clear();
        clearCommandHint();
        if (input.startsWith("/") && !input.startsWith("//")) {
            commands.execute(input.substring(1).trim());
        } else {
            commands.sendText(input.startsWith("//") ? input.substring(1) : input);
        }
    }


    void showCommandHint(String command, String ircLine) {
        commands.showHint(command, ircLine);
    }

    void clearCommandHint() {
        commands.clearHint();
    }


    @FXML
    private void onJoinDialog() {
        commands.showJoinDialog();
    }

    @FXML
    private void onChannelList() {
        commands.openChannelList();
    }

    @FXML
    private void onEditTopic() {
        commands.showTopicDialog();
    }

    @FXML
    private void onMetadata() {
        commands.showMetadata();
    }

    @FXML
    private void onModePublic() {
        commands.setAccessMode("-ps", tr("публічний"));
    }

    @FXML
    private void onModePrivate() {
        commands.setAccessMode("+p-s", tr("приватний"));
    }

    @FXML
    private void onModeSecret() {
        commands.setAccessMode("+s-p", tr("секретний"));
    }

    @FXML
    private void onCloseBuffer() {
        closeBufferFromMenu(activeBuffer);
    }


    void closeBufferFromMenu(String buffer) {
        if (buffer != null && !buffer.equals(serverBuffer)) {
            boolean channel = IrcClientService.isChannelName(buffer) && joinedChannels.contains(key(buffer));
            showCommandHint("/close", channel ? "PART " + buffer : null);
        }
        closeBuffer(buffer);
    }

    @FXML
    private void onExportHistory() {
        commands.showHint("/export", null);
        commands.exportHistory();
    }

    @FXML
    private void onThemeLight() {
        commands.selectTheme(InterfaceSettings.THEME_LIGHT);
    }

    @FXML
    private void onThemeDark() {
        commands.selectTheme(InterfaceSettings.THEME_DARK);
    }

    @FXML
    private void onToggleMembers() {
        members.updateVisibility(activeBuffer);
    }

    @FXML
    private void onToggleCommandHints() {
        commands.setHintsEnabled(commandHintsItem.isSelected());
    }

    @FXML
    private void onHelp() {
        commands.showHelpFromMenu();
    }

    @FXML
    private void onAbout() {
        settings.showAbout();
    }

    @FXML
    private void onNickLabelClicked() {
        commands.showNickDialog();
    }

    @FXML
    private void onLangUk() {
        settings.selectLanguage(IrcClientService.language_uk);
    }

    @FXML
    private void onLangEn() {
        settings.selectLanguage(IrcClientService.language_en);
    }

    @FXML
    private void onToggleLanguage() {
        boolean english = IrcClientService.language_en.equals(IrcClientService.getLanguage());
        settings.selectLanguage(english ? IrcClientService.language_uk : IrcClientService.language_en);
    }

    void refreshDynamicTexts() {
        if (serverBuffer == null) {
            serverLabel.setText(tr("Не підключено"));
        }
        connection.refreshTexts();
        messageList.setPlaceholder(new Label(tr("Тут з'являться повідомлення")));
        bufferList.setCellFactory(list -> new ChatCells.BufferCell(this));
        messageList.setContextMenu(buildMessageMenu());
        members.refreshMenu();
        messageList.refresh();
        channelList.reset();
        updateHeader();
    }


    IrcClientService getService() {
        return service;
    }

    InterfaceSettings getSettings() {
        return settings;
    }

    ConnectionPanel getConnection() {
        return connection;
    }

    MemberPanel getMembers() {
        return members;
    }

    String getMyNick() {
        return myNick;
    }

    void setMyNick(String nick) {
        myNick = nick;
        nickLabel.setText(nick);
    }

    String getServerBuffer() {
        return serverBuffer;
    }

    String getActiveBuffer() {
        return activeBuffer;
    }

    ObservableList<String> getBufferNames() {
        return bufferNames;
    }

    boolean isQuitRequested() {
        return quitRequested;
    }

    boolean isHighlighted(Message message) {
        return highlighted.contains(message);
    }

    int unreadCount(String buffer) {
        return unread.getOrDefault(key(buffer), 0);
    }

    boolean isMentioned(String buffer) {
        return mentioned.contains(key(buffer));
    }

    boolean isConnected() {
        return service != null && service.isConnected();
    }

    void requireConnection() throws IOException {
        if (!isConnected()) {
            throw new IOException(tr("Немає з'єднання з сервером. Підключіться: Сервер → Підключитися"));
        }
    }

    String requireChannel() {
        if (activeBuffer == null || !IrcClientService.isChannelName(activeBuffer)) {
            throw new IllegalArgumentException(tr("Ця команда працює лише у вкладці каналу"));
        }
        return activeBuffer;
    }

    boolean isJoined(String channel) {
        return joinedChannels.contains(key(channel));
    }

    void setJoined(String buffer, boolean joined) {
        if (joined) {
            joinedChannels.add(key(buffer));
        } else {
            joinedChannels.remove(key(buffer));
        }
    }

    boolean finishClosing(String buffer) {
        return closingBuffers.remove(key(buffer));
    }

    String getTopic(String channel) {
        return topics.getOrDefault(key(channel), "");
    }

    void setTopic(String channel, String topic) {
        topics.put(key(channel), topic);
    }

    void setChannelModes(String channel, String modes) {
        channelModes.put(key(channel), modes);
    }

    List<Message> linesOf(String buffer) {
        ObservableList<Message> lines = buffers.get(key(buffer));
        return lines == null ? List.of() : lines;
    }

    void clearActiveBuffer() {
        if (activeBuffer != null) {
            ObservableList<Message> lines = buffers.get(key(activeBuffer));
            if (lines != null) {
                lines.clear();
            }
        }
    }

    void run(NetworkAction action) {
        try {
            requireConnection();
            action.run();
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            errorLine(e.getMessage());
        }
    }

    @FunctionalInterface
    interface NetworkAction {
        void run() throws IOException;
    }

    public static void runInBackground(String name, Runnable task) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        thread.start();
    }

    private ContextMenu buildMessageMenu() {
        MenuItem copy = new MenuItem(tr("Копіювати"));
        copy.setOnAction(e -> copySelectedMessages());
        ContextMenu menu = new ContextMenu(copy);
        menu.setOnShowing(e -> copy.setDisable(messageList.getSelectionModel().isEmpty()));
        return menu;
    }

    private void copySelectedMessages() {
        List<Integer> indices = new ArrayList<>(messageList.getSelectionModel().getSelectedIndices());
        if (indices.isEmpty()) {
            return;
        }
        Collections.sort(indices);
        StringJoiner text = new StringJoiner(System.lineSeparator());
        for (int index : indices) {
            text.add(CommandHandler.exportLine(messageList.getItems().get(index)));
        }
        ClipboardContent content = new ClipboardContent();
        content.putString(text.toString());
        Clipboard.getSystemClipboard().setContent(content);
    }

    public static void addLine(ObservableList<Message> lines, Message message) {
        lines.add(message);
        if (lines.size() > MAX_LINES_PER_BUFFER) {
            lines.remove(0, lines.size() - MAX_LINES_PER_BUFFER);
        }
    }


}

