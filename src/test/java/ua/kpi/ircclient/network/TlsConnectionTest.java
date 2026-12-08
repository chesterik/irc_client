package ua.kpi.ircclient.network;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ua.kpi.ircclient.FakeIrcServer;

import ua.kpi.ircclient.repository.ProfileStore;
import ua.kpi.ircclient.service.IrcClientBuilder;
import ua.kpi.ircclient.service.IrcClientService;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TlsConnectionTest {

    private static final Duration WAIT = Duration.ofSeconds(5);

    @TempDir
    static Path dir;
    private FakeIrcServer server;
    private IrcClientService service;

    @BeforeAll
    static void createCertificates() throws Exception {
        IrcClientService.setLanguage(IrcClientService.language_uk);
        for (String name : List.of("trusted", "unknown")) {
            keytool("-genkeypair", "-alias", "s", "-keyalg", "RSA", "-dname", "CN=localhost", "-ext", "SAN=dns:localhost",
                    "-storetype", "PKCS12", "-keystore", dir.resolve(name + ".p12").toString(), "-storepass", "changeit");
        }
        keytool("-exportcert", "-alias", "s", "-keystore", dir.resolve("trusted.p12").toString(),
                "-storepass", "changeit", "-file", dir.resolve("trusted.cer").toString());
        keytool("-importcert", "-noprompt", "-alias", "s", "-file", dir.resolve("trusted.cer").toString(),
                "-storetype", "PKCS12", "-keystore", dir.resolve("truststore.p12").toString(), "-storepass", "changeit");
        System.setProperty("javax.net.ssl.trustStore", dir.resolve("truststore.p12").toString());
        System.setProperty("javax.net.ssl.trustStorePassword", "changeit");
        System.setProperty("javax.net.ssl.trustStoreType", "PKCS12");
    }

    private static void keytool(String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "keytool").toString()));
        command.addAll(List.of(args));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), "keytool: " + output);
    }

    private void startTlsServer(String keyStoreName) throws Exception {
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(dir.resolve(keyStoreName))) {
            keyStore.load(in, "changeit".toCharArray());
        }
        KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(keyStore, "changeit".toCharArray());
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(keys.getKeyManagers(), null, null);
        server = new FakeIrcServer(tls.getServerSocketFactory().createServerSocket(0, 50, InetAddress.getLoopbackAddress()));
    }

    private void connect(String host) throws IOException {
        service = new IrcClientBuilder().host(host).port(server.port()).useTls(true).nickname("tlstester").build();
        service.connect();
    }

    @AfterEach
    void tearDown() throws Exception {
        long profileId = service.getProfileId();
        service.disconnect(null);
        service.close();
        if (profileId > 0) {
            try (ProfileStore store = new ProfileStore()) {
                store.delete(profileId);
            }
        }
        server.close();
    }

    /** НФВ в.2: сертифікат виданий на ім'я сервера, а з'єднання встановлюється; реєстрація проходить через TLS. */
    @Test
    void connectsToServerWithTrustedCertificate() throws Exception {
        startTlsServer("trusted.p12");
        connect("localhost");
        FakeIrcServer.Client client = server.accept(WAIT);
        client.expect("NICK tlstester");
        client.send(":localhost 001 tlstester :Welcome over TLS");
        FakeIrcServer.await(service::isRegistered, WAIT, "реєстрація через TLS не завершилася");
    }

    /** НФВ в.2: ім'я в сертифікаті не збігається з адресою сервера; з'єднання відхиляється. */
    @Test
    void rejectsCertificateIssuedForAnotherHost() throws Exception {
        startTlsServer("trusted.p12");
        IOException error = assertThrows(IOException.class, () -> connect("127.0.0.1"));
        assertTrue(error.getMessage().contains("Сертифікат сервера"), error.getMessage());
    }

    /** НФВ в.2: сертифікат виданий невідомим центром сертифікації; з'єднання відхиляється. */
    @Test
    void rejectsCertificateFromUnknownAuthority() throws Exception {
        startTlsServer("unknown.p12");
        IOException error = assertThrows(IOException.class, () -> connect("localhost"));
        assertTrue(error.getMessage().contains("Сертифікат сервера"), error.getMessage());
    }

    /** НФВ в.2: якщо сервер не підтримує TLS, з'єднання переривається. */
    @Test
    void doesNotFallBackToPlaintextWhenServerHasNoTls() throws Exception {
        server = new FakeIrcServer();
        CompletableFuture<FakeIrcServer.Client> answer = CompletableFuture.supplyAsync(() -> {
            try {
                FakeIrcServer.Client client = server.accept(WAIT);
                client.send("NOTICE * :*** Looking up your hostname...");
                return client;
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        });

        IOException error = assertThrows(IOException.class, () -> connect("localhost"));
        FakeIrcServer.Client plain = answer.get(1, TimeUnit.SECONDS);
        assertTrue(error.getMessage().contains("TLS"), error.getMessage());
        assertTrue(plain.lines.stream().noneMatch(l -> l.contains("NICK")), "нікнейм передано відкритим текстом");
    }
}
