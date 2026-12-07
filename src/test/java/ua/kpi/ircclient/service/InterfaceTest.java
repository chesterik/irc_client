package ua.kpi.ircclient.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import ua.kpi.ircclient.data.DatabaseContext;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InterfaceTest {

    private static final Path BASE = Path.of(System.getProperty("project.basedir", System.getProperty("user.dir")));
    private static final String SETTING_KEY = "test.language";

    @AfterEach
    void restore() throws Exception {
        IrcClientService.setLanguage(IrcClientService.language_uk);
        try (DatabaseContext db = new DatabaseContext();
             PreparedStatement ps = db.getConnection().prepareStatement("DELETE FROM settings WHERE setting_key = ?")) {
            ps.setString(1, SETTING_KEY);
            ps.executeUpdate();
        }
    }

    /**
     * НФВ г.1: перевірка форми де лежать поля адреси, порту, TLS, нікнейму й список профілів.
     */
    @Test
    void connectionFormHasDefaultValues() throws IOException {
        String fxml = Files.readString(BASE.resolve("src/main/resources/ua/kpi/ircclient/ui/main-view.fxml"));
        assertTrue(element(fxml, "hostField").contains("text=\"irc.libera.chat\""));
        assertTrue(element(fxml, "portField").contains("text=\"6697\""));
        assertTrue(element(fxml, "tlsCheckBox").contains("selected=\"true\""));
        for (String field : new String[]{"nickField", "passwordField", "profileCombo"}) {
            element(fxml, field);
        }
    }

    /**
     * НФВ г.1: некоректні адреса, порт або нікнейм не дозволяють почати підключення.
     */
    @Test
    void rejectsInvalidHostPortAndNickname() {
        String[][] bad = {{"", "6697", "me"}, {"irc libera chat", "6697", "me"}, {"irc.libera.chat", "0", "me"},
                {"irc.libera.chat", "65536", "me"}, {"irc.libera.chat", "6697", ""}, {"irc.libera.chat", "6697", "9lives"}};
        for (String[] input : bad) {
            assertThrows(IllegalStateException.class, () -> new IrcClientBuilder()
                    .host(input[0]).port(Integer.parseInt(input[1])).nickname(input[2]).build(), String.join(" ", input));
        }
        IrcClientService service = new IrcClientBuilder().host(" irc.libera.chat ").port(6697).nickname("tester_ia42").build();
        assertEquals("irc.libera.chat", service.getHost());
        service.close();
    }

    /**
     * НФВ г.2: мова перемикається без перезапуску, команда /lang приймає, вибір зберігається в базі.
     */
    @Test
    void switchesLanguageWithoutRestartAndSavesIt() {
        IrcClientService.setLanguage("en");
        String english = IrcClientService.tr("Нікнейм «{0}» вже зайнятий", "tester");
        assertTrue(english.contains("tester") && !hasCyrillic(english), english);
        IrcClientService.setLanguage("uk");
        assertEquals("Нікнейм «tester» вже зайнятий", IrcClientService.tr("Нікнейм «{0}» вже зайнятий", "tester"));

        assertEquals("uk", IrcClientService.normalizeLanguage("UA"));
        assertEquals("en", IrcClientService.normalizeLanguage(" English "));
        assertNull(IrcClientService.normalizeLanguage("de"));

        assertTrue(IrcClientService.saveSetting(SETTING_KEY, "en"));
        assertEquals("en", IrcClientService.loadSetting(SETTING_KEY, "uk"));
    }

    private static String element(String fxml, String id) {
        Matcher m = Pattern.compile("<\\w+[^>]*fx:id=\"" + id + "\"[^>]*>").matcher(fxml);
        assertTrue(m.find(), "у формі немає поля " + id);
        return m.group();
    }

    private static boolean hasCyrillic(String text) {
        return text.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.CYRILLIC);
    }
}