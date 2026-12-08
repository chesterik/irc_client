package ua.kpi.ircclient.controller;

import static ua.kpi.ircclient.service.IrcClientService.tr;

import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class ChannelListWindow {

    private static final int FLUSH_SIZE = 500;

    private final MainController ui;
    private final InterfaceSettings settings;
    private final ObservableList<String[]> rows = FXCollections.observableArrayList();
    private final List<String[]> pendingRows = new ArrayList<>();
    private Stage stage;
    private Label status;

    ChannelListWindow(MainController ui, InterfaceSettings settings) {
        this.ui = ui;
        this.settings = settings;
    }

    void open(String mask) throws IOException {
        ui.requireConnection();
        if (stage == null) {
            build();
        }
        settings.applyThemeTo(stage.getScene());
        stage.show();
        stage.toFront();
        request(mask);
    }

    private void request(String mask) throws IOException {
        rows.clear();
        pendingRows.clear();
        status.setText(tr("Завантаження списку каналів..."));
        if (mask == null || mask.isBlank()) {
            ui.getService().sendCommand("LIST");
        } else {
            ui.getService().sendCommand("LIST", mask.contains("*") ? mask.trim() : "*" + mask.trim() + "*");
        }
    }

    /** Код 321: сервер почав передавати новий список. */
    void clear() {
        pendingRows.clear();
        rows.clear();
    }

    /** Код 322: один канал списку. */
    void addRow(String channel, String users, String topic) {
        pendingRows.add(new String[]{channel, users, topic});
        if (pendingRows.size() >= FLUSH_SIZE) {
            flush();
        }
    }

    /** Код 323 (кінець списку) або накопичено FLUSH_SIZE рядків: показати їх у таблиці. */
    void flush() {
        rows.addAll(pendingRows);
        pendingRows.clear();
        if (status != null) {
            status.setText(tr("Каналів на сервері: {0}", rows.size()));
        }
    }

    void applyTheme() {
        if (stage != null) {
            settings.applyThemeTo(stage.getScene());
        }
    }

    void reset() {
        if (stage != null) {
            stage.hide();
            stage = null;
        }
    }

    private void build() {
        TextField search = new TextField();
        search.setPromptText(tr("Пошук за назвою або топіком..."));
        HBox.setHgrow(search, Priority.ALWAYS);
        Button refresh = new Button(tr("Оновити"));
        Button join = new Button(tr("Приєднатися"));
        join.getStyleClass().add("primary");

        TableView<String[]> table = new TableView<>();
        TableColumn<String[], String> nameColumn = new TableColumn<>(tr("Канал"));
        nameColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue()[0]));
        nameColumn.setPrefWidth(180);
        TableColumn<String[], Number> usersColumn = new TableColumn<>(tr("Учасників"));
        usersColumn.setCellValueFactory(cell -> new ReadOnlyIntegerWrapper(parseCount(cell.getValue()[1])));
        usersColumn.setPrefWidth(90);
        TableColumn<String[], String> topicColumn = new TableColumn<>(tr("Топік"));
        topicColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue()[2]));
        topicColumn.setPrefWidth(480);
        table.getColumns().addAll(List.of(nameColumn, usersColumn, topicColumn));
        table.setPlaceholder(new Label(tr("Список порожній")));

        FilteredList<String[]> filtered = new FilteredList<>(rows);
        SortedList<String[]> sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
        usersColumn.setSortType(TableColumn.SortType.DESCENDING);
        table.getSortOrder().add(usersColumn);

        status = new Label();
        search.textProperty().addListener((obs, old, query) -> {
            String q = query.trim().toLowerCase(Locale.ROOT);
            filtered.setPredicate(row -> q.isEmpty()
                    || row[0].toLowerCase(Locale.ROOT).contains(q)
                    || row[2].toLowerCase(Locale.ROOT).contains(q));
            status.setText(tr("Показано {0} з {1}", filtered.size(), rows.size()));
        });

        Runnable joinSelected = () -> {
            String[] row = table.getSelectionModel().getSelectedItem();
            if (row != null) {
                ui.showCommandHint("/join " + row[0], "JOIN " + row[0]);
                ui.run(() -> ui.getService().joinChannel(row[0], null));
            }
        };
        join.setOnAction(e -> joinSelected.run());
        refresh.setOnAction(e -> {
            ui.showCommandHint("/list", "LIST");
            ui.run(() -> request(""));
        });
        table.setRowFactory(view -> {
            TableRow<String[]> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty()) {
                    joinSelected.run();
                }
            });
            return row;
        });

        HBox toolbar = new HBox(10, search, refresh, join);
        toolbar.setAlignment(Pos.CENTER_LEFT);
        VBox root = new VBox(10, toolbar, table, status);
        root.getStyleClass().add("channel-list-window");
        InterfaceSettings.installTextMenu(root);
        VBox.setVgrow(table, Priority.ALWAYS);

        stage = new Stage();
        stage.setTitle(tr("Канали сервера"));
        stage.initOwner(settings.window());
        stage.setScene(new Scene(root, 820, 560));
    }

    private static int parseCount(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
