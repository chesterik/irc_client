package ua.kpi.ircclient.network;

import static ua.kpi.ircclient.service.IrcClientService.tr;

import ua.kpi.ircclient.protocol.IrcMessageProcessor;
import ua.kpi.ircclient.protocol.NoticeProcessor;
import ua.kpi.ircclient.protocol.NumericReplyProcessor;
import ua.kpi.ircclient.protocol.PrivmsgProcessor;
import ua.kpi.ircclient.service.IrcClientService;

import java.io.IOException;
import java.util.Set;

public class NetworkReaderThread extends Thread {

    private static final Set<String> service_commands = Set.of(
            "NOTICE", "JOIN", "PART", "QUIT", "NICK", "KICK", "MODE", "TOPIC",
            "INVITE", "ERROR", "CAP", "AUTHENTICATE");

    private final IConnection connection;
    private final IrcClientService service;
    private IrcMessageProcessor processor;
    private volatile boolean running = true;

    public NetworkReaderThread(IConnection connection, IrcClientService service) {
        super("irc-network-reader");
        this.connection = connection;
        this.service = service;
        setDaemon(true);
    }

    @Override
    public void run() {
        String reason = tr("сервер закрив з'єднання");
        try {
            String line;
            while (running && (line = connection.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                if (line.startsWith("PING")) {
                    connection.sendLine("PONG" + line.substring(4));
                    continue;
                }
                try {
                    processor = selectProcessor(extractCommand(line));
                    if (processor != null) {
                        processor.process(line);
                    }
                } catch (RuntimeException e) {
                    service.onProcessingError(line, e);
                }
            }
        } catch (IOException e) {
            reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        }
        if (running) {
            service.onConnectionLost(this, reason);
        }
    }

    public void shutdown() {
        running = false;
        interrupt();
    }

    private IrcMessageProcessor selectProcessor(String command) {
        if ("PRIVMSG".equals(command)) {
            return new PrivmsgProcessor(service);
        }
        if (service_commands.contains(command)) {
            return new NoticeProcessor(service);
        }
        if (command.matches("\\d{3}")) {
            return new NumericReplyProcessor(service);
        }
        return null;
    }

    private String extractCommand(String line) {
        String rest = line;
        if (rest.startsWith(":")) {
            int space = rest.indexOf(' ');
            rest = space < 0 ? "" : rest.substring(space + 1);
        }
        int space = rest.indexOf(' ');
        return (space < 0 ? rest : rest.substring(0, space)).toUpperCase();
    }
}
