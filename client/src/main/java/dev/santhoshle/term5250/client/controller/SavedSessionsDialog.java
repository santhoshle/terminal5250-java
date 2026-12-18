package dev.santhoshle.term5250.client.controller;

import java.util.Optional;

import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import dev.santhoshle.term5250.client.config.ClientPreferences;
import dev.santhoshle.term5250.client.config.SavedSession;

/**
 * Lists the saved sessions and lets the user edit or delete them.
 */
public final class SavedSessionsDialog {

    private SavedSessionsDialog() {
    }

    public static void show(Window owner, ClientPreferences preferences) {
        ObservableList<SavedSession> items =
            FXCollections.observableArrayList(preferences.getSavedSessions().values());
        ListView<SavedSession> list = new ListView<>(items);
        list.setPrefSize(380, 220);
        list.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(SavedSession session, boolean empty) {
                super.updateItem(session, empty);
                setText(empty || session == null ? null
                    : session.name() + "  (" + session.host() + ":" + session.port() + ")");
            }
        });

        Button edit = new Button("Edit...");
        Button delete = new Button("Delete");
        edit.disableProperty().bind(Bindings.isNull(list.getSelectionModel().selectedItemProperty()));
        delete.disableProperty().bind(edit.disableProperty());

        edit.setOnAction(e -> {
            SavedSession selected = list.getSelectionModel().getSelectedItem();
            ConnectDialogController.edit(owner, selected).ifPresent(updated -> {
                if (!updated.name().equals(selected.name())
                    && preferences.getSavedSessions().containsKey(updated.name())
                    && !confirm(owner, "Replace the saved session '" + updated.name() + "'?")) {
                    return;
                }
                preferences.replaceSavedSession(selected.name(), updated);
                items.setAll(preferences.getSavedSessions().values());
                list.getSelectionModel().select(updated);
            });
        });
        delete.setOnAction(e -> {
            SavedSession selected = list.getSelectionModel().getSelectedItem();
            if (confirm(owner, "Delete the saved session '" + selected.name() + "'?")) {
                preferences.removeSavedSession(selected.name());
                items.remove(selected);
            }
        });

        VBox buttons = new VBox(8, edit, delete);
        HBox content = new HBox(12, list, buttons);
        HBox.setHgrow(list, Priority.ALWAYS);
        content.setPadding(new Insets(8));

        Dialog<ButtonType> dialog = new Dialog<>();
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setTitle("Saved Sessions");
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.showAndWait();
    }

    private static boolean confirm(Window owner, String question) {
        Alert alert = new Alert(AlertType.CONFIRMATION, question, ButtonType.OK, ButtonType.CANCEL);
        if (owner != null) {
            alert.initOwner(owner);
        }
        alert.setHeaderText(null);
        Optional<ButtonType> answer = alert.showAndWait();
        return answer.isPresent() && answer.get() == ButtonType.OK;
    }
}
