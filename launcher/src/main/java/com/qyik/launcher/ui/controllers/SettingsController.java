package com.qyik.launcher.ui.controllers;

import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.stage.DirectoryChooser;

import com.qyik.launcher.QyikLauncher;
import com.qyik.launcher.config.LauncherConfig;

import java.io.File;
import java.net.URL;
import java.util.ResourceBundle;

public class SettingsController implements Initializable {

    @FXML private Slider memorySlider;
    @FXML private Label memoryValueLabel;
    @FXML private TextField javaPathField;
    @FXML private ToggleButton vulkanToggle;
    @FXML private ComboBox<String> presetCombo;
    @FXML private Slider renderDistanceSlider;
    @FXML private Label renderDistanceLabel;
    @FXML private Slider chunkSpeedSlider;
    @FXML private Label chunkSpeedLabel;
    @FXML private ToggleButton vsyncToggle;
    @FXML private Slider fpsLimitSlider;
    @FXML private Label fpsLimitLabel;
    @FXML private TextArea jvmArgsField;
    @FXML private Label saveStatusLabel;

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        LauncherConfig config = LauncherConfig.getInstance();

        // Memory slider: 2GB to 16GB in 512MB steps
        memorySlider.setMin(2048);
        memorySlider.setMax(16384);
        memorySlider.setBlockIncrement(512);
        memorySlider.setMajorTickUnit(2048);
        memorySlider.setMinorTickCount(3);
        memorySlider.setShowTickLabels(true);
        memorySlider.setShowTickMarks(true);
        memorySlider.setSnapToTicks(true);
        memorySlider.setValue(config.getMemoryAllocation());
        memoryValueLabel.setText(formatMemory((int) memorySlider.getValue()));

        memorySlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            int rounded = (int) (Math.round(newVal.doubleValue() / 512.0) * 512);
            memoryValueLabel.setText(formatMemory(rounded));
        });

        // Java path
        javaPathField.setText(config.getJavaPath());

        // Vulkan toggle
        vulkanToggle.setSelected(config.isVulkanEnabled());
        vulkanToggle.setText(config.isVulkanEnabled() ? "Enabled" : "Disabled");
        vulkanToggle.selectedProperty().addListener((obs, oldVal, newVal) -> {
            vulkanToggle.setText(newVal ? "Enabled" : "Disabled");
        });

        // Performance presets
        presetCombo.getItems().addAll("Low", "Medium", "High", "Ultra", "Maximum FPS");
        presetCombo.setValue(config.getPerformancePreset());
        presetCombo.setOnAction(e -> applyPreset(presetCombo.getValue()));

        // Render distance
        renderDistanceSlider.setMin(2);
        renderDistanceSlider.setMax(32);
        renderDistanceSlider.setBlockIncrement(1);
        renderDistanceSlider.setSnapToTicks(true);
        renderDistanceSlider.setValue(config.getRenderDistance());
        renderDistanceLabel.setText((int) renderDistanceSlider.getValue() + " chunks");
        renderDistanceSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            renderDistanceLabel.setText(newVal.intValue() + " chunks");
        });

        // Chunk loading speed
        chunkSpeedSlider.setMin(1);
        chunkSpeedSlider.setMax(10);
        chunkSpeedSlider.setBlockIncrement(1);
        chunkSpeedSlider.setSnapToTicks(true);
        chunkSpeedSlider.setValue(config.getChunkLoadSpeed());
        chunkSpeedLabel.setText((int) chunkSpeedSlider.getValue() + "x");
        chunkSpeedSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            chunkSpeedLabel.setText(newVal.intValue() + "x");
        });

        // VSync
        vsyncToggle.setSelected(config.isVsyncEnabled());
        vsyncToggle.setText(config.isVsyncEnabled() ? "On" : "Off");
        vsyncToggle.selectedProperty().addListener((obs, oldVal, newVal) -> {
            vsyncToggle.setText(newVal ? "On" : "Off");
        });

        // FPS limit
        fpsLimitSlider.setMin(30);
        fpsLimitSlider.setMax(360);
        fpsLimitSlider.setBlockIncrement(10);
        fpsLimitSlider.setValue(config.getFpsLimit());
        fpsLimitLabel.setText((int) fpsLimitSlider.getValue() + " FPS");
        fpsLimitSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            int val = newVal.intValue();
            fpsLimitLabel.setText(val >= 360 ? "Unlimited" : val + " FPS");
        });

        // JVM args
        jvmArgsField.setText(config.getJvmArgs());
    }

    @FXML
    private void onBrowseJavaPath() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select Java Installation Directory");

        String current = javaPathField.getText();
        if (current != null && !current.isBlank()) {
            File dir = new File(current).getParentFile();
            if (dir != null && dir.exists()) {
                chooser.setInitialDirectory(dir);
            }
        }

        File selectedDir = chooser.showDialog(QyikLauncher.getPrimaryStage());
        if (selectedDir != null) {
            File javaBin = new File(selectedDir, "bin/java");
            if (!javaBin.exists()) {
                javaBin = new File(selectedDir, "bin/java.exe");
            }
            if (javaBin.exists()) {
                javaPathField.setText(javaBin.getAbsolutePath());
            } else {
                javaPathField.setText(selectedDir.getAbsolutePath());
            }
        }
    }

    @FXML
    private void onSaveSettings() {
        LauncherConfig config = LauncherConfig.getInstance();

        int memory = (int) (Math.round(memorySlider.getValue() / 512.0) * 512);
        config.setMemoryAllocation(memory);
        config.setJavaPath(javaPathField.getText().trim());
        config.setVulkanEnabled(vulkanToggle.isSelected());
        config.setPerformancePreset(presetCombo.getValue());
        config.setRenderDistance((int) renderDistanceSlider.getValue());
        config.setChunkLoadSpeed((int) chunkSpeedSlider.getValue());
        config.setVsyncEnabled(vsyncToggle.isSelected());
        config.setFpsLimit((int) fpsLimitSlider.getValue());
        config.setJvmArgs(jvmArgsField.getText().trim());

        config.save();
        saveStatusLabel.setText("Settings saved successfully!");

        new Thread(() -> {
            try {
                Thread.sleep(3000);
                javafx.application.Platform.runLater(() -> saveStatusLabel.setText(""));
            } catch (InterruptedException ignored) {
            }
        }).start();
    }

    @FXML
    private void onResetDefaults() {
        memorySlider.setValue(4096);
        javaPathField.setText("java");
        vulkanToggle.setSelected(false);
        vulkanToggle.setText("Disabled");
        presetCombo.setValue("Medium");
        renderDistanceSlider.setValue(12);
        chunkSpeedSlider.setValue(5);
        vsyncToggle.setSelected(true);
        vsyncToggle.setText("On");
        fpsLimitSlider.setValue(120);
        jvmArgsField.setText("-XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200");

        saveStatusLabel.setText("Defaults restored (save to apply)");
    }

    private void applyPreset(String preset) {
        switch (preset) {
            case "Low" -> {
                renderDistanceSlider.setValue(6);
                chunkSpeedSlider.setValue(2);
                fpsLimitSlider.setValue(60);
                vsyncToggle.setSelected(true);
            }
            case "Medium" -> {
                renderDistanceSlider.setValue(12);
                chunkSpeedSlider.setValue(5);
                fpsLimitSlider.setValue(120);
                vsyncToggle.setSelected(true);
            }
            case "High" -> {
                renderDistanceSlider.setValue(18);
                chunkSpeedSlider.setValue(7);
                fpsLimitSlider.setValue(144);
                vsyncToggle.setSelected(false);
            }
            case "Ultra" -> {
                renderDistanceSlider.setValue(24);
                chunkSpeedSlider.setValue(9);
                fpsLimitSlider.setValue(240);
                vsyncToggle.setSelected(false);
            }
            case "Maximum FPS" -> {
                renderDistanceSlider.setValue(8);
                chunkSpeedSlider.setValue(3);
                fpsLimitSlider.setValue(360);
                vsyncToggle.setSelected(false);
            }
        }
    }

    private String formatMemory(int mb) {
        if (mb >= 1024 && mb % 1024 == 0) {
            return (mb / 1024) + " GB";
        }
        return String.format("%.1f GB", mb / 1024.0);
    }
}
