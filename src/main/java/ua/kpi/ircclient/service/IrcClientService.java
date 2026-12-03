package ua.kpi.ircclient.service;

import ua.kpi.ircclient.data.Message;
import ua.kpi.ircclient.data.MessageHistoryStore;
import ua.kpi.ircclient.data.ProfileStore;
import ua.kpi.ircclient.data.ServerProfile;
import ua.kpi.ircclient.network.ConnectionManager;
import ua.kpi.ircclient.network.IConnection;
import ua.kpi.ircclient.network.IrcServer;
import ua.kpi.ircclient.network.NetworkReaderThread;
import ua.kpi.ircclient.network.channel.IConnectionProvider;
import ua.kpi.ircclient.operation.OperationDispatcher;
import ua.kpi.ircclient.operation.SingleOperation;
import ua.kpi.ircclient.protocol.IrcMessage;
import ua.kpi.ircclient.ui.IMessageHandler;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLHandshakeException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;


public class IrcClientService {

    public static final String language_uk = "uk";
    public static final String language_en = "en";
    private static final String dictionary_name = "ua.kpi.ircclient.service.messages";

    private static volatile ResourceBundle dictionary;
    private static volatile String language = language_uk;

    private static final int max_reconnect = 5;
    private static final int reconnect_step = 5;
    private static final int disconnect_timeout = 2000;
    private static final int history_limit = 200;

    private static final int max_message_bytes = 400;
    private static final char CTCP = '\u0001';

    private static final Pattern NICKNAME = Pattern.compile("[A-Za-z\\[\\]\\\\`_^{|}][A-Za-z0-9\\[\\]\\\\`_^{|}-]*");
    private static final Pattern CHANNEL = Pattern.compile("[#&+!][^\\s,\\x07]{1,49}");

    private final String host;
    private final int port;
    private final boolean useTls;
    private final String username;
    private final String realName;
    private final String password;
    private volatile String nickname;

    private final IConnectionProvider connectionProvider;
    private final ConnectionManager connectionManager;
    private final OperationDispatcher dispatcher;
    private final List<IMessageHandler> messageHandlers = new CopyOnWriteArrayList<>();
    private final MessageHistoryStore historyStore;
    private final ProfileStore profileStore;
    private volatile NetworkReaderThread readerThread;
    private volatile IConnection activeConnection;
    private volatile ServerProfile currentProfile;

    private final Map<String, String> joinedChannels = new ConcurrentHashMap<>();
    private final Map<String, String> pendingKeys = new ConcurrentHashMap<>();

    private volatile boolean registered;
    private volatile boolean wasRegistered;
    private volatile boolean userDisconnect;
    private volatile boolean noReconnect;
    private volatile boolean saslPending;
    private volatile Thread reconnectThread;
    private volatile LocalDateTime sessionStart = LocalDateTime.now();

    IrcClientService(String host, int port, boolean useTls, IConnectionProvider connectionProvider,
                     String nickname, String username, String realName, String password) {
        this.host = host;
        this.port = port;
        this.useTls = useTls;
        this.connectionProvider = connectionProvider;
        this.nickname = nickname;
        this.username = username;
        this.realName = realName;
        this.password = password;

        this.connectionManager = ConnectionManager.getInstance();
        this.dispatcher = new OperationDispatcher(connectionManager);
        this.historyStore = new MessageHistoryStore();
        this.profileStore = new ProfileStore();
    }

    public static void setLanguage(String code) {
        if (language_en.equalsIgnoreCase(code)) {
            try {
                dictionary = ResourceBundle.getBundle(dictionary_name, Locale.ENGLISH);
                language = language_en;
                return;
            } catch (MissingResourceException e) {

            }
        }
        dictionary = null;
        language = language_uk;
    }

    public static String getLanguage() {
        return language;
    }

    public static String normalizeLanguage(String code) {
        if (code == null) {
            return null;
        }
        return switch (code.trim().toLowerCase(Locale.ROOT)) {
            case "uk", "ua", "ukr", "ukrainian", "українська" -> language_uk;
            case "en", "eng", "english", "англійська" -> language_en;
            default -> null;
        };
    }

