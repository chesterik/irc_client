package ua.kpi.ircclient.protocol;

import org.junit.jupiter.api.Test;

import ua.kpi.ircclient.operation.SingleOperation;
import ua.kpi.ircclient.service.IrcClientService;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtocolTest {

    private static final class Parser extends IrcMessageProcessor {
        Parser() {
            super(null);
        }

        IrcMessage parseLine(String line) {
            return parse(line);
        }

        @Override
        protected boolean canProcess(IrcMessage message) {
            return false;
        }

        @Override
        protected void fillDetails(IrcMessage message) {
        }
    }

    private final Parser parser = new Parser();

    /** НФВ а.1: 100 000 рядків максимального розміру (512 байт разом із CR-LF). */
    @Test
    void parses100kLinesOf512Bytes() {
        String prefix = ":nick!user@host PRIVMSG #channel :";
        String line = prefix + "x".repeat(510 - prefix.length()); // 510 байт + CR-LF = 512
        assertTimeout(Duration.ofSeconds(2), () -> {
            for (int i = 0; i < 100_000; i++) {
                parser.parseLine(line);
            }
        });
    }

    /** НФВ а.1: довгий текст ділиться на частини до 400 байт UTF-8, щоб рядок не перевищити 512 байт. */
    @Test
    void splitsLongTextIntoPartsOf400Bytes() {
        String text = String.join(" ", Collections.nCopies(200, "повідомлення"));
        List<String> parts = IrcClientService.splitByBytes(text, 400);
        assertTrue(parts.size() > 1);
        parts.forEach(p -> assertTrue(p.getBytes(StandardCharsets.UTF_8).length <= 400));
        assertEquals(text, String.join(" ", parts));
    }

    /** НФВ д.1: розбір префікса, команди, параметрів і кінцевого параметра після «:» та не більше 15 параметрів. */
    @Test
    void parsesPrefixCommandAndUpTo15Params() {
        IrcMessage m = parser.parseLine(":alice!~a@host PRIVMSG #strim :Топік: час 12:30");
        assertEquals("alice", m.getNick());
        assertEquals("PRIVMSG", m.getCommand());
        assertEquals(List.of("#strim", "Топік: час 12:30"), m.getParams());

        StringBuilder line = new StringBuilder("CMD");
        for (int i = 1; i <= 20; i++) {
            line.append(" p").append(i);
        }
        IrcMessage many = parser.parseLine(line.toString());
        assertEquals(15, many.getParams().size(), "не більше 15 параметрів");
        assertEquals("p15 p16 p17 p18 p19 p20", many.getParam(14));
    }

    /** НФВ д.1: формування команд (кінцевий параметр після «:»), а символи CR, LF, NUL у параметрах відхиляються. */
    @Test
    void buildsCommandsAndRejectsLineBreaks() {
        assertEquals("PRIVMSG #strim :привіт усім", new SingleOperation("PRIVMSG", "#strim", "привіт усім").toRawLine());
        assertEquals("JOIN #strim key", new SingleOperation("join", "#strim", "key").toRawLine());
        for (String text : List.of("hi\r\nQUIT :bye", "hi\nJOIN #evil", "hi\u0000")) {
            assertThrows(IllegalArgumentException.class, () -> new SingleOperation("PRIVMSG", "#strim", text));
        }
        assertThrows(IllegalArgumentException.class, () -> new SingleOperation("KICK", "#a b", "nick"));
    }

    /** НФВ д.2: приймаються нікнейми, довші за 9 символів (до 64).*/
    @Test
    void acceptsNicknamesLongerThan9Characters() {
        for (String nick : List.of("tester_ia42", "Very_Long_Nickname_123", "[bot]", "n".repeat(64))) {
            assertTrue(IrcClientService.isValidNickname(nick), nick);
        }
        for (String nick : List.of("", "1nick", "-nick", "nick name", "нік", "n".repeat(65))) {
            assertFalse(IrcClientService.isValidNickname(nick), nick);
        }
    }

    /** НФВ д.3: канали з префіксами # & + !, до 50 символів, без пробілів і ком. */
    @Test
    void validatesChannelNames() {
        for (String channel : List.of("#strim", "&local", "+modeless", "!12345safe", "#" + "c".repeat(49))) {
            assertTrue(IrcClientService.isValidChannelName(channel), channel);
        }
        for (String channel : List.of("#", "strim", "#two words", "#a,#b", "#bell\u0007", "#" + "c".repeat(50))) {
            assertFalse(IrcClientService.isValidChannelName(channel), channel);
        }
    }
}
