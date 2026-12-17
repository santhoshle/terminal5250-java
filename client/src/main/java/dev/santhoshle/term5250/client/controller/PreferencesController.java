package dev.santhoshle.term5250.client.controller;

import java.io.IOException;
import java.util.Optional;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.stage.Window;

import dev.santhoshle.term5250.client.config.ClientPreferences;
import dev.santhoshle.term5250.client.renderer.ColorScheme;

/**
 * Controller for preferences-dialog.fxml — font size, color scheme, cursor blink.
 */
public final class PreferencesController {

    @FXML
    private ComboBox<Integer> fontSizeCombo;
    @FXML
    private ComboBox<ColorScheme> colorSchemeCombo;
    @FXML
    private CheckBox cursorBlinkCheckBox;

    private ClientPreferences preferences;

    @FXML
    private void initialize() {
        fontSizeCombo.getItems().setAll(10, 12, 14, 16, 18);
        colorSchemeCombo.getItems().setAll(ColorScheme.values());
    }

    private void bind(ClientPreferences preferences) {
        this.preferences = preferences;
        fontSizeCombo.getSelectionModel().select(Integer.valueOf(preferences.getFontSize()));
        colorSchemeCombo.getSelectionModel().select(preferences.getColorScheme());
        cursorBlinkCheckBox.setSelected(preferences.isCursorBlink());
    }

    private void apply() {
        Integer size = fontSizeCombo.getValue();
        preferences.setFontSize(size != null ? size : preferences.getFontSize());
        ColorScheme scheme = colorSchemeCombo.getValue();
        preferences.setColorScheme(scheme != null ? scheme : preferences.getColorScheme());
        preferences.setCursorBlink(cursorBlinkCheckBox.isSelected());
    }

    /** Opens the dialog; if OK is pressed, applies and persists the choices then runs onApplied. */
    public static void show(Window owner, ClientPreferences preferences, Runnable onApplied) {
        DialogPane pane;
        PreferencesController controller;
        try {
            FXMLLoader loader = new FXMLLoader(PreferencesController.class
                .getResource("/dev/santhoshle/term5250/client/preferences-dialog.fxml"));
            pane = loader.load();
            controller = loader.getController();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load preferences-dialog.fxml", e);
        }
        controller.bind(preferences);

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setDialogPane(pane);
        dialog.setTitle("Preferences");
        if (owner != null) {
            dialog.initOwner(owner);
        }
        // Dialog's built-in result converter is null by default, so without this, showAndWait()
        // would always return an empty Optional regardless of which button was clicked.
        dialog.setResultConverter(buttonType -> buttonType);

        Optional<ButtonType> choice = dialog.showAndWait();
        if (choice.isPresent() && choice.get() == ButtonType.OK) {
            controller.apply();
            if (onApplied != null) {
                onApplied.run();
            }
        }
    }
}
