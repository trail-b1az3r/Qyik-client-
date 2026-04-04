package com.qyik.launcher.ui.controllers;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;

import com.qyik.launcher.config.LauncherConfig;
import com.qyik.launcher.modrinth.ModrinthAPI;
import com.qyik.launcher.modrinth.ModrinthProject;
import com.qyik.launcher.modrinth.ModrinthVersion;
import com.qyik.launcher.version.GameVersion;

import java.net.URL;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.util.List;
import java.util.ResourceBundle;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ModsController implements Initializable {

    @FXML private TextField searchField;
    @FXML private ComboBox<String> categoryFilter;
    @FXML private ComboBox<String> versionFilter;
    @FXML private ComboBox<String> sortFilter;
    @FXML private ListView<ModrinthProject> modListView;
    @FXML private ListView<String> installedModsList;
    @FXML private TabPane modTabPane;
    @FXML private ProgressIndicator searchProgress;
    @FXML private Label resultCountLabel;

    private final ModrinthAPI api = new ModrinthAPI();
    private final ExecutorService executor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r);
        t.setDaemon(true);
        return t;
    });

    private int currentOffset = 0;
    private static final int PAGE_SIZE = 20;

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        categoryFilter.setItems(FXCollections.observableArrayList(
                "All", "Adventure", "Cursed", "Decoration", "Economy",
                "Equipment", "Food", "Library", "Magic", "Management",
                "Minigame", "Mobs", "Optimization", "Social",
                "Storage", "Technology", "Transportation", "Utility", "Worldgen"
        ));
        categoryFilter.getSelectionModel().selectFirst();

        List<String> versionStrings = GameVersion.getAllVersions().stream()
                .map(GameVersion::getVersionString)
                .toList();
        versionFilter.setItems(FXCollections.observableArrayList(versionStrings));
        versionFilter.getSelectionModel().select(
                LauncherConfig.getInstance().getSelectedVersion().getVersionString()
        );

        sortFilter.setItems(FXCollections.observableArrayList(
                "Relevance", "Downloads", "Follows", "Newest", "Updated"
        ));
        sortFilter.getSelectionModel().selectFirst();

        modListView.setCellFactory(lv -> new ModListCell());

        refreshInstalledMods();

        searchField.setOnAction(e -> onSearch());
    }

    @FXML
    private void onSearch() {
        currentOffset = 0;
        performSearch();
    }

    @FXML
    private void onNextPage() {
        currentOffset += PAGE_SIZE;
        performSearch();
    }

    @FXML
    private void onPrevPage() {
        currentOffset = Math.max(0, currentOffset - PAGE_SIZE);
        performSearch();
    }

    private void performSearch() {
        String query = searchField.getText().trim();
        String category = categoryFilter.getValue();
        String version = versionFilter.getValue();
        String sort = sortFilter.getValue();

        searchProgress.setVisible(true);
        modListView.getItems().clear();

        String categoryParam = "All".equals(category) ? null : category.toLowerCase();
        String sortParam = switch (sort) {
            case "Downloads" -> "downloads";
            case "Follows" -> "follows";
            case "Newest" -> "newest";
            case "Updated" -> "updated";
            default -> "relevance";
        };

        Task<List<ModrinthProject>> searchTask = new Task<>() {
            @Override
            protected List<ModrinthProject> call() throws Exception {
                return api.search(query, categoryParam, version, currentOffset, PAGE_SIZE, sortParam);
            }
        };

        searchTask.setOnSucceeded(event -> {
            List<ModrinthProject> results = searchTask.getValue();
            modListView.getItems().setAll(results);
            searchProgress.setVisible(false);
            resultCountLabel.setText(results.size() + " results (page " + (currentOffset / PAGE_SIZE + 1) + ")");
        });

        searchTask.setOnFailed(event -> {
            searchProgress.setVisible(false);
            resultCountLabel.setText("Search failed: " + searchTask.getException().getMessage());
        });

        executor.submit(searchTask);
    }

    private void refreshInstalledMods() {
        LauncherConfig config = LauncherConfig.getInstance();
        String version = config.getSelectedVersion().getVersionString();
        List<String> mods = config.getInstalledMods().getOrDefault(version, List.of());
        installedModsList.getItems().setAll(mods);
    }

    private void installMod(ModrinthProject project) {
        String gameVersion = versionFilter.getValue();

        Task<Void> installTask = new Task<>() {
            @Override
            protected Void call() throws Exception {
                List<ModrinthVersion> versions = api.getVersions(project.id(), gameVersion, "fabric");
                if (versions.isEmpty()) {
                    throw new RuntimeException("No compatible version found for " + gameVersion);
                }
                ModrinthVersion modVersion = versions.get(0);
                if (!modVersion.files().isEmpty()) {
                    Path destDir = LauncherConfig.getInstance().getModsDirectory(gameVersion);
                    String filename = modVersion.files().get(0).filename();
                    api.downloadMod(modVersion.files().get(0).url(), destDir.resolve(filename));

                    LauncherConfig.getInstance().addInstalledMod(gameVersion, project.title());
                    LauncherConfig.getInstance().save();
                }
                return null;
            }
        };

        installTask.setOnSucceeded(e -> {
            refreshInstalledMods();
            showAlert(Alert.AlertType.INFORMATION, "Mod Installed",
                    project.title() + " has been installed successfully.");
        });

        installTask.setOnFailed(e -> {
            showAlert(Alert.AlertType.ERROR, "Install Failed",
                    "Failed to install " + project.title() + ": " + installTask.getException().getMessage());
        });

        executor.submit(installTask);
    }

    private void uninstallMod(String modName) {
        String gameVersion = versionFilter.getValue();
        LauncherConfig.getInstance().removeInstalledMod(gameVersion, modName);
        LauncherConfig.getInstance().save();
        refreshInstalledMods();
    }

    private void showAlert(Alert.AlertType type, String title, String content) {
        Platform.runLater(() -> {
            Alert alert = new Alert(type);
            alert.setTitle(title);
            alert.setHeaderText(null);
            alert.setContentText(content);
            alert.getDialogPane().getStylesheets().add(
                    getClass().getResource("/css/dark-theme.css").toExternalForm()
            );
            alert.showAndWait();
        });
    }

    private class ModListCell extends ListCell<ModrinthProject> {
        @Override
        protected void updateItem(ModrinthProject project, boolean empty) {
            super.updateItem(project, empty);
            if (empty || project == null) {
                setGraphic(null);
                setText(null);
                return;
            }

            HBox card = new HBox(12);
            card.getStyleClass().add("mod-card");
            card.setPadding(new Insets(10));
            card.setAlignment(Pos.CENTER_LEFT);

            ImageView icon = new ImageView();
            icon.setFitWidth(48);
            icon.setFitHeight(48);
            icon.setPreserveRatio(true);
            if (project.iconUrl() != null && !project.iconUrl().isBlank()) {
                try {
                    icon.setImage(new Image(project.iconUrl(), 48, 48, true, true, true));
                } catch (Exception ignored) {
                    // fallback: no icon
                }
            }

            VBox info = new VBox(4);
            info.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(info, Priority.ALWAYS);

            Label titleLabel = new Label(project.title());
            titleLabel.getStyleClass().add("mod-title");

            Label descLabel = new Label(project.description());
            descLabel.getStyleClass().add("mod-description");
            descLabel.setWrapText(true);
            descLabel.setMaxWidth(500);

            Label statsLabel = new Label(
                    NumberFormat.getIntegerInstance().format(project.downloads()) + " downloads"
            );
            statsLabel.getStyleClass().add("mod-stats");

            info.getChildren().addAll(titleLabel, descLabel, statsLabel);

            Button installBtn = new Button("Install");
            installBtn.getStyleClass().add("install-button");
            installBtn.setOnAction(e -> installMod(project));

            String currentVersion = versionFilter.getValue();
            List<String> installed = LauncherConfig.getInstance()
                    .getInstalledMods()
                    .getOrDefault(currentVersion, List.of());
            if (installed.contains(project.title())) {
                installBtn.setText("Installed");
                installBtn.setDisable(true);
                installBtn.getStyleClass().add("installed");
            }

            card.getChildren().addAll(icon, info, installBtn);
            setGraphic(card);
        }
    }
}
