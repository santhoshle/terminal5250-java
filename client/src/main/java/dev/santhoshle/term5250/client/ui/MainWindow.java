package dev.santhoshle.term5250.client.ui;

import java.io.IOException;
import java.util.Map;

import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ButtonType;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.santhoshle.term5250.client.config.ClientPreferences;
import dev.santhoshle.term5250.client.config.SavedSession;
import dev.santhoshle.term5250.client.controller.AboutController;
import dev.santhoshle.term5250.client.controller.ConnectDialogController;
import dev.santhoshle.term5250.client.controller.PreferencesController;
import dev.santhoshle.term5250.client.controller.SavedSessionsDialog;
import dev.santhoshle.term5250.client.renderer.ColorScheme;
import dev.santhoshle.term5250.core.api.TerminalSession;
import dev.santhoshle.term5250.core.config.SessionConfig;
import dev.santhoshle.term5250.core.session.SessionManager;
import dev.santhoshle.term5250.core.session.SessionState;

/**
 * Controller for main-window.fxml: menu bar, session tabs and the status strip.
 */
public final class MainWindow {

    private static final Logger LOG = LoggerFactory.getLogger(MainWindow.class);

    @FXML
    private Menu savedSessionsMenu;
    @FXML
    private MenuItem disconnectMenuItem;
    @FXML
    private RadioMenuItem greenSchemeItem;
    @FXML
    private RadioMenuItem whiteSchemeItem;
    @FXML
    private RadioMenuItem amberSchemeItem;
    @FXML
    private MenuItem fullScreenItem;
    @FXML
    private TabPane tabPane;
    @FXML
    private StatusBar statusBar;

    private Stage stage;
    private SessionManager sessionManager;
    private ClientPreferences preferences;

