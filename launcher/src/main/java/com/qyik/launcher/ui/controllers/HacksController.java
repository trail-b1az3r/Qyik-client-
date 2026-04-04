package com.qyik.launcher.ui.controllers;

import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.*;

import com.qyik.launcher.config.LauncherConfig;

import java.net.URL;
import java.util.*;
import java.util.ResourceBundle;

public class HacksController implements Initializable {

    @FXML private VBox tosOverlay;
    @FXML private ScrollPane hacksContent;
    @FXML private CheckBox tosCheckbox;
    @FXML private Button tosAcceptButton;

    @FXML private FlowPane movementGrid;
    @FXML private FlowPane combatGrid;
    @FXML private FlowPane renderGrid;
    @FXML private FlowPane worldGrid;

    private final Map<String, HackModule> hackModules = new LinkedHashMap<>();

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        LauncherConfig config = LauncherConfig.getInstance();

        if (config.isHacksAccepted()) {
            tosOverlay.setVisible(false);
            tosOverlay.setManaged(false);
            hacksContent.setVisible(true);
        } else {
            tosOverlay.setVisible(true);
            tosOverlay.setManaged(true);
            hacksContent.setVisible(false);
        }

        tosAcceptButton.disableProperty().bind(tosCheckbox.selectedProperty().not());

