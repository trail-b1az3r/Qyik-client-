package com.qyik.launcher.ui.controllers;

import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.layout.VBox;

import com.qyik.launcher.config.LauncherConfig;
import com.qyik.launcher.version.GameVersion;

import java.net.URL;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ResourceBundle;

public class HomeController implements Initializable {

    @FXML private Label welcomeLabel;
    @FXML private Label lastPlayedLabel;
    @FXML private Label lastPlayedVersion;
    @FXML private VBox quickLaunchBox;
    @FXML private ListView<String> changelogList;
    @FXML private Label memoryStatLabel;
    @FXML private Label versionStatLabel;
    @FXML private Label modsStatLabel;
    @FXML private Label presetStatLabel;

    private static final String[] CHANGELOG_ENTRIES = {
            "[2026-04-04] Qyik Client v1.0.0 - Initial release",
            "[2026-04-04] Added Modrinth mod browser integration",
            "[2026-04-04] Added hack modules with TOS agreement",
            "[2026-04-04] Added Vulkan renderer toggle",
            "[2026-04-04] Added performance presets (Low to Maximum FPS)",
            "[2026-04-03] Fabric loader auto-installation support",
            "[2026-04-03] Dark theme UI with modern design",
            "[2026-04-02] Multi-version support: 1.20.1-1.20.4, 1.21.1-1.21.10",
            "[2026-04-01] JVM argument customization and memory allocation",
            "[2026-03-30] Project inception - Qyik Client Launcher"
    };

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        LauncherConfig config = LauncherConfig.getInstance();

        welcomeLabel.setText("Welcome to Qyik Client");

        GameVersion selectedVersion = config.getSelectedVersion();
        lastPlayedVersion.setText(selectedVersion.getVersionString());
        lastPlayedLabel.setText("Last played version:");

        changelogList.getItems().addAll(CHANGELOG_ENTRIES);

        updatePerformanceStats(config);
    }

    private void updatePerformanceStats(LauncherConfig config) {
        long maxMemory = Runtime.getRuntime().maxMemory() / (1024 * 1024);
        memoryStatLabel.setText("Allocated: " + config.getMemoryAllocation() + " MB");
        versionStatLabel.setText("Version: " + config.getSelectedVersion().getVersionString());

        int modCount = config.getInstalledMods()
                .getOrDefault(config.getSelectedVersion().getVersionString(), java.util.List.of())
                .size();
        modsStatLabel.setText("Mods installed: " + modCount);
        presetStatLabel.setText("Preset: " + config.getPerformancePreset());
    }

    @FXML
    private void onQuickLaunch() {
        // Delegates to MainController's launch logic via the parent
        quickLaunchBox.fireEvent(
                new javafx.event.ActionEvent(quickLaunchBox, quickLaunchBox)
        );
    }
}
