package ua.kpi.ircclient.ui.controller;

import static ua.kpi.ircclient.service.IrcClientService.tr;
import static ua.kpi.ircclient.ui.controller.MainController.SYS_ERROR;

import ua.kpi.ircclient.data.ServerProfile;
import ua.kpi.ircclient.service.IrcClientBuilder;
import ua.kpi.ircclient.service.IrcClientService;

import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.util.StringConverter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

final class ConnectionPanel {

    private final MainController ui;
    private final StackPane overlay;
    private final ComboBox<ServerProfile> profileCombo;
    private final TextField hostField;
    private final TextField portField;
    private final CheckBox tlsCheckBox;
    private final TextField nickField;
    private final TextField usernameField;
    private final TextField realNameField;
    private final PasswordField passwordField;
    private final Label errorLabel;
    private final Button connectButton;
    private final Region statusDot;
    private final Label statusLabel;
    private final MenuItem disconnectMenuItem;
    private boolean connecting;

    ConnectionPanel(MainController ui, StackPane overlay, ComboBox<ServerProfile> profileCombo,
                    TextField hostField, TextField portField, CheckBox tlsCheckBox, TextField nickField,
                    TextField usernameField, TextField realNameField, PasswordField passwordField,
                    Label errorLabel, Button connectButton, Button deleteProfileButton,
                    Region statusDot, Label statusLabel, MenuItem disconnectMenuItem) {
        this.ui = ui;
        this.overlay = overlay;
        this.profileCombo = profileCombo;
        this.hostField = hostField;
        this.portField = portField;
        this.tlsCheckBox = tlsCheckBox;
        this.nickField = nickField;
        this.usernameField = usernameField;
        this.realNameField = realNameField;
        this.passwordField = passwordField;
        this.errorLabel = errorLabel;
        this.connectButton = connectButton;
        this.statusDot = statusDot;
        this.statusLabel = statusLabel;
        this.disconnectMenuItem = disconnectMenuItem;

        profileCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(ServerProfile profile) {
                return profile == null ? "" : profile.toString();
            }

            @Override
            public ServerProfile fromString(String text) {
                return null;
            }
        });
        profileCombo.valueProperty().addListener((obs, old, profile) -> {
            fillForm(profile);
            deleteProfileButton.setDisable(profile == null);
        });
        // стандартні порти: 6697 - з TLS, 6667 - без шифрування
        tlsCheckBox.selectedProperty().addListener((obs, old, tls) -> {
            String port = portField.getText().trim();
            if (tls && "6667".equals(port)) {
                portField.setText("6697");
            } else if (!tls && "6697".equals(port)) {
                portField.setText("6667");
            }
        });
        for (TextField field : List.of(hostField, portField, nickField, usernameField, realNameField, passwordField)) {
            field.setOnAction(e -> connect());
        }
    }

    void show() {
        profileCombo.getItems().setAll(IrcClientService.loadSavedProfiles());
        if (nickField.getText().isBlank() && !profileCombo.getItems().isEmpty()) {
            fillForm(profileCombo.getItems().get(0));
        }
        hideError();
        overlay.setVisible(true);
        Platform.runLater(() -> (nickField.getText().isBlank() ? nickField : hostField).requestFocus());
    }

    void hide() {
        overlay.setVisible(false);
    }

    boolean isVisible() {
        return overlay.isVisible();
    }

    void deleteSelectedProfile() {
        ServerProfile profile = profileCombo.getValue();
        if (profile == null) {
            return;
        }
        IrcClientService service = ui.getService();
        if (service != null && service.isConnected() && service.getProfileId() == profile.getId()) {
            showError(tr("Профіль {0} використовується поточним підключенням. Спочатку відключіться від "
                    + "сервера", profile));
            return;
        }
        if (!ui.getSettings().confirm(tr("Видалення профілю"), tr("Видалити профіль {0}?\nРазом з ним буде "
                + "видалено збережені канали та історію повідомлень цього профілю. Цю дію не можна скасувати.", profile))) {
            return;
        }
        try {
            IrcClientService.deleteSavedProfile(profile);
        } catch (IllegalStateException e) {
            showError(e.getMessage());
            return;
        }
        hideError();
        profileCombo.getItems().setAll(IrcClientService.loadSavedProfiles());
        profileCombo.setValue(null);
        statusLabel.setText(tr("Профіль {0} видалено", profile));
    }

    private void fillForm(ServerProfile profile) {
        if (profile == null) {
            return;
        }
        hostField.setText(profile.getHost());
        tlsCheckBox.setSelected(profile.isUseTls());
        portField.setText(String.valueOf(profile.getPort()));
        nickField.setText(profile.getNickname());
        usernameField.setText(profile.getUsername().equals(profile.getNickname()) ? "" : profile.getUsername());
        String realName = profile.getRealName();
        realNameField.setText(realName == null || realName.equals(profile.getNickname()) ? "" : realName);
    }

    void connectTo(String host, boolean tls, String port, String currentNick) {
        hostField.setText(host);
        tlsCheckBox.setSelected(tls);
        portField.setText(port);
        if (nickField.getText().isBlank()) {
            nickField.setText(currentNick);
        }
        connect();
    }

    void setNick(String nick) {
        nickField.setText(nick);
    }

    void connect() {
        if (connecting) {
            return;
        }
        hideError();
        for (TextField field : List.of(hostField, portField, nickField, usernameField)) {
            field.getStyleClass().remove("field-error");
        }

        String host = hostField.getText().trim();
        String nick = nickField.getText().trim();
        String user = usernameField.getText().trim();
        List<String> errors = new ArrayList<>();
        if (host.isEmpty() || host.contains(" ")) {
            errors.add(tr("Вкажіть адресу сервера без пробілів, наприклад irc.libera.chat"));
            markError(hostField);
        }
        int port = parsePort(portField.getText());
        if (port < 0) {
            errors.add(tr("Порт має бути числом від 1 до 65535 (зазвичай 6697 для TLS або 6667 без шифрування)"));
            markError(portField);
        }
        if (!IrcClientService.isValidNickname(nick)) {
            errors.add(nick.isEmpty()
                    ? tr("Вкажіть нікнейм")
                    : tr("Нікнейм може містити латинські літери, цифри та - _ [ ] { } \\ ` ^ |, і не може починатися "
                    + "з цифри чи дефіса"));
            markError(nickField);
        }
        if (!user.isEmpty() && !user.matches("[^\\s@]+")) {
            errors.add(tr("Ім'я користувача не може містити пробіли та символ @"));
            markError(usernameField);
        }
        if (!errors.isEmpty()) {
            showError(String.join("\n", errors));
            return;
        }
        IrcClientService current = ui.getService();
        if (current != null && current.isConnected() && !ui.getSettings().confirm(tr("Нове підключення"),
                tr("Відключитися від {0} і підключитися до {1}?", current.getHost(), host))) {
            return;
        }

        ui.showCommandHint("/server " + host + " " + (tlsCheckBox.isSelected() ? "+" : "") + port,
                "NICK " + nick + ", USER " + (user.isEmpty() ? nick : user) + " 0 * :"
                        + (realNameField.getText().isBlank() ? nick : realNameField.getText().trim()));

        IrcClientService next;
        try {
            next = new IrcClientBuilder()
                    .host(host)
                    .port(port)
                    .useTls(tlsCheckBox.isSelected())
                    .nickname(nick)
                    .username(user)
                    .realName(realNameField.getText())
                    .password(passwordField.getText())
                    .build();
        } catch (IllegalStateException e) {
            showError(e.getMessage());
            return;
        }
        IrcClientService previous = ui.startSession(next, host, nick);

        connecting = true;
        connectButton.setDisable(true);
        connectButton.setText(tr("Підключення..."));
        ui.updateConnectionUi(false, tr("Підключення до {0}:{1}...", host, port));

        MainController.runInBackground("irc-connect", () -> {
            if (previous != null) {
                previous.disconnect(null);
                previous.close();
            }
            try {
                next.connect();
                Platform.runLater(() -> {
                    finishConnecting();
                    overlay.setVisible(false);
                    passwordField.clear();
                    ui.focusInput();
                });
            } catch (IOException | RuntimeException e) {
                String message = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                Platform.runLater(() -> {
                    finishConnecting();
                    if (ui.getService() == next) {
                        ui.systemLine(ui.getServerBuffer(), SYS_ERROR, message);
                        ui.updateConnectionUi(false, tr("Не підключено"));
                        showError(message);
                        overlay.setVisible(true);
                    }
                });
            }
        });
    }

    private void finishConnecting() {
        connecting = false;
        connectButton.setDisable(false);
        connectButton.setText(tr("Підключитися"));
    }

    void showState(boolean connected, boolean registered, String status) {
        statusLabel.setText(status);
        statusDot.getStyleClass().removeAll("online", "connecting", "offline");
        statusDot.getStyleClass().add(registered ? "online" : connected || connecting ? "connecting" : "offline");
        disconnectMenuItem.setDisable(!connected);
    }

    void refreshTexts() {
        IrcClientService service = ui.getService();
        if (service != null && service.isRegistered()) {
            statusLabel.setText(tr("Підключено до {0} як {1}", service.getHost(), service.getNickname()));
        } else if (service != null && service.isConnected()) {
            statusLabel.setText(tr("Реєстрація на сервері {0}...", service.getHost()));
        } else {
            statusLabel.setText(connecting ? tr("Підключення...") : tr("Не підключено"));
        }
        connectButton.setText(connecting ? tr("Підключення...") : tr("Підключитися"));
    }

    void showError(String message) {
        errorLabel.setText(message);
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
    }

    private void hideError() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
    }

    private static void markError(TextField field) {
        if (!field.getStyleClass().contains("field-error")) {
            field.getStyleClass().add("field-error");
        }
    }

    static int parsePort(String text) {
        try {
            int port = Integer.parseInt(text.trim());
            return port >= 1 && port <= 65535 ? port : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
