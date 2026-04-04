package com.qyik.launcher.ui.controllers;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import com.qyik.launcher.config.LauncherConfig;
import com.qyik.launcher.util.GameLauncher;
import com.qyik.launcher.version.GameVersion;

import java.io.IOException;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;

public class MainController implements Initializable {

    @FXML private VBox sidebar;
    @FXML private StackPane contentArea;
    @FXML private Button btnHome;
    @FXML private Button btnMods;
    @FXML private Button btnVersions;
    @FXML private Button btnHacks;
    @FXML private Button btnSettings;
    @FXML private Button btnLaunch;
    @FXML private Label statusLabel;
    @FXML private Label versionLabel;

    private final Map<String, Node> viewCache = new HashMap<>();
    private Button activeButton;

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        updateStatusBar();
        navigateTo("home", btnHome);
    }

    @FXML
    private void onHomeClicked() {
        navigateTo("home", btnHome);
    }

    @FXML
    private void onModsClicked() {
        navigateTo("mods", btnMods);
    }

    @FXML
    private void onVersionsClicked() {
        navigateTo("versions", btnVersions);
    }

    @FXML
    private void onHacksClicked() {
        navigateTo("hacks", btnHacks);
    }

    @FXML
    private void onSettingsClicked() {
        navigateTo("settings", btnSettings);
    }

    @FXML
    private void onLaunchClicked() {
        btnLaunch.setDisable(true);
        statusLabel.setText("Launching...");

        GameLauncher gameLauncher = new GameLauncher();
        gameLauncher.launchAsync(
                LauncherConfig.getInstance().getSelectedVersion(),
                () -> javafx.application.Platform.runLater(() -> {
                    statusLabel.setText("Game running");
                    btnLaunch.setDisable(false);
                }),
                error -> javafx.application.Platform.runLater(() -> {
                    statusLabel.setText("Launch failed: " + error);
                    btnLaunch.setDisable(false);
                })
        );
    }

    private void navigateTo(String viewName, Button button) {
        if (activeButton != null) {
            activeButton.getStyleClass().remove("nav-active");
        }
        activeButton = button;
        if (activeButton != null) {
            activeButton.getStyleClass().add("nav-active");
        }

        Node view = viewCache.computeIfAbsent(viewName, this::loadView);
        if (view != null) {
            contentArea.getChildren().setAll(view);
        }
    }

    private Node loadView(String viewName) {
        try {
            FXMLLoader loader = new FXMLLoader(
                    Objects.requireNonNull(getClass().getResource("/fxml/" + viewName + ".fxml"))
            );
            return loader.load();
        } catch (IOException e) {
            System.err.println("Failed to load view: " + viewName);
            e.printStackTrace();
            Label errorLabel = new Label("Failed to load " + viewName + " view.");
            errorLabel.getStyleClass().add("error-label");
            return errorLabel;
        }
    }

    private void updateStatusBar() {
        LauncherConfig config = LauncherConfig.getInstance();
        GameVersion version = config.getSelectedVersion();
        versionLabel.setText("v" + version.getVersionString());
        statusLabel.setText("Ready");
    }

    public void refreshStatus() {
        updateStatusBar();
    }
}