        initializeHackModules();
        buildHackCards();
    }

    @FXML
    private void onAcceptTos() {
        LauncherConfig config = LauncherConfig.getInstance();
        config.setHacksAccepted(true);
        config.save();

        tosOverlay.setVisible(false);
        tosOverlay.setManaged(false);
        hacksContent.setVisible(true);
    }

    private void initializeHackModules() {
        // Movement
        hackModules.put("Fly", new HackModule("Fly", "Movement", "Allows creative-style flight",
                Map.of("Speed", new ParamDef(1.0, 0.1, 10.0)), "F"));
        hackModules.put("AutoFly", new HackModule("AutoFly", "Movement", "Automatically fly to coordinates",
                Map.of("X", new ParamDef(0, -30000000, 30000000),
                        "Y", new ParamDef(100, 0, 320),
                        "Z", new ParamDef(0, -30000000, 30000000)), "G"));
        hackModules.put("Speed", new HackModule("Speed", "Movement", "Increases movement speed",
                Map.of("Multiplier", new ParamDef(1.5, 1.0, 5.0)), "V"));
        hackModules.put("NoFall", new HackModule("NoFall", "Movement", "Prevents fall damage",
                Map.of(), "N"));

        // Combat
        hackModules.put("Reach", new HackModule("Reach", "Combat", "Extends attack reach distance",
                Map.of("Distance", new ParamDef(4.5, 3.0, 6.0)), "R"));
        hackModules.put("AutoShield", new HackModule("AutoShield", "Combat", "Automatically blocks when attacked",
                Map.of("Delay (ms)", new ParamDef(50, 0, 500)), "H"));
        hackModules.put("Killaura", new HackModule("Killaura", "Combat", "Attacks nearby entities automatically",
                Map.of("Range", new ParamDef(4.0, 1.0, 6.0),
                        "CPS", new ParamDef(10, 1, 20)), "K"));
        hackModules.put("Criticals", new HackModule("Criticals", "Combat", "Forces critical hits on every attack",
                Map.of(), "C"));

        // Render
        hackModules.put("X-Ray", new HackModule("X-Ray", "Render", "See through blocks to find ores",
                Map.of(), "X"));
        hackModules.put("ESP", new HackModule("ESP", "Render", "Highlights entities and players through walls",
                Map.of("Players", new ParamDef(1, 0, 1),
                        "Mobs", new ParamDef(1, 0, 1)), "E"));
        hackModules.put("Fullbright", new HackModule("Fullbright", "Render", "Maximum brightness everywhere",
                Map.of(), "B"));
        hackModules.put("Tracers", new HackModule("Tracers", "Render", "Draws lines to nearby entities",
                Map.of("Range", new ParamDef(64, 16, 256)), "T"));

        // World
        hackModules.put("Freecam", new HackModule("Freecam", "World", "Detach camera and fly freely",
                Map.of("Speed", new ParamDef(2.0, 0.5, 10.0)), "F4"));
        hackModules.put("ChunkLoader", new HackModule("ChunkLoader", "World", "Keeps chunks loaded around you",
                Map.of("Radius", new ParamDef(4, 1, 16)), "L"));

        // Load saved states
        Map<String, Map<String, Object>> savedConfigs = LauncherConfig.getInstance().getHackConfigs();
        for (var entry : savedConfigs.entrySet()) {
            HackModule module = hackModules.get(entry.getKey());
            if (module != null) {
                Map<String, Object> saved = entry.getValue();
                if (saved.containsKey("enabled")) {
                    module.enabled = (boolean) saved.get("enabled");
                }
                if (saved.containsKey("keybind")) {
                    module.keybind = (String) saved.get("keybind");
                }
                if (saved.containsKey("params")) {
                    @SuppressWarnings("unchecked")
                    Map<String, Double> params = (Map<String, Double>) saved.get("params");
                    for (var p : params.entrySet()) {
                        if (module.params.containsKey(p.getKey())) {
                            module.params.get(p.getKey()).value = p.getValue();
                        }
                    }
                }
            }
        }
    }

    private void buildHackCards() {
        for (var entry : hackModules.entrySet()) {
            HackModule module = entry.getValue();
            VBox card = createHackCard(module);

            switch (module.category) {
                case "Movement" -> movementGrid.getChildren().add(card);
                case "Combat" -> combatGrid.getChildren().add(card);
                case "Render" -> renderGrid.getChildren().add(card);
                case "World" -> worldGrid.getChildren().add(card);
            }
        }
    }

    private VBox createHackCard(HackModule module) {
        VBox card = new VBox(8);
        card.getStyleClass().add("hack-card");
        card.setPadding(new Insets(12));
        card.setPrefWidth(220);
        card.setMinWidth(200);

        HBox header = new HBox(8);
        header.setAlignment(Pos.CENTER_LEFT);

        Label nameLabel = new Label(module.name);
        nameLabel.getStyleClass().add("hack-name");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        ToggleButton toggleBtn = new ToggleButton(module.enabled ? "ON" : "OFF");
        toggleBtn.setSelected(module.enabled);
        toggleBtn.getStyleClass().add("hack-toggle");
        if (module.enabled) {
            toggleBtn.getStyleClass().add("hack-toggle-on");
        }
        toggleBtn.setOnAction(e -> {
            module.enabled = toggleBtn.isSelected();
            toggleBtn.setText(module.enabled ? "ON" : "OFF");
            if (module.enabled) {
                toggleBtn.getStyleClass().add("hack-toggle-on");
            } else {
                toggleBtn.getStyleClass().remove("hack-toggle-on");
            }
            saveHackConfig(module);
        });

        header.getChildren().addAll(nameLabel, spacer, toggleBtn);

        Label descLabel = new Label(module.description);
        descLabel.getStyleClass().add("hack-description");
        descLabel.setWrapText(true);

        card.getChildren().addAll(header, descLabel);

        // Keybind setting
        HBox keybindRow = new HBox(6);
        keybindRow.setAlignment(Pos.CENTER_LEFT);
        Label keybindLabel = new Label("Key:");
        keybindLabel.getStyleClass().add("hack-param-label");
        Button keybindBtn = new Button(module.keybind);
        keybindBtn.getStyleClass().add("keybind-button");
        keybindBtn.setOnAction(e -> {
            keybindBtn.setText("Press...");
            keybindBtn.requestFocus();
            keybindBtn.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
                KeyCode code = event.getCode();
                if (code != KeyCode.ESCAPE) {
                    module.keybind = code.getName();
                    keybindBtn.setText(code.getName());
                } else {
                    keybindBtn.setText(module.keybind);
                }
                saveHackConfig(module);
                event.consume();
            });
        });
        keybindRow.getChildren().addAll(keybindLabel, keybindBtn);
        card.getChildren().add(keybindRow);

        // Parameters
        for (var param : module.params.entrySet()) {
            ParamDef def = param.getValue();
            HBox paramRow = new HBox(6);
            paramRow.setAlignment(Pos.CENTER_LEFT);

            Label paramLabel = new Label(param.getKey() + ":");
            paramLabel.getStyleClass().add("hack-param-label");
            paramLabel.setMinWidth(60);

            Slider slider = new Slider(def.min, def.max, def.value);
            slider.setBlockIncrement((def.max - def.min) / 20.0);
            slider.setPrefWidth(100);
            HBox.setHgrow(slider, Priority.ALWAYS);

            Label valueLabel = new Label(String.format("%.1f", def.value));
            valueLabel.getStyleClass().add("hack-param-value");
            valueLabel.setMinWidth(40);

            slider.valueProperty().addListener((obs, oldVal, newVal) -> {
                def.value = newVal.doubleValue();
                valueLabel.setText(String.format("%.1f", def.value));
                saveHackConfig(module);
            });

            paramRow.getChildren().addAll(paramLabel, slider, valueLabel);
            card.getChildren().add(paramRow);
        }

        return card;
    }

    private void saveHackConfig(HackModule module) {
        Map<String, Object> config = new HashMap<>();
        config.put("enabled", module.enabled);
        config.put("keybind", module.keybind);

        Map<String, Double> params = new HashMap<>();
        for (var p : module.params.entrySet()) {
            params.put(p.getKey(), p.getValue().value);
        }
        config.put("params", params);

        LauncherConfig.getInstance().setHackConfig(module.name, config);
        LauncherConfig.getInstance().save();
    }

    private static class HackModule {
        String name;
        String category;
        String description;
        Map<String, ParamDef> params;
        String keybind;
        boolean enabled;

        HackModule(String name, String category, String description,
                   Map<String, ParamDef> params, String keybind) {
            this.name = name;
            this.category = category;
            this.description = description;
            this.params = new LinkedHashMap<>(params);
            this.keybind = keybind;
            this.enabled = false;
        }
    }

    private static class ParamDef {
        double value;
        double min;
        double max;

        ParamDef(double value, double min, double max) {
            this.value = value;
            this.min = min;
            this.max = max;
        }
    }
}
