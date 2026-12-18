package dev.santhoshle.term5250.client.controller;

import java.io.IOException;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.TextField;
import javafx.stage.Window;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.santhoshle.term5250.client.config.ClientPreferences;
import dev.santhoshle.term5250.client.config.SavedSession;
import dev.santhoshle.term5250.core.api.TerminalSession;
import dev.santhoshle.term5250.core.config.CodePage;
import dev.santhoshle.term5250.core.config.SessionConfig;
import dev.santhoshle.term5250.core.session.SessionManager;

/**
 * Controller for connect-dialog.fxml. Also owns the static {@link #openAndConnect} flow that
 * loads the dialog, runs {@code TerminalSession.connect} on a background thread, and offers a
 * Retry (re-opening this dialog pre-filled) on failure.
 */
public final class ConnectDialogController {

    private static final Logger LOG = LoggerFactory.getLogger(ConnectDialogController.class);
    private static final Pattern DEVICE_NAME_PATTERN = Pattern.compile("[A-Z0-9]{1,10}");

    @FXML
    private TextField hostField;
    @FXML
    private TextField portField;
    @FXML
    private TextField deviceNameField;
    @FXML
    private ComboBox<CodePage> codePageCombo;
    @FXML
    private CheckBox tlsCheckBox;
    @FXML
    private TextField saveAsField;

    private final BooleanProperty valid = new SimpleBooleanProperty(false);
    private boolean nameRequired;

    @FXML
    private void initialize() {
        codePageCombo.getItems().setAll(CodePage.values());
        codePageCombo.getSelectionModel().select(CodePage.EBCDIC_037);
        portField.setText("23");

        deviceNameField.textProperty().addListener((obs, old, text) -> {
            String upper = text.toUpperCase();
            if (!upper.equals(text)) {
                deviceNameField.setText(upper);
            }
        });

        hostField.textProperty().addListener((obs, old, val) -> revalidate());
        portField.textProperty().addListener((obs, old, val) -> revalidate());
        deviceNameField.textProperty().addListener((obs, old, val) -> revalidate());
        saveAsField.textProperty().addListener((obs, old, val) -> revalidate());
        revalidate();
    }

    private void revalidate() {
        valid.set(isHostValid() && isPortValid() && isDeviceNameValid()
            && (!nameRequired || !getSaveAsName().isBlank()));
    }

    private boolean isHostValid() {
        String host = hostField.getText();
        return host != null && !host.isBlank() && !host.contains(" ");
    }

    private boolean isPortValid() {
        try {
            int port = Integer.parseInt(portField.getText().trim());
            return port >= 1 && port <= 65535;
        } catch (NumberFormatException | NullPointerException e) {
            return false;
        }
    }

    private boolean isDeviceNameValid() {
        String device = deviceNameField.getText();
        return device == null || device.isBlank() || DEVICE_NAME_PATTERN.matcher(device.trim()).matches();
    }

    void prefill(SavedSession saved) {
        hostField.setText(saved.host());
        portField.setText(String.valueOf(saved.port()));
        deviceNameField.setText(saved.deviceName() == null ? "" : saved.deviceName());
        codePageCombo.getSelectionModel().select(saved.codePage());
        tlsCheckBox.setSelected(saved.useTls());
        saveAsField.setText(saved.name());
    }

    private SessionConfig buildConfig() {
        String device = deviceNameField.getText() == null ? "" : deviceNameField.getText().trim();
        return new SessionConfig(
            hostField.getText().trim(),
            Integer.parseInt(portField.getText().trim()),
            tlsCheckBox.isSelected(),
            device,
            codePageCombo.getValue(),
            24, 80, 10_000, 0
        );
    }

    private String getSaveAsName() {
        String name = saveAsField.getText();
        return name == null ? "" : name.trim();
    }

    public record Result(TerminalSession session, SessionConfig config) {
    }

    public static void openAndConnect(Window owner, SessionManager sessionManager,
                                       ClientPreferences preferences, Consumer<Result> onConnected) {
        openAndConnectWithPrefill(owner, sessionManager, preferences, null, onConnected);
    }

