package dev.santhoshle.term5250.client.controller;

import java.io.IOException;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.stage.Window;

/**
 * Controller for about-dialog.fxml.
 */
public final class AboutController {

    @FXML
    private Label versionLabel;

    @FXML
    private void initialize() {
        versionLabel.setText("TN5250 Emulator - Desktop Client\nVersion 0.1.0-alpha (work in progress)\nApache License, Version 2.0\n"
            + "https://github.com/tn5250j/tn5250j (protocol reference only; no code reused)");
    }

    public static void show(Window owner) {
        DialogPane pane;
        try {
            FXMLLoader loader = new FXMLLoader(AboutController.class
                .getResource("/dev/santhoshle/term5250/client/about-dialog.fxml"));
            pane = loader.load();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load about-dialog.fxml", e);
        }

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setDialogPane(pane);
        dialog.setTitle("About");
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.showAndWait();
    }
}