    public static String tr(String text, Object... args) {
        String result = text;
        ResourceBundle current = dictionary;
        if (current != null && text != null && current.containsKey(text)) {
            result = current.getString(text);
        }
        if (result != null) {
            for (int i = 0; i < args.length; i++) {
                result = result.replace("{" + i + "}", String.valueOf(args[i]));
            }
        }
        return result;
    }


    public static boolean isChannelName(String name) {
        return name != null && !name.isEmpty() && "#&+!".indexOf(name.charAt(0)) >= 0;
    }

    public static boolean isValidChannelName(String name) {
        return name != null && CHANNEL.matcher(name).matches();
    }

    public static boolean isValidNickname(String nick) {
        return nick != null && nick.length() <= 64 && NICKNAME.matcher(nick).matches();
    }


    public static List<ServerProfile> loadSavedProfiles() {
        try (ProfileStore store = new ProfileStore()) {
            return store.findAll();
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    public static boolean deleteSavedProfile(ServerProfile profile) {
        try (ProfileStore store = new ProfileStore()) {
            return store.delete(profile.getId());
        }
    }

    public static String loadSetting(String key, String defaultValue) {
        try (ProfileStore store = new ProfileStore()) {
            String value = store.getSetting(key);
            return value != null ? value : defaultValue;
        } catch (RuntimeException e) {
            return defaultValue;
        }
    }

    public static boolean saveSetting(String key, String value) {
        try (ProfileStore store = new ProfileStore()) {
            store.saveSetting(key, value);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public void addMessageHandler(IMessageHandler handler) {
        messageHandlers.add(handler);
    }

    public void removeMessageHandler(IMessageHandler handler) {
        messageHandlers.remove(handler);
    }

    public void connect() throws IOException {
        userDisconnect = false;
        noReconnect = false;
        wasRegistered = false;
        sessionStart = LocalDateTime.now();
        openConnection();
    }

    private void openConnection() throws IOException {
        notifyConnectionState(false, tr("Підключення до {0}...", describeServer()));
        IConnection connection = connectionProvider.createConnection();
        try {
            connection.connect(new IrcServer(host, port));
        } catch (IOException e) {
            connection.close();
            throw new IOException(describeConnectError(e), e);
        }
        if (userDisconnect) {
            connection.close();
            throw new IOException(tr("Підключення скасовано"));
        }

        connectionManager.setConnection(connection);
        activeConnection = connection;
        registered = false;
        saslPending = false;

        NetworkReaderThread reader = new NetworkReaderThread(connection, this);
        readerThread = reader;
        reader.start();
        notifyConnectionState(true, tr("Реєстрація на сервері {0}...", describeServer()));

        SingleOperation nick = new SingleOperation("NICK", nickname);
        SingleOperation user = new SingleOperation("USER", username, "0", "*", realName);
        if (password != null) {
            saslPending = true;
            dispatcher.dispatch(new SingleOperation("CAP", "REQ", "sasl"));
        }
        dispatcher.dispatch(nick);
        dispatcher.dispatch(user);

        saveProfile();
    }

    public void disconnect(String quitMessage) {
        userDisconnect = true;
        Thread reconnect = reconnectThread;
        if (reconnect != null) {
            reconnect.interrupt();
        }
        NetworkReaderThread reader = readerThread;
        if (connectionManager.isConnected()) {
            String reason = quitMessage == null || quitMessage.isBlank() ? "Leaving" : quitMessage;
            try {
                dispatcher.dispatch(new SingleOperation("QUIT", reason));
                if (reader != null && reader != Thread.currentThread()) {
                    reader.join(disconnect_timeout);
                }
            } catch (IOException | IllegalArgumentException ignored) {

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (reader != null) {
            reader.shutdown();
        }
        readerThread = null;
        closeActiveConnection();
        registered = false;
        joinedChannels.clear();
        notifyConnectionState(false, tr("Відключено від сервера {0}", describeServer()));
    }

    public void close() {
        historyStore.close();
        profileStore.close();
    }

    public void onConnectionLost(NetworkReaderThread source, String reason) {
        if (source != readerThread || userDisconnect) {
            return;
        }
        readerThread = null;
        closeActiveConnection();
        registered = false;
        saslPending = false;

        if (!wasRegistered) {
            notifyError(tr("Сервер закрив з'єднання під час реєстрації ({0}). Перевірте порт і тип шифрування: "
                    + "зазвичай TLS - 6697, без шифрування - 6667", reason));
            notifyConnectionState(false, tr("Не підключено"));
            return;
        }
        notifyError(tr("З'єднання з сервером втрачено: {0}", reason));
        if (noReconnect) {
            notifyConnectionState(false, tr("Не підключено"));
            return;
        }
        scheduleReconnect();
    }

    public void onProcessingError(String rawLine, RuntimeException error) {
        notifyError(tr("Не вдалося обробити повідомлення сервера: {0}", error.getMessage()));
    }

    private void scheduleReconnect() {
        Thread thread = new Thread(() -> {
            for (int attempt = 1; attempt <= max_reconnect && !userDisconnect; attempt++) {
                int delay = reconnect_step * attempt;
                notifyConnectionState(false, tr("З'єднання втрачено. Повторне підключення через {0} с (спроба {1} з "
                        + "{2})", delay, attempt, max_reconnect));
                try {
                    Thread.sleep(delay * 1000L);
                } catch (InterruptedException e) {
                    return;
                }
                if (userDisconnect) {
                    return;
                }
                try {
                    openConnection();
                    return;
                } catch (IOException | RuntimeException e) {
                    notifyError(tr("Спроба перепідключення {0} не вдалася: {1}", attempt, e.getMessage()));
                }
            }
            if (!userDisconnect) {
                notifyConnectionState(false, tr("Не вдалося відновити з'єднання. Підключіться повторно"));
            }
        }, "irc-reconnect");
        thread.setDaemon(true);
        reconnectThread = thread;
        thread.start();
    }

    private void closeActiveConnection() {
        IConnection connection = activeConnection;
        activeConnection = null;
        if (connection != null) {
            if (connectionManager.getConnection() == connection) {
                connectionManager.disconnect();
            } else {
                connection.close();
            }
        }
    }

    private String describeServer() {
        return host + ":" + port + (useTls ? " (TLS)" : "");
    }

    private String describeConnectError(IOException e) {
        if (e instanceof UnknownHostException) {
            return tr("Сервер «{0}» не знайдено. Перевірте адресу та підключення до Інтернету", host);
        }
        if (e instanceof SocketTimeoutException) {
            return tr("Сервер {0}:{1} не відповідає (вичерпано час очікування)", host, port);
        }
        if (e instanceof ConnectException) {
            return tr("Сервер {0}:{1} відхилив з'єднання. Перевірте порт", host, port);
        }
        if (e instanceof NoRouteToHostException) {
            return tr("Немає мережевого маршруту до сервера {0}. Перевірте підключення до Інтернету", host);
        }
        if (e instanceof SSLHandshakeException) {
            String message = e.getMessage() == null ? "" : e.getMessage();
            if (message.contains("PKIX") || message.contains("certificate") || message.contains("No subject")) {
                return tr("Сертифікат сервера {0} не пройшов перевірку. З'єднання небезпечне", host);
            }
            return tr("Не вдалося встановити TLS-з'єднання з {0}:{1}. Можливо, цей порт не підтримує TLS (зазвичай "
                    + "TLS - 6697)", host, port);
        }
        if (e instanceof SSLException) {
            return tr("Помилка TLS під час підключення до {0}:{1}. Можливо, порт не підтримує шифрування (зазвичай "
                    + "TLS - 6697, без шифрування - 6667)", host, port);
        }
        return tr("Помилка мережі: {0}", (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
    }


    public void execute(SingleOperation operation) throws IOException {
        dispatcher.dispatch(operation);
    }

    public void sendCommand(String command, String... params) throws IOException {
        execute(new SingleOperation(command, params));
    }

    public void sendRaw(String line) throws IOException {
        if (line == null || line.isBlank()) {
            throw new IllegalArgumentException(tr("Порожня команда"));
        }
        if (line.indexOf('\r') >= 0 || line.indexOf('\n') >= 0 || line.indexOf('\0') >= 0) {
            throw new IllegalArgumentException(tr("Команда містить заборонені символи переведення рядка"));
        }
        dispatcher.dispatchRaw(line);
    }

    public void joinChannel(String channel, String key) throws IOException {
        pendingKeys.put(channel.toLowerCase(Locale.ROOT), key == null ? "" : key);
        if (key == null || key.isBlank()) {
            sendCommand("JOIN", channel);
        } else {
            sendCommand("JOIN", channel, key);
        }
    }

    public void partChannel(String channel, String reason) throws IOException {
        if (reason == null || reason.isBlank()) {
            sendCommand("PART", channel);
        } else {
            sendCommand("PART", channel, reason);
        }
    }

    public void changeNickname(String newNickname) throws IOException {
        sendCommand("NICK", newNickname);
        if (!registered) {
            nickname = newNickname;
        }
    }

    public List<Message> sendMessage(String target, String text) {
        return sendChunks("PRIVMSG", target, text, false);
    }

    public List<Message> sendAction(String target, String action) {
        return sendChunks("PRIVMSG", target, action, true);
    }

    public List<Message> sendNotice(String target, String text) {
        return sendChunks("NOTICE", target, text, false);
    }

    public void sendToService(String serviceNick, String text) throws IOException {
        sendCommand("PRIVMSG", serviceNick, text);
    }

    private List<Message> sendChunks(String command, String target, String text, boolean action) {
        int limit = Math.max(50, max_message_bytes - utf8Length(target) - (action ? 9 : 0));
        List<Message> sent = new ArrayList<>();
        boolean failed = false;
        for (String chunk : splitByBytes(text, limit)) {
            String payload = action ? CTCP + "ACTION " + chunk + CTCP : chunk;
            boolean delivered = false;
            if (!failed) {
                try {
                    sendCommand(command, target, payload);
                    delivered = true;
                } catch (IOException e) {
                    failed = true;
                    notifyError(tr("Повідомлення не доставлено: {0}", e.getMessage()));
                }
            }
            sent.add(saveToHistory(target, nickname, payload, command, delivered));
        }
        return sent;
    }

    static List<String> splitByBytes(String text, int maxBytes) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int bytes = 0;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            int length = utf8Length(codePoint);
            if (bytes + length > maxBytes && current.length() > 0) {
                int space = current.lastIndexOf(" ");
                if (space > current.length() / 2) {
                    String rest = current.substring(space + 1);
                    parts.add(current.substring(0, space));
                    current.setLength(0);
                    current.append(rest);
                    bytes = utf8Length(rest);
                } else {
                    parts.add(current.toString());
                    current.setLength(0);
                    bytes = 0;
                }
            }
            current.appendCodePoint(codePoint);
            bytes += length;
            i += Character.charCount(codePoint);
        }
        if (current.length() > 0) {
            parts.add(current.toString());
        }
        return parts;
    }

    private static int utf8Length(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    private static int utf8Length(int codePoint) {
        if (codePoint < 0x80) {
            return 1;
        }
        if (codePoint < 0x800) {
            return 2;
        }
        return codePoint < 0x10000 ? 3 : 4;
    }


    public List<Message> getHistory(String target) {
        ServerProfile profile = currentProfile;
        if (profile == null) {
            return List.of();
        }
        return historyStore.findByTarget(profile.getId(), target, sessionStart, history_limit);
    }

    public List<String> getRecentChannels() {
        ServerProfile profile = currentProfile;
        if (profile == null) {
            return List.of();
        }
        return profileStore.findChannels(profile.getId());
    }

    public boolean isConnected() {
        return connectionManager.isConnected() && activeConnection != null;
    }

    public boolean isRegistered() {
        return registered;
    }

    public String getNickname() {
        return nickname;
    }

    public String getHost() {
        return host;
    }

    public long getProfileId() {
        ServerProfile profile = currentProfile;
        return profile == null ? -1 : profile.getId();
    }

    private void saveProfile() {
        ServerProfile profile = currentProfile;
        if (profile == null) {
            profile = new ServerProfile(host, port, useTls, nickname, username, realName);
        } else {
            profile.setLastConnectedAt(LocalDateTime.now());
        }
        try {
            profileStore.save(profile);
            currentProfile = profile;
        } catch (IllegalStateException e) {
            notifyError(tr("{0}. Історія повідомлень не зберігатиметься", e.getMessage()));
        }
    }

    private Message saveToHistory(String target, String sender, String text, String type, boolean delivered) {
        ServerProfile profile = currentProfile;
        Message message = new Message(profile == null ? 0 : profile.getId(), target, sender, text,
                type, LocalDateTime.now(), delivered);
        if (profile != null) {
            try {
                historyStore.save(message);
            } catch (IllegalStateException e) {
                notifyError(e.getMessage());
            }
        }
        return message;
    }

    private void saveChannel(String channel, String topic, String modes, LocalDateTime joinedAt) {
        ServerProfile profile = currentProfile;
        if (profile == null || channel == null) {
            return;
        }
        try {
            profileStore.saveChannel(profile.getId(), channel, topic, modes, joinedAt);
        } catch (IllegalStateException e) {
            notifyError(e.getMessage());
        }
    }


    public void onMessageReceived(IrcMessage message) {
        handleProtocolState(message);
        for (IMessageHandler handler : messageHandlers) {
            handler.onMessage(message);
        }
    }

    private void handleProtocolState(IrcMessage message) {
        String sender = message.getSender();
        boolean fromMe = sender != null && sender.equalsIgnoreCase(nickname);

        switch (message.getCommand()) {
            case "001" -> {
                registered = true;
                wasRegistered = true;
                saslPending = false;
                if (message.getParam(0) != null) {
                    nickname = message.getParam(0);
                }
                notifyConnectionState(true, tr("Підключено до {0} як {1}", describeServer(), nickname));
                rejoinChannels();
            }
            case "CAP" -> handleCap(message);
            case "AUTHENTICATE" -> {
                if (saslPending && "+".equals(message.getParam(0))) {
                    sendSaslCredentials();
                }
            }
            case "903", "902", "904", "905", "906", "907", "908" -> finishCapNegotiation();
            case "465" -> noReconnect = true;
            case "NICK" -> {
                if (fromMe) {
                    nickname = message.getText();
                }
            }
            case "JOIN" -> {
                if (fromMe) {
                    String channel = message.getTarget();
                    String key = pendingKeys.remove(channel.toLowerCase(Locale.ROOT));
                    joinedChannels.put(channel, key == null ? "" : key);
                    saveChannel(channel, null, null, LocalDateTime.now());
                }
            }
            case "PART" -> {
                if (fromMe) {
                    forgetChannel(message.getTarget());
                }
            }
            case "KICK" -> {
                if (nickname.equalsIgnoreCase(message.getParam(1))) {
                    forgetChannel(message.getTarget());
                }
            }
            case "TOPIC" -> saveChannel(message.getTarget(), message.getText(), null, null);
            case "331" -> saveChannel(message.getParam(1), "", null, null);
            case "332" -> saveChannel(message.getParam(1), message.getLastParam(), null, null);
            case "324" -> {
                List<String> params = message.getParams();
                if (params.size() >= 3) {
                    saveChannel(params.get(1), null, String.join(" ", params.subList(2, params.size())), null);
                }
            }
            case "PRIVMSG", "NOTICE" -> handleChatMessage(message);
            default -> {
            }
        }
    }

    private void handleChatMessage(IrcMessage message) {
        String text = message.getText();
        String prefix = message.getPrefix();
        if (text == null || prefix == null || !prefix.contains("!")) {
            return;
        }
        boolean ctcp = text.length() > 1 && text.charAt(0) == CTCP;
        if (ctcp && !text.startsWith(CTCP + "ACTION ")) {
            if ("PRIVMSG".equals(message.getCommand())) {
                answerCtcp(message.getSender(), text);
            }
            return;
        }
        String conversation = isChannelName(message.getTarget()) ? message.getTarget() : message.getSender();
        saveToHistory(conversation, message.getSender(), text, message.getCommand(), true);
    }

    private void answerCtcp(String nick, String text) {
        String body = text.substring(1, text.charAt(text.length() - 1) == CTCP ? text.length() - 1 : text.length());
        String command = body.split(" ", 2)[0].toUpperCase(Locale.ROOT);
        String reply = switch (command) {
            case "VERSION" -> "VERSION Strim (Java " + Runtime.version().feature() + ", JavaFX)";
            case "PING" -> body;
            case "TIME" -> "TIME " + ZonedDateTime.now().format(DateTimeFormatter.RFC_1123_DATE_TIME);
            case "CLIENTINFO" -> "CLIENTINFO ACTION CLIENTINFO PING TIME VERSION";
            default -> null;
        };
        if (reply != null) {
            trySend(new SingleOperation("NOTICE", nick, CTCP + reply + CTCP));
        }
    }

    private void handleCap(IrcMessage message) {
        String subcommand = message.getParam(1);
        String capabilities = message.getLastParam();
        if (!saslPending || subcommand == null) {
            return;
        }
        if ("ACK".equalsIgnoreCase(subcommand) && capabilities != null && capabilities.contains("sasl")) {
            trySend(new SingleOperation("AUTHENTICATE", "PLAIN"));
        } else if ("NAK".equalsIgnoreCase(subcommand)) {
            notifyError(tr("Сервер не підтримує автентифікацію SASL, вхід в обліковий запис не виконано"));
            finishCapNegotiation();
        }
    }

    private void sendSaslCredentials() {
        String payload = nickname + '\0' + nickname + '\0' + password;
        String encoded = Base64.getEncoder().encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        for (int i = 0; i < encoded.length(); i += 400) {
            trySend(new SingleOperation("AUTHENTICATE", encoded.substring(i, Math.min(encoded.length(), i + 400))));
        }
        if (encoded.length() % 400 == 0) {
            trySend(new SingleOperation("AUTHENTICATE", "+"));
        }
    }

    private void finishCapNegotiation() {
        if (saslPending) {
            saslPending = false;
            trySend(new SingleOperation("CAP", "END"));
        }
    }

    private void rejoinChannels() {
        if (joinedChannels.isEmpty()) {
            return;
        }
        Map<String, String> channels = Map.copyOf(joinedChannels);
        joinedChannels.clear();
        channels.forEach((channel, key) -> {
            try {
                joinChannel(channel, key);
            } catch (IOException | IllegalArgumentException e) {
                notifyError(tr("Не вдалося повернутися до каналу {0}: {1}", channel, e.getMessage()));
            }
        });
    }

    private void forgetChannel(String channel) {
        if (channel != null) {
            joinedChannels.keySet().removeIf(name -> name.equalsIgnoreCase(channel));
        }
    }

    private void trySend(SingleOperation operation) {
        try {
            dispatcher.dispatch(operation);
        } catch (IOException | IllegalArgumentException e) {
            notifyError(e.getMessage());
        }
    }

    private void notifyConnectionState(boolean connected, String status) {
        for (IMessageHandler handler : messageHandlers) {
            handler.onConnectionStateChanged(connected, status);
        }
    }

    private void notifyError(String error) {
        for (IMessageHandler handler : messageHandlers) {
            handler.onError(error);
        }
    }
}
