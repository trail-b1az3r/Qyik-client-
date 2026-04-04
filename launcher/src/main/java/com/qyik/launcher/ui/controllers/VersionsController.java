package com.qyik.launcher.ui.controllers;

import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import com.qyik.launcher.config.LauncherConfig;
import com.qyik.launcher.version.GameVersion;
import com.qyik.launcher.version.VersionManager;

import java.net.URL;
import java.util.List;
import java.util.ResourceBundle;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class VersionsController implements Initializable {

    @FXML private ListView<GameVersion> versionListView;
    @FXML private Label selectedVersionLabel;
    @FXML private Label versionDetailsLabel;
    @FXML private ListView<String> versionModsList;
    @FXML private ProgressBar downloadProgress;
    @FXML private Label downloadStatusLabel;

    private final VersionManager versionManager = new VersionManager();
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r);
        t.setDaemon(true);
        return t;
    });

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        versionListView.getItems().addAll(GameVersion.getAllVersions());
        versionListView.setCellFactory(lv -> new VersionListCell());

        versionListView.getSelectionModel().selectedItemProperty().addListener(
                (obs, oldVal, newVal) -> {
                    if (newVal != null) {
                        onVersionSelected(newVal);
                    }
                }
        );

        GameVersion current = LauncherConfig.getInstance().getSelectedVersion();
        versionListView.getSelectionModel().select(current);

        downloadProgress.setVisible(false);
    }

    private void onVersionSelected(GameVersion version) {
        selectedVersionLabel.setText(version.getVersionString());

        String status = versionManager.isInstalled(version) ? "Installed" : "Not installed";
        String stability = version.getStability();
        String releaseDate = version.getReleaseDate();

        versionDetailsLabel.setText(String.format(
                "Status: %s\nStability: %s\nRelease: %s\nType: %s",
                status, stability, releaseDate, version.getVersionType()
        ));

        List<String> mods = LauncherConfig.getInstance()
                .getInstalledMods()
                .getOrDefault(version.getVersionString(), List.of());
        versionModsList.getItems().setAll(mods);
    }

    @FXML
    private void onSelectVersion() {
        GameVersion selected = versionListView.getSelectionModel().getSelectedItem();
        if (selected == null) return;

        LauncherConfig.getInstance().setSelectedVersion(selected);
        LauncherConfig.getInstance().save();

        showAlert(Alert.AlertType.INFORMATION, "Version Selected",
                selected.getVersionString() + " is now the active version.");
    }

    @FXML
    private void onInstallVersion() {
        GameVersion selected = versionListView.getSelectionModel().getSelectedItem();
        if (selected == null) return;

        if (versionManager.isInstalled(selected)) {
            showAlert(Alert.AlertType.INFORMATION, "Already Installed",
                    selected.getVersionString() + " is already installed.");
            return;
        }

        downloadProgress.setVisible(true);
        downloadProgress.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        downloadStatusLabel.setText("Downloading " + selected.getVersionString() + "...");

        Task<Void> downloadTask = new Task<>() {
            @Override
            protected Void call() throws Exception {
                versionManager.installVersion(selected, (progress, status) -> {
                    Platform.runLater(() -> {
                        downloadProgress.setProgress(progress);
                        downloadStatusLabel.setText(status);
                    });
                });
                return null;
            }
        };

        downloadTask.setOnSucceeded(e -> {
            downloadProgress.setVisible(false);
            downloadStatusLabel.setText("Installed successfully");
            versionListView.refresh();
            onVersionSelected(selected);
        });

        downloadTask.setOnFailed(e -> {
            downloadProgress.setVisible(false);
            downloadStatusLabel.setText("Install failed");
            showAlert(Alert.AlertType.ERROR, "Install Failed",
                    "Failed to install " + selected.getVersionString() + ": "
                            + downloadTask.getException().getMessage());
        });

        executor.submit(downloadTask);
    }

    @FXML
    private void onUninstallVersion() {
        GameVersion selected = versionListView.getSelectionModel().getSelectedItem();
        if (selected == null) return;

        if (!versionManager.isInstalled(selected)) {
            showAlert(Alert.AlertType.INFORMATION, "Not Installed",
                    selected.getVersionString() + " is not installed.");
            return;
        }

        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Uninstall " + selected.getVersionString() + "? This will remove the game files and mods.",
                ButtonType.YES, ButtonType.NO);
        confirm.setTitle("Confirm Uninstall");
        confirm.setHeaderText(null);
        confirm.showAndWait().ifPresent(response -> {
            if (response == ButtonType.YES) {
                versionManager.uninstallVersion(selected);
                versionListView.refresh();
                onVersionSelected(selected);
                downloadStatusLabel.setText("Uninstalled " + selected.getVersionString());
            }
        });
    }

    private void showAlert(Alert.AlertType type, String title, String content) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(content);
        alert.showAndWait();
    }

    private class VersionListCell extends ListCell<GameVersion> {
        @Override
        protected void updateItem(GameVersion version, boolean empty) {
            super.updateItem(version, empty);
            if (empty || version == null) {
                setGraphic(null);
                setText(null);
                return;
            }

            HBox row = new HBox(12);
            row.setAlignment(Pos.CENTER_LEFT);
            row.setPadding(new Insets(6, 10, 6, 10));
            row.getStyleClass().add("version-row");

            Label nameLabel = new Label(version.getVersionString());
            nameLabel.getStyleClass().add("version-name");
            nameLabel.setMinWidth(100);

            Label typeLabel = new Label(version.getVersionType());
            typeLabel.getStyleClass().add("version-type");

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);

            Label statusLabel = new Label(
                    versionManager.isInstalled(version) ? "Installed" : "Not installed"
            );
            statusLabel.getStyleClass().add(
                    versionManager.isInstalled(version) ? "status-installed" : "status-missing"
            );

            GameVersion active = LauncherConfig.getInstance().getSelectedVersion();
            if (version.equals(active)) {
                Label activeLabel = new Label("ACTIVE");
                activeLabel.getStyleClass().add("active-badge");
                row.getChildren().addAll(nameLabel, typeLabel, spacer, activeLabel, statusLabel);
            } else {
                row.getChildren().addAll(nameLabel, typeLabel, spacer, statusLabel);
            }

            setGraphic(row);
        }
    }
}
