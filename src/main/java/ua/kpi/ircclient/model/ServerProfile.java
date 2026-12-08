package ua.kpi.ircclient.model;

import java.time.LocalDateTime;

public class ServerProfile {

    private long id;
    private String host;
    private int port;
    private boolean useTls;
    private String nickname;
    private String username;
    private String realName;
    private LocalDateTime lastConnectedAt;

    public ServerProfile() {
    }

    public ServerProfile(String host, int port, boolean useTls,
                         String nickname, String username, String realName) {
        this.host = host;
        this.port = port;
        this.useTls = useTls;
        this.nickname = nickname;
        this.username = username;
        this.realName = realName;
        this.lastConnectedAt = LocalDateTime.now();
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getHost() {
        return host;
    }

    public void setHost(String host) {
        this.host = host;
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public boolean isUseTls() {
        return useTls;
    }

    public void setUseTls(boolean useTls) {
        this.useTls = useTls;
    }

    public String getNickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getRealName() {
        return realName;
    }

    public void setRealName(String realName) {
        this.realName = realName;
    }

    public LocalDateTime getLastConnectedAt() {
        return lastConnectedAt;
    }

    public void setLastConnectedAt(LocalDateTime lastConnectedAt) {
        this.lastConnectedAt = lastConnectedAt;
    }

    @Override
    public String toString() {
        return nickname + "@" + host + ":" + port + (useTls ? " (TLS)" : "");
    }
}
