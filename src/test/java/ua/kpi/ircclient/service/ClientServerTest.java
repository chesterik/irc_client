package ua.kpi.ircclient.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ua.kpi.ircclient.FakeIrcServer;

import ua.kpi.ircclient.model.Message;
import ua.kpi.ircclient.model.ServerProfile;
import ua.kpi.ircclient.repository.MessageHistoryStore;
import ua.kpi.ircclient.repository.ProfileStore;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.kpi.ircclient.FakeIrcServer.await;

class ClientServerTest {

    private static final Duration WAIT = Duration.ofSeconds(5);

    private FakeIrcServer server;
    private IrcClientService service;
    private final FakeIrcServer.Ui ui = new FakeIrcServer.Ui();
    private final String nick = "tester" + ThreadLocalRandom.current().nextInt(100_000);

    @BeforeEach
    void setUp() throws Exception {
        IrcClientService.setLanguage(IrcClientService.language_uk);
        server = new FakeIrcServer();
    }

    @AfterEach
    void tearDown() throws Exception {
        long profileId = service.getProfileId();
        service.disconnect(null);
        service.close();
        try (ProfileStore store = new ProfileStore()) {
            store.delete(profileId);
        }
        server.close();
    }

    private FakeIrcServer.Client connect(String password) throws Exception {
        service = new IrcClientBuilder().host("127.0.0.1").port(server.port()).useTls(false)
                .nickname(nick).password(password).build();
        service.addMessageHandler(ui);
        service.connect();
        FakeIrcServer.Client client = server.accept(WAIT);
        if (password != null) {
            client.expect("CAP REQ");
            client.send("CAP * ACK :sasl");
            client.expect("AUTHENTICATE PLAIN");
            client.send("AUTHENTICATE +");
            client.expect("AUTHENTICATE ");
            client.send(":srv 903 " + nick + " :SASL authentication successful");
        }
        register(client);
        return client;
    }

    private void register(FakeIrcServer.Client client) throws Exception {
        client.send(":srv 001 " + nick + " :Welcome");
        await(service::isRegistered, WAIT, "реєстрацію не завершено");
    }

    private void join(FakeIrcServer.Client client, String channel, String key) throws Exception {
        service.joinChannel(channel, key);
        client.expect("JOIN " + channel);
        client.send(":" + nick + "!u@h JOIN " + channel);
    }

    /** НФВ а.1, а.2: 20 000 повідомлень по 400 байт; сокет читає окремий потік. */
    @Test
    void handles20000MessagesInSeparateThread() throws Exception {
        FakeIrcServer.Client client = connect(null);
        assertTrue(Thread.getAllStackTraces().keySet().stream().anyMatch(t -> t.getName().equals("irc-network-reader")),
                "читання сокета виконується в окремому потоці");

        long start = System.nanoTime();
        for (int i = 0; i < 20_000; i++) {
            client.send(":srv NOTICE " + nick + " :" + i + " " + "x".repeat(400));
        }
        await(() -> ui.messages.size() >= 20_000, WAIT, "оброблено лише " + ui.messages.size());
        System.out.println("НФВ а.1: 20 000 повідомлень за " + (System.nanoTime() - start) / 1_000_000 + " мс");
    }

    /** НФВ б.1: два канали й приватний діалог в одному з'єднанні, історія кожного зберігається окремо. */
    @Test
    void worksWithSeveralChannelsOverOneConnection() throws Exception {
        FakeIrcServer.Client client = connect(null);
        join(client, "#one", null);
        join(client, "#two", null);
        client.send(":alice!a@h PRIVMSG #one :у першому");
        client.send(":bob!b@h PRIVMSG #two :у другому");
        client.send(":carol!c@h PRIVMSG " + nick + " :приватне");
        await(() -> ui.messages.stream().filter(m -> "PRIVMSG".equals(m.getCommand())).count() == 3, WAIT, "не всі повідомлення");
        assertNull(server.poll(Duration.ZERO), "використовується одне з'єднання");

        LocalDateTime later = LocalDateTime.now().plusMinutes(1);
        try (MessageHistoryStore history = new MessageHistoryStore()) {
            long id = service.getProfileId();
            assertEquals("у першому", history.findByTarget(id, "#one", later, 200).get(0).getText());
            assertEquals("у другому", history.findByTarget(id, "#two", later, 200).get(0).getText());
            assertEquals("приватне", history.findByTarget(id, "carol", later, 200).get(0).getText());
        }
    }