    @FXML
    private void initialize() {
        ToggleGroup colorGroup = new ToggleGroup();
        greenSchemeItem.setToggleGroup(colorGroup);
        whiteSchemeItem.setToggleGroup(colorGroup);
        amberSchemeItem.setToggleGroup(colorGroup);
        colorGroup.selectedToggleProperty().addListener((obs, old, selected) -> {
            if (selected != null && preferences != null) {
                applyColorScheme(schemeForToggle(selected));
            }
        });

        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, old, selected) -> {
            if (selected instanceof SessionTab tab) {
                tab.getTerminalPane().requestInputFocus();
            }
            refreshChrome();
        });
    }

    /** Finishes wiring that depends on objects not available at FXML-load time. */
    public void postInit(Stage stage, SessionManager sessionManager, ClientPreferences preferences) {
        this.stage = stage;
        this.sessionManager = sessionManager;
        this.preferences = preferences;

        // Esc is the 5250 Clear key, so it must not leave full screen.
        stage.setFullScreenExitKeyCombination(KeyCombination.NO_MATCH);
        stage.setFullScreenExitHint("Press Alt+Enter to leave full screen");
        stage.fullScreenProperty().addListener((obs, was, full) ->
            fullScreenItem.setText(full ? "Exit Full Screen" : "Full Screen"));

        switch (preferences.getColorScheme()) {
            case GREEN_SCREEN -> greenSchemeItem.setSelected(true);
            case WHITE_SCREEN -> whiteSchemeItem.setSelected(true);
            case AMBER_SCREEN -> amberSchemeItem.setSelected(true);
        }

        refreshSavedSessionsMenu();
        refreshChrome();
    }

    private ColorScheme schemeForToggle(Toggle toggle) {
        if (toggle == whiteSchemeItem) {
            return ColorScheme.WHITE_SCREEN;
        }
        if (toggle == amberSchemeItem) {
            return ColorScheme.AMBER_SCREEN;
        }
        return ColorScheme.GREEN_SCREEN;
    }

    private void applyColorScheme(ColorScheme scheme) {
        preferences.setColorScheme(scheme);
        for (Tab tab : tabPane.getTabs()) {
            if (tab instanceof SessionTab sessionTab) {
                sessionTab.getTerminalPane().setColorScheme(scheme);
            }
        }
    }

    private void applyFontSize(int size) {
        preferences.setFontSize(size);
        for (Tab tab : tabPane.getTabs()) {
            if (tab instanceof SessionTab sessionTab) {
                sessionTab.getTerminalPane().setFontSize(size);
            }
        }
        // The screen always fills the window, so the font size sets the natural window size.
        if (stage != null && !stage.isMaximized() && !stage.isFullScreen()) {
            stage.sizeToScene();
        }
    }

    @FXML
    private void onNewConnection() {
        ConnectDialogController.openAndConnect(stage, sessionManager, preferences, this::onConnected);
    }

    private void onConnected(ConnectDialogController.Result result) {
        addSessionTab(result.session(), result.config());
        refreshSavedSessionsMenu();
    }

    private void addSessionTab(TerminalSession session, SessionConfig config) {
        SessionTab tab = new SessionTab(session, config, preferences.getColorScheme(),
            preferences.getFontSize(), preferences.isCursorBlink());
        tab.setOnChanged(t -> {
            if (tabPane.getSelectionModel().getSelectedItem() == t) {
                refreshChrome();
            }
        });
        tabPane.getTabs().add(tab);
        tabPane.getSelectionModel().select(tab);
    }

    @FXML
    private void onDisconnect() {
        if (tabPane.getSelectionModel().getSelectedItem() instanceof SessionTab tab) {
            tab.close();
            tabPane.getTabs().remove(tab);
        }
    }

    @FXML
    private void onExit() {
        closeAllSessions();
        Platform.exit();
    }

    /** Disconnects every open session; safe to call more than once (e.g. also from the window-close handler). */
    public void closeAllSessions() {
        for (Tab tab : tabPane.getTabs()) {
            if (tab instanceof SessionTab sessionTab) {
                sessionTab.close();
            }
        }
    }

    @FXML
    private void onFullScreenToggle() {
        stage.setFullScreen(!stage.isFullScreen());
    }

    @FXML
    private void onFontSize10() {
        applyFontSize(10);
    }

    @FXML
    private void onFontSize12() {
        applyFontSize(12);
    }

    @FXML
    private void onFontSize14() {
        applyFontSize(14);
    }

    @FXML
    private void onFontSize16() {
        applyFontSize(16);
    }

    @FXML
    private void onFontSize18() {
        applyFontSize(18);
    }

    @FXML
    private void onKeyMappings() {
        Alert alert = new Alert(AlertType.INFORMATION);
        alert.initOwner(stage);
        alert.setTitle("Key Mappings");
        alert.setHeaderText("5250 Key Mappings");
        alert.setContentText("""
            Enter                 -> Enter (AID)
            Escape                 -> Clear
            Page Up / Page Down    -> Roll Up / Roll Down
            Pause                  -> System Request
            Print Screen           -> Print
            Ctrl+Backspace         -> Record Backspace
            F1 - F12               -> F1 - F12
            Shift+F1 - F12         -> F13 - F24
            Ctrl+F1                -> Help
            Ctrl+F2 / F3 / F4      -> PA1 / PA2 / PA3
            Tab / Shift+Tab        -> Next / previous input field
            Arrows, mouse click    -> Move the cursor
            Drag with the mouse    -> Select a block of the screen
            Ctrl+C / Ctrl+Insert   -> Copy the selection
            Ctrl+V / Shift+Insert  -> Paste at the cursor
            Home / End             -> First field / end of field text
            Backspace / Delete     -> Erase within the field
            Ctrl+Enter             -> Field Exit
            Alt+Enter              -> Full screen on / off
            Ctrl+Keypad + / -      -> Field Plus / Field Minus
            Alt+R                  -> Reset a stuck keyboard lock
            Alt+A                  -> Attention
            """);
        alert.showAndWait();
    }

    @FXML
    private void onAbout() {
        AboutController.show(stage);
    }

    @FXML
    private void onPreferences() {
        PreferencesController.show(stage, preferences, () -> {
            applyColorScheme(preferences.getColorScheme());
            applyFontSize(preferences.getFontSize());
            for (Tab tab : tabPane.getTabs()) {
                if (tab instanceof SessionTab sessionTab) {
                    sessionTab.getTerminalPane().setCursorBlinkEnabled(preferences.isCursorBlink());
                }
            }
        });
    }

    private void refreshSavedSessionsMenu() {
        savedSessionsMenu.getItems().clear();
        Map<String, SavedSession> saved = preferences.getSavedSessions();
        if (saved.isEmpty()) {
            MenuItem none = new MenuItem("(none saved)");
            none.setDisable(true);
            savedSessionsMenu.getItems().add(none);
            return; // nothing to manage
        }
        for (SavedSession session : saved.values()) {
            MenuItem item = new MenuItem(session.name() + " (" + session.host() + ")");
            item.setOnAction(e -> connectDirectly(session));
            savedSessionsMenu.getItems().add(item);
        }
        addManageItem();
    }

    private void addManageItem() {
        MenuItem manage = new MenuItem("Manage Saved Sessions...");
        manage.setOnAction(e -> {
            SavedSessionsDialog.show(stage, preferences);
            refreshSavedSessionsMenu();
        });
        savedSessionsMenu.getItems().addAll(new SeparatorMenuItem(), manage);
    }

    private void connectDirectly(SavedSession saved) {
        SessionConfig config = new SessionConfig(saved.host(), saved.port(), saved.useTls(),
            saved.deviceName() == null ? "" : saved.deviceName(), saved.codePage(), 24, 80, 10_000, 0);
        TerminalSession session = sessionManager.createSession();
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws IOException {
                session.connect(config);
                return null;
            }
        };
        task.setOnSucceeded(e -> addSessionTab(session, config));
        task.setOnFailed(e -> {
            LOG.warn("Connect to saved session '{}' failed", saved.name(), task.getException());
            Alert alert = new Alert(AlertType.ERROR);
            alert.initOwner(stage);
            alert.setTitle("Connection Failed");
            alert.setHeaderText("Could not connect to " + saved.host() + ":" + saved.port());
            Throwable ex = task.getException();
            alert.setContentText(ex != null && ex.getMessage() != null ? ex.getMessage() : String.valueOf(ex));
            ButtonType retry = new ButtonType("Retry");
            alert.getButtonTypes().setAll(retry, ButtonType.CANCEL);
            alert.showAndWait().filter(choice -> choice == retry).ifPresent(choice -> connectDirectly(saved));
        });
        Thread thread = new Thread(task, "tn5250-connect-" + saved.host());
        thread.setDaemon(true);
        thread.start();
    }

    private void refreshChrome() {
        Object selected = tabPane.getSelectionModel().getSelectedItem();
        if (selected instanceof SessionTab tab) {
            disconnectMenuItem.setDisable(tab.getState() != SessionState.CONNECTED);
            statusBar.setHost(tab.getConfig().host() + ":" + tab.getConfig().port());
            statusBar.setState(tab.getState(), tab.isKeyboardLocked());
            statusBar.setCursorPosition(tab.getTerminalPane().getCursorPosition());
            statusBar.setMessage(tab.getOperatorError());
        } else {
            disconnectMenuItem.setDisable(true);
            statusBar.clear();
        }
    }
}
