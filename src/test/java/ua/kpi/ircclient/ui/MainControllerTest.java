package ua.kpi.ircclient.ui;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import org.junit.jupiter.api.Test;

import ua.kpi.ircclient.data.Message;
import ua.kpi.ircclient.ui.controller.MainController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MainControllerTest {

    /** НФВ а.2: підключення виконується в окремому потоці й не блокує потік інтерфейсу; */
    @Test
    void connectsInBackgroundThread() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        AtomicReference<Thread> worker = new AtomicReference<>();
        long start = System.nanoTime();
        MainController.runInBackground("irc-connect", () -> {
            worker.set(Thread.currentThread());
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
            }
        });
        assertTrue(System.nanoTime() - start < 200_000_000L);
        while (worker.get() == null) {
            Thread.onSpinWait();
        }
        assertNotSame(Thread.currentThread(), worker.get());
        assertTrue(worker.get().isDaemon());
        release.countDown();

        Path base = Path.of(System.getProperty("project.basedir", System.getProperty("user.dir")));
        String panel = Files.readString(base.resolve("src/main/java/ua/kpi/ircclient/ui/controller/ConnectionPanel.java"));
        assertTrue(panel.contains("runInBackground(\"irc-connect\""), "форма підключення використовує фоновий потік");
    }

    /** НФВ б.1: після 1500 повідомлень у вкладці лишаються останні 1000. */
    @Test
    void keepsOnlyLast1000LinesInTab() {
        ObservableList<Message> lines = FXCollections.observableArrayList();
        for (int i = 1; i <= 1500; i++) {
            MainController.addLine(lines, new Message(1, "#strim", "alice", "рядок " + i, "PRIVMSG", LocalDateTime.now(), true));
        }
        assertEquals(1000, lines.size());
        assertEquals("рядок 501", lines.get(0).getText());
        assertEquals("рядок 1500", lines.get(999).getText());
    }
}
