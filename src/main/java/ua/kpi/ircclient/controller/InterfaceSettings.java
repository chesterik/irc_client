package ua.kpi.ircclient.controller;

import static ua.kpi.ircclient.service.IrcClientService.tr;
import ua.kpi.ircclient.service.IrcClientService;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Control;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.PasswordField;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


final class InterfaceSettings {

    static final String THEME_LIGHT = "light";
    static final String THEME_DARK = "dark";

    private static final String LANGUAGE_SETTING = "language";
    private static final String THEME_SETTING = "theme";

    private final MainController ui;
    private final BorderPane rootPane;
    private final MenuBar menuBar;
    private final VBox membersPane;
    private final RadioMenuItem langUkItem;
    private final RadioMenuItem langEnItem;
    private final Button languageButton;
    private final RadioMenuItem themeLightItem;
    private final RadioMenuItem themeDarkItem;

    private final Set<Object> dynamicTexts = Collections.newSetFromMap(new IdentityHashMap<>());
    private String theme = THEME_LIGHT;

    InterfaceSettings(MainController ui, BorderPane rootPane, MenuBar menuBar, VBox membersPane,
                      RadioMenuItem langUkItem, RadioMenuItem langEnItem, Button languageButton,
                      RadioMenuItem themeLightItem, RadioMenuItem themeDarkItem) {
        this.ui = ui;
        this.rootPane = rootPane;
        this.menuBar = menuBar;
        this.membersPane = membersPane;
        this.langUkItem = langUkItem;
        this.langEnItem = langEnItem;
        this.languageButton = languageButton;
        this.themeLightItem = themeLightItem;
        this.themeDarkItem = themeDarkItem;
        installTextMenu(rootPane);
    }

    void loadSavedLanguage() {
        IrcClientService.setLanguage(IrcClientService.loadSetting(LANGUAGE_SETTING, IrcClientService.language_uk));
    }

    void markDynamic(Object... elements) {
        Collections.addAll(dynamicTexts, elements);
    }

    static String languageName(String code) {
        return IrcClientService.language_en.equals(code) ? "English" : "Українська";
    }

    void applyLanguage(String code, boolean save) {
        IrcClientService.setLanguage(code);
        ui.clearCommandHint();
        translateInterface();
        ui.refreshDynamicTexts();
        boolean english = IrcClientService.language_en.equals(IrcClientService.getLanguage());
        (english ? langEnItem : langUkItem).setSelected(true);
        // на кнопці підписана мова, на яку вона перемикає
        languageButton.setText(english ? languageName(IrcClientService.language_uk)
                : languageName(IrcClientService.language_en));
        if (save && !IrcClientService.saveSetting(LANGUAGE_SETTING, IrcClientService.getLanguage())) {
            ui.errorLine(tr("Не вдалося зберегти мову в базі даних"));
        }
    }

    private void translateInterface() {
        menuBar.getMenus().forEach(this::translateMenu);
        translateTree(rootPane.getCenter());
        translateTree(rootPane.getBottom());
        translateTree(membersPane);
    }

    private void translateTree(Node node) {
        if (node == null) {
            return;
        }
        translateNode(node);
        if (node instanceof SplitPane split) {
            split.getItems().forEach(this::translateTree);
        } else if (node instanceof Parent parent && !(node instanceof Control)) {
            parent.getChildrenUnmodifiable().forEach(this::translateTree);
        }
    }

    private void translateNode(Node node) {
        if (dynamicTexts.contains(node)) {
            return;
        }
        if (node instanceof Labeled labeled) {
            String original = originalText(node.getProperties(), "i18n.text", labeled.getText());
            if (original != null && !original.isEmpty()) {
                labeled.setText(tr(original));
            }
        } else if (node instanceof TextInputControl input) {
            String original = originalText(node.getProperties(), "i18n.prompt", input.getPromptText());
            if (original != null && !original.isEmpty()) {
                input.setPromptText(tr(original));
            }
        } else if (node instanceof ComboBox<?> combo) {
            String original = originalText(node.getProperties(), "i18n.prompt", combo.getPromptText());
            if (original != null && !original.isEmpty()) {
                combo.setPromptText(tr(original));
            }
        }
    }

    private void translateMenu(MenuItem item) {
        if (!dynamicTexts.contains(item)) {
            String original = originalText(item.getProperties(), "i18n.text", item.getText());
            if (original != null && !original.isEmpty()) {
                item.setText(tr(original));
            }
        }
        if (item instanceof Menu menu) {
            menu.getItems().forEach(this::translateMenu);
        }
    }

    static String originalText(Map<Object, Object> properties, String key, String current) {
        Object stored = properties.get(key);
        if (stored == null && current != null) {
            properties.put(key, current);
            stored = current;
        }
        return (String) stored;
    }

