package dev.santhoshle.term5250.client;

import java.io.InputStream;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.santhoshle.term5250.client.config.ClientPreferences;
import dev.santhoshle.term5250.client.ui.MainWindow;
import dev.santhoshle.term5250.core.session.SessionManager;

/**
 * JavaFX entry point for the TN5250 desktop client.
 */
public final class ClientApplication extends Application {

    private static final Logger LOG = LoggerFactory.getLogger(ClientApplication.class);

    public static void main(String[] args) {
        Thread.setDefaultUncaughtExceptionHandler((thread, error) ->
            LOG.error("Uncaught exception on thread {}", thread.getName(), error));
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        try {
            ClientPreferences preferences = ClientPreferences.load();
            SessionManager sessionManager = new SessionManager();

            FXMLLoader loader = new FXMLLoader(getClass()
                .getResource("/dev/santhoshle/term5250/client/main-window.fxml"));
            Parent root = loader.load();
            MainWindow controller = loader.getController();
            controller.postInit(stage, sessionManager, preferences);

            Scene scene = new Scene(root, 1000, 700);
            stage.setScene(scene);
            stage.setTitle("TN5250 Emulator");

            try (InputStream iconStream = getClass()
                .getResourceAsStream("/dev/santhoshle/term5250/client/icons/app-icon.png")) {
                if (iconStream != null) {
                    stage.getIcons().add(new Image(iconStream));
                } else {
                    LOG.warn("App icon resource not found");
                }
            }

            stage.setOnCloseRequest(e -> controller.closeAllSessions());
            stage.show();
        } catch (Exception e) {
            LOG.error("Failed to start TN5250 client", e);
            Platform.exit();
        }
    }
}
