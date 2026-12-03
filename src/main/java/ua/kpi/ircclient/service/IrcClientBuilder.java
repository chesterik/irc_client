package ua.kpi.ircclient.service;

import static ua.kpi.ircclient.service.IrcClientService.tr;

import ua.kpi.ircclient.network.channel.IConnectionProvider;
import ua.kpi.ircclient.network.channel.PlainConnectionProvider;
import ua.kpi.ircclient.network.channel.TlsConnectionProvider;

public class IrcClientBuilder {

    private String host;
    private int port = 6697;
    private boolean useTls = true;
    private String nickname;
    private String username;
    private String realName;
    private String password;

    public IrcClientBuilder host(String host) {
        this.host = host;
        return this;
    }

    public IrcClientBuilder port(int port) {
        this.port = port;
        return this;
    }

    public IrcClientBuilder useTls(boolean useTls) {
        this.useTls = useTls;
        return this;
    }

    public IrcClientBuilder nickname(String nickname) {
        this.nickname = nickname;
        return this;
    }

    public IrcClientBuilder username(String username) {
        this.username = username;
        return this;
    }

    public IrcClientBuilder realName(String realName) {
        this.realName = realName;
        return this;
    }

    public IrcClientBuilder password(String password) {
        this.password = password;
        return this;
    }

    public IrcClientService build() {
        String trimmedHost = host == null ? "" : host.trim();
        if (trimmedHost.isEmpty()) {
            throw new IllegalStateException(tr("Не вказано адресу сервера"));
        }
        if (trimmedHost.contains(" ")) {
            throw new IllegalStateException(tr("Адреса сервера не може містити пробіли"));
        }
        if (port < 1 || port > 65535) {
            throw new IllegalStateException(tr("Порт має бути числом від 1 до 65535"));
        }
        String nick = nickname == null ? "" : nickname.trim();
        if (nick.isEmpty()) {
            throw new IllegalStateException(tr("Не вказано нікнейм"));
        }
        if (!IrcClientService.isValidNickname(nick)) {
            throw new IllegalStateException(tr("Некоректний нікнейм «{0}»: дозволені латинські літери, цифри та "
                    + "символи - _ [ ] { } \\ ` ^ |, перший символ не цифра і не дефіс", nick));
        }
        String user = (username == null || username.isBlank()) ? nick : username.trim();
        if (!user.matches("[^\\s@]+")) {
            throw new IllegalStateException(tr("Ім'я користувача не може містити пробіли та символ @"));
        }
        String real = (realName == null || realName.isBlank()) ? nick : realName.trim();
        String secret = (password == null || password.isEmpty()) ? null : password;

        IConnectionProvider provider = useTls ? new TlsConnectionProvider() : new PlainConnectionProvider();

        return new IrcClientService(trimmedHost, port, useTls, provider, nick, user, real, secret);
    }
}