    /** Asks the user to change a saved session; empty if they cancel. */
    public static Optional<SavedSession> edit(Window owner, SavedSession existing) {
        ConnectDialogController form = showForm(owner, existing, "Edit Saved Session", "Save", true);
        if (form == null) {
            return Optional.empty();
        }
        SessionConfig config = form.buildConfig();
        return Optional.of(new SavedSession(form.getSaveAsName(), config.host(), config.port(),
            config.deviceName(), config.codePage(), config.useTls()));
    }

    /** Shows the connection form; returns its controller if the user confirmed, else null. */
    private static ConnectDialogController showForm(Window owner, SavedSession prefill, String title,
                                                     String okText, boolean nameRequired) {
        DialogPane pane;
        ConnectDialogController controller;
        try {
            FXMLLoader loader = new FXMLLoader(ConnectDialogController.class
                .getResource("/dev/santhoshle/term5250/client/connect-dialog.fxml"));
            pane = loader.load();
            controller = loader.getController();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load connect-dialog.fxml", e);
        }
        controller.nameRequired = nameRequired;
        if (prefill != null) {
            controller.prefill(prefill);
        }
        controller.revalidate();

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setDialogPane(pane);
        dialog.setTitle(title);
        if (owner != null) {
            dialog.initOwner(owner);
        }
        // Dialog's built-in result converter is null by default (even for Dialog<ButtonType>),
        // so without this, showAndWait() would always return an empty Optional.
        dialog.setResultConverter(buttonType -> buttonType);

        Node okButtonNode = pane.lookupButton(ButtonType.OK);
        ((Button) okButtonNode).setText(okText);
        okButtonNode.disableProperty().bind(controller.valid.not());

        Optional<ButtonType> choice = dialog.showAndWait();
        return choice.isPresent() && choice.get() == ButtonType.OK ? controller : null;
    }

    private static void openAndConnectWithPrefill(Window owner, SessionManager sessionManager,
                                                    ClientPreferences preferences, SavedSession prefill,
                                                    Consumer<Result> onConnected) {
        ConnectDialogController controller = showForm(owner, prefill, "New Connection", "Connect", false);
        if (controller == null) {
            return;
        }

        SessionConfig config = controller.buildConfig();
        String saveAsName = controller.getSaveAsName();
        TerminalSession session = sessionManager.createSession();

        Task<Void> connectTask = new Task<>() {
            @Override
            protected Void call() throws IOException {
                session.connect(config);
                return null;
            }
        };
        connectTask.setOnSucceeded(e -> {
            if (!saveAsName.isBlank()) {
                preferences.addSavedSession(new SavedSession(saveAsName, config.host(), config.port(),
                    config.deviceName(), config.codePage(), config.useTls()));
            }
            onConnected.accept(new Result(session, config));
        });
        connectTask.setOnFailed(e -> {
            Throwable ex = connectTask.getException();
            LOG.warn("Connect to {}:{} failed", config.host(), config.port(), ex);
            Alert alert = new Alert(AlertType.ERROR);
            if (owner != null) {
                alert.initOwner(owner);
            }
            alert.setTitle("Connection Failed");
            alert.setHeaderText("Could not connect to " + config.host() + ":" + config.port());
            alert.setContentText(ex != null && ex.getMessage() != null ? ex.getMessage() : String.valueOf(ex));
            ButtonType retryType = new ButtonType("Retry");
            alert.getButtonTypes().setAll(retryType, ButtonType.CANCEL);
            Optional<ButtonType> retryChoice = alert.showAndWait();
            if (retryChoice.isPresent() && retryChoice.get() == retryType) {
                SavedSession retryPrefill = new SavedSession(saveAsName, config.host(), config.port(),
                    config.deviceName(), config.codePage(), config.useTls());
                openAndConnectWithPrefill(owner, sessionManager, preferences, retryPrefill, onConnected);
            }
        });

        Thread connectThread = new Thread(connectTask, "tn5250-connect-" + config.host());
        connectThread.setDaemon(true);
        connectThread.start();
    }
}
