package ua.kpi.ircclient.operation;

import static ua.kpi.ircclient.service.IrcClientService.tr;

import ua.kpi.ircclient.network.IConnection;

import java.io.IOException;

public class SingleOperation {

    private final String command;
    private final String[] params;

    public SingleOperation(String command, String... params) {
        if (command == null || !command.matches("[A-Za-z]+|\\d{3}")) {
            throw new IllegalArgumentException(tr("Некоректна команда протоколу: {0}", command));
        }
        for (int i = 0; i < params.length; i++) {
            validateParam(params[i], i == params.length - 1);
        }
        this.command = command.toUpperCase();
        this.params = params;
    }

    private static void validateParam(String param, boolean last) {
        if (param == null) {
            throw new IllegalArgumentException(tr("Параметр команди не може бути порожнім"));
        }
        if (param.indexOf('\r') >= 0 || param.indexOf('\n') >= 0 || param.indexOf('\0') >= 0) {
            throw new IllegalArgumentException(tr("Параметр містить заборонені символи переведення рядка"));
        }
        if (!last && (param.isEmpty() || param.contains(" ") || param.startsWith(":"))) {
            throw new IllegalArgumentException(tr("Некоректний параметр «{0}»: пробіли допустимі лише в тексті", param));
        }
    }

    public String toRawLine() {
        StringBuilder line = new StringBuilder(command);
        for (int i = 0; i < params.length; i++) {
            String param = params[i];
            boolean last = i == params.length - 1;
            line.append(' ');
            if (last && (param.isEmpty() || param.contains(" ") || param.startsWith(":"))) {
                line.append(':');
            }
            line.append(param);
        }
        return line.toString();
    }

    public void execute(IConnection connection) throws IOException {
        connection.sendLine(toRawLine());
    }

    @Override
    public String toString() {
        return toRawLine();
    }
}