    /** НФВ в.1: на PING сервера клієнт відповідає PONG. */
    @Test
    void answersPingWithPong() throws Exception {
        FakeIrcServer.Client client = connect(null);
        client.send("PING :srv");
        assertEquals("PONG :srv", client.expect("PONG"));

        client.send(":" + nick + "!u@h JOIN"); // JOIN без назви каналу
        client.send(":alice!a@h PRIVMSG " + nick + " :після помилки");
        await(() -> ui.messages.stream().anyMatch(m -> "після помилки".equals(m.getText())), WAIT, "прийом зупинився");
    }

    /** НФВ в.3: профіль та історія зберігаються між сеансами, завантажуються останні 200 повідомлень. */
    @Test
    void loadsLast200MessagesFromPreviousSession() throws Exception {
        ServerProfile profile = new ServerProfile("127.0.0.1", server.port(), false, nick, nick, nick);
        try (ProfileStore profiles = new ProfileStore(); MessageHistoryStore history = new MessageHistoryStore()) {
            profiles.save(profile);
            for (int i = 1; i <= 250; i++) {
                history.save(new Message(profile.getId(), "#hist", "alice", "старе " + i, "PRIVMSG",
                        LocalDateTime.now().minusHours(1).plusSeconds(i), true));
            }
        }
        connect(null);

        assertEquals(profile.getId(), service.getProfileId(), "той самий профіль");
        List<Message> loaded = service.getHistory("#hist");
        assertEquals(200, loaded.size());
        assertEquals("старе 51", loaded.get(0).getText());
        assertEquals("старе 250", loaded.get(199).getText());
    }

    /** НФВ в.3: пароль облікового запису (SASL) і пароль каналу не записуються у файл бази. */
    @Test
    void doesNotStorePasswordsInDatabase() throws Exception {
        String password = "Pass-" + nick;
        String channelKey = "Key-" + nick;
        FakeIrcServer.Client client = connect(password);
        join(client, "#secret", channelKey);
        client.send(":srv 324 " + nick + " #secret +ntk " + channelKey);
        await(() -> ui.messages.stream().anyMatch(m -> "324".equals(m.getCommand())), WAIT, "немає 324");
        service.close(); // дані записано у файл бази

        String database = Files.readString(Path.of("irc_client.db"), StandardCharsets.ISO_8859_1);
        assertTrue(database.contains(nick) && database.contains("+ntk"), "профіль і режими каналу збережено");
        assertFalse(database.contains(password), "пароль облікового запису є в базі");
        assertFalse(database.contains(channelKey), "пароль каналу є в базі");
    }

    /** НФВ е.1: якщо сервер недоступний - 5 спроб з інтервалами 5, 10, 15, 20, 25 с, після останньої - повідомлення, що з'єднання не відновлено. */
    @Test
    void retries5TimesWithIntervals5To25Seconds() throws Exception {
        FakeIrcServer.Client client = connect(null);
        server.close();
        client.close();

        ui.awaitState("через 5 с (спроба 1 з 5)", WAIT);
        for (int attempt = 2; attempt <= 6; attempt++) {
            int interval = 5 * (attempt - 1);
            String state = attempt <= 5
                    ? "через " + 5 * attempt + " с (спроба " + attempt + " з 5)"
                    : "Не вдалося відновити з'єднання";
            long start = System.nanoTime();
            ui.awaitState(state, Duration.ofSeconds(interval + 5));
            long waited = (System.nanoTime() - start) / 1_000_000;
            assertTrue(waited >= interval * 1000L - 500, "спроба " + (attempt - 1) + " через " + waited + " мс");
        }
        assertFalse(service.isConnected());
    }

    /** НФВ е.1: відключення самим користувачем; перепідключення не виконується. */
    @Test
    void doesNotReconnectAfterUserDisconnect() throws Exception {
        FakeIrcServer.Client client = connect(null);
        service.disconnect("bye");
        client.expect("QUIT");

        assertNull(server.poll(Duration.ofSeconds(6)), "клієнт підключився повторно");
        assertTrue(ui.states.stream().noneMatch(s -> s.contains("спроба")));
    }
}