    String getTheme() {
        return theme;
    }

    static String themeName(String code) {
        return THEME_DARK.equals(code) ? tr("темна") : tr("світла");
    }

    void applySavedTheme() {
        String saved = IrcClientService.loadSetting(THEME_SETTING, THEME_LIGHT);
        applyTheme(saved, false);
        if (!theme.equals(saved)) {
            IrcClientService.saveSetting(THEME_SETTING, theme);
        }
    }

    void applyTheme(String name, boolean save) {
        theme = THEME_DARK.equalsIgnoreCase(name) || "matrix".equalsIgnoreCase(name) ? THEME_DARK : THEME_LIGHT;
        applyThemeTo(rootPane.getScene());
        (THEME_DARK.equals(theme) ? themeDarkItem : themeLightItem).setSelected(true);
        if (save && !IrcClientService.saveSetting(THEME_SETTING, theme)) {
            ui.errorLine(tr("Не вдалося зберегти тему в базі даних"));
        }
    }

    void applyThemeTo(Scene scene) {
        if (scene != null) {
            scene.getStylesheets().setAll(stylesheets());
        }
    }

    private List<String> stylesheets() {
        return List.of(
                getClass().getResource("/ua/kpi/ircclient/view/system.css").toExternalForm(),
                getClass().getResource("/ua/kpi/ircclient/view/" + theme + ".css").toExternalForm());
    }

    void styleDialog(Dialog<?> dialog) {
        dialog.getDialogPane().getStylesheets().setAll(stylesheets());
        for (ButtonType type : dialog.getDialogPane().getButtonTypes()) {
            Button button = (Button) dialog.getDialogPane().lookupButton(type);
            if (type == ButtonType.CANCEL) {
                button.setText(tr("Скасувати"));
            } else if (type == ButtonType.YES) {
                button.setText(tr("Так"));
            } else if (type == ButtonType.NO) {
                button.setText(tr("Ні"));
            }
        }
        Window owner = window();
        if (owner != null && dialog.getOwner() == null) {
            dialog.initOwner(owner);
        }
        installTextMenu(dialog.getDialogPane());
    }

    static void installTextMenu(Node root) {
        root.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, event -> {
            Node node = event.getTarget() instanceof Node target ? target : null;
            while (node != null && !(node instanceof TextInputControl)) {
                node = node.getParent();
            }
            if (node instanceof TextInputControl field) {
                textMenu(field).show(field, event.getScreenX(), event.getScreenY());
                event.consume();
            }
        });
    }

    private static ContextMenu textMenu(TextInputControl field) {
        MenuItem undo = new MenuItem(tr("Скасувати дію"));
        undo.setDisable(!field.isEditable() || !field.isUndoable());
        undo.setOnAction(e -> field.undo());
        MenuItem paste = new MenuItem(tr("Вставити"));
        paste.setDisable(!field.isEditable() || !Clipboard.getSystemClipboard().hasString());
        paste.setOnAction(e -> field.paste());
        return new ContextMenu(undo, paste);
    }

    Window window() {
        return rootPane.getScene() == null ? null : rootPane.getScene().getWindow();
    }

    void selectLanguage(String code) {
        applyLanguage(code, true);
        ui.showCommandHint("/lang " + code, null);
    }


    boolean confirm(String title, String question) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, question, ButtonType.YES, ButtonType.NO);
        alert.setTitle(title);
        alert.setHeaderText(null);
        styleDialog(alert);
        return alert.showAndWait().filter(button -> button == ButtonType.YES).isPresent();
    }

    void showAlert(Alert.AlertType type, String text) {
        Alert alert = new Alert(type, text, ButtonType.OK);
        alert.setTitle(type == Alert.AlertType.ERROR ? tr("Помилка") : "Strim");
        alert.setHeaderText(null);
        styleDialog(alert);
        alert.show();
    }

    Optional<String> promptPassword(String title, String header) {
        PasswordField field = new PasswordField();
        GridPane grid = formGrid();
        grid.addRow(0, new Label(tr("Пароль")), field);
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(title);
        dialog.setHeaderText(header);
        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        styleDialog(dialog);
        Platform.runLater(field::requestFocus);
        return dialog.showAndWait()
                .filter(button -> button == ButtonType.OK && !field.getText().isBlank())
                .map(button -> field.getText());
    }

    static GridPane formGrid() {
        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.setMinWidth(380);
        return grid;
    }

    void showAbout() {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(tr("Про програму"));
        alert.setHeaderText("Strim");
        alert.setContentText(tr("Клієнт для IRC-чатів (RFC 1459 / RFC 2812) з підтримкою TLS і SASL.",
                Runtime.version().feature()));
        styleDialog(alert);
        alert.showAndWait();
    }
}
