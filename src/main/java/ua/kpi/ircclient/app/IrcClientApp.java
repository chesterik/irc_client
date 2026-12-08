package ua.kpi.ircclient.app;

import static ua.kpi.ircclient.service.IrcClientService.tr;

import ua.kpi.ircclient.controller.MainController;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.image.Image;
import javafx.stage.Stage;

import java.io.IOException;
import java.io.InputStream;

public class IrcClientApp extends Application {

    public static final String APP_NAME = "Strim";
    private static final String APP_ICON = "/ua/kpi/ircclient/view/icon.png";

    private MainController controller;

    @Override
    public void start(Stage stage) {
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> showUnexpectedError(error));

        controller = new MainController();
        FXMLLoader loader = new FXMLLoader(
                IrcClientApp.class.getResource("/ua/kpi/ircclient/view/main-view.fxml"));
        loader.setController(controller);
        Parent root;
        try {
            root = loader.load();
        } catch (IOException | RuntimeException e) {
            controller = null;
            Alert alert = new Alert(Alert.AlertType.ERROR,
                    tr("Не вдалося завантажити інтерфейс програми:\n{0}", e.getMessage()), ButtonType.OK);
            alert.setTitle(tr("Помилка запуску"));
            alert.setHeaderText(null);
            alert.showAndWait();
            Platform.exit();
            return;
        }

        stage.setTitle(APP_NAME);
        try (InputStream icon = IrcClientApp.class.getResourceAsStream(APP_ICON)) {
            if (icon != null) {
                stage.getIcons().add(new Image(icon));
            }
        } catch (IOException ignored) {

        }
        stage.setScene(new Scene(root, 1100, 700));
        stage.setMinWidth(820);
        stage.setMinHeight(520);
        controller.applySavedTheme();
        stage.show();
    }

    @Override
    public void stop() {
        if (controller != null) {
            controller.shutdown();
        }
    }

    private static void showUnexpectedError(Throwable error) {
        String message = error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
        Runnable show = () -> {
            Alert alert = new Alert(Alert.AlertType.ERROR, tr("Сталася непередбачена помилка:\n{0}", message),
                    ButtonType.OK);
            alert.setTitle(tr("Помилка"));
            alert.setHeaderText(null);
            alert.show();
        };
        if (Platform.isFxApplicationThread()) {
            show.run();
        } else {
            Platform.runLater(show);
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
