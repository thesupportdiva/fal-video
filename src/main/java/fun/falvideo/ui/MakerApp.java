package fun.falvideo.ui;

import fun.falvideo.FalException;
import fun.falvideo.InputSettings;
import fun.falvideo.KeychainStore;
import fun.falvideo.MediaGenerator;
import fun.falvideo.MediaType;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

public class MakerApp extends Application {

    private final KeychainStore keychain = new KeychainStore("fal-video");

    private final PasswordField keyField = new PasswordField();
    private final CheckBox rememberKey = new CheckBox("Remember in my Keychain");
    private final Button forgetKey = new Button("Forget");
    private final ToggleGroup typeButtons = new ToggleGroup();
    private final Label promptHeading = heading("");
    private final TextArea promptField = new TextArea();
    private final TextField modelField = new TextField();
    private final GridPane settingsGrid = new GridPane();
    private final Map<String, Supplier<String>> settingFields = new LinkedHashMap<>();
    private final TextArea extraField = new TextArea();
    private final Button generateButton = new Button();
    private final ProgressIndicator spinner = new ProgressIndicator();
    private final Label statusLabel = new Label("Ready.");
    private final Hyperlink resultLink = new Hyperlink();
    private final Button openButton = new Button("Open it");
    private final Button showButton = new Button("Show in Finder");

    private final Timeline clock = new Timeline(new KeyFrame(Duration.seconds(1), tick -> showProgress()));
    private MediaType type = MediaType.VIDEO;
    private String progressText = "";
    private long startedAt;
    private MediaGenerator.Media lastResult;
    private MediaType lastResultType;

    @Override
    public void start(Stage stage) {
        stage.setTitle("fal media maker");
        stage.setScene(new Scene(layout(), 640, 800));
        showType(MediaType.VIDEO);
        stage.show();
        loadSavedKey();
        promptField.requestFocus();
    }

    private VBox layout() {
        keyField.setPromptText("Paste your fal API key");
        HBox.setHgrow(keyField, Priority.ALWAYS);
        forgetKey.setOnAction(click -> forgetSavedKey());
        HBox keyRow = new HBox(8, keyField, forgetKey);
        keyRow.setAlignment(Pos.CENTER_LEFT);

        HBox typeRow = new HBox(6);
        for (MediaType choice : MediaType.values()) {
            ToggleButton button = new ToggleButton(choice.label());
            button.setUserData(choice);
            button.setToggleGroup(typeButtons);
            button.setSelected(choice == type);
            button.setMinWidth(90);
            typeRow.getChildren().add(button);
        }
        typeButtons.selectedToggleProperty().addListener((property, previous, selected) -> {
            if (selected == null) {
                previous.setSelected(true);
            } else if (selected.getUserData() != type) {
                showType((MediaType) selected.getUserData());
            }
        });

        promptField.setWrapText(true);
        promptField.setPrefRowCount(4);
        extraField.setPromptText("One per line, for example:\nenable_safety_checker=true");
        extraField.setPrefRowCount(3);
        settingsGrid.setHgap(10);
        settingsGrid.setVgap(8);

        generateButton.setDefaultButton(true);
        generateButton.setOnAction(click -> generate());
        spinner.setVisible(false);
        spinner.setPrefSize(22, 22);
        HBox actionRow = new HBox(10, generateButton, spinner);
        actionRow.setAlignment(Pos.CENTER_LEFT);

        statusLabel.setWrapText(true);
        resultLink.setOnAction(click -> getHostServices().showDocument(lastResult.url()));
        openButton.setOnAction(click -> openResult());
        showButton.setOnAction(click -> open("-R", lastResult.file().toString()));
        HBox resultRow = new HBox(8, openButton, showButton);
        showResult(false);

        VBox root = new VBox(8,
                heading("fal API key"), keyRow, rememberKey,
                heading("What do you want to make?"), typeRow,
                promptHeading, promptField,
                heading("Settings"),
                hint("Leave a box empty to leave that setting out. A different model may use different settings. "
                        + "Video is billed per second, so a longer or sharper video costs more."),
                settingsGrid,
                actionRow, statusLabel, resultLink, resultRow);
        root.setPadding(new Insets(18));
        return root;
    }

    private void showType(MediaType chosen) {
        type = chosen;
        promptHeading.setText(type.question());
        promptField.setPromptText(type.promptHint());
        modelField.setText(type.defaultModel());
        generateButton.setText("Generate " + type.label().toLowerCase());

        settingsGrid.getChildren().clear();
        settingFields.clear();
        int row = 0;
        addRow(row++, "Model", modelField);
        for (MediaType.Setting setting : type.settings()) {
            Control field;
            if (setting.options().isEmpty()) {
                TextField box = new TextField(setting.defaultValue());
                settingFields.put(setting.name(), box::getText);
                field = box;
            } else {
                ComboBox<String> box = choice(setting);
                settingFields.put(setting.name(), () -> setting.valueFor(box.getEditor().getText()));
                field = box;
            }
            addRow(row++, setting.label(), field);
        }
        addRow(row, "Other settings", extraField);
    }

    private void generate() {
        String key = keyField.getText().trim();
        String prompt = promptField.getText().trim();
        String model = modelField.getText().trim();
        if (key.isEmpty()) {
            fail("Paste your fal API key first.");
            return;
        }
        if (prompt.isEmpty()) {
            fail(type == MediaType.SPEECH ? "Type the words to speak first." : "Describe what you want first.");
            return;
        }
        if (model.isEmpty()) {
            fail("The model box is empty.");
            return;
        }
        Map<String, Object> input;
        try {
            input = InputSettings.fromForm(prompt, formSettings(), extraField.getText());
        } catch (FalException e) {
            fail(e.getMessage());
            return;
        }
        String keyWarning = rememberOrForget(key);
        MediaType making = type;
        Path folder = Path.of(System.getProperty("user.home"), making.homeFolder(), "fal-video");

        showResult(false);
        generateButton.setDisable(true);
        spinner.setVisible(true);
        statusLabel.setStyle("");
        startedAt = System.currentTimeMillis();
        progressText = "Sending the request...";
        showProgress();
        clock.setCycleCount(Timeline.INDEFINITE);
        clock.play();

        Thread worker = new Thread(() -> {
            try {
                MediaGenerator.Media media = new MediaGenerator(key, folder)
                        .generate(making, model, input, line -> Platform.runLater(() -> {
                            progressText = line;
                            showProgress();
                        }));
                Platform.runLater(() -> finished(media, making, keyWarning));
            } catch (RuntimeException e) {
                String reason = e instanceof FalException ? e.getMessage() : "Something went wrong: " + e;
                Platform.runLater(() -> {
                    stopWaiting();
                    fail(reason);
                });
            }
        }, "fal-generation");
        worker.setDaemon(true);
        worker.start();
    }

    private Map<String, String> formSettings() {
        Map<String, String> settings = new LinkedHashMap<>();
        settingFields.forEach((name, field) -> settings.put(name, field.get()));
        return settings;
    }

    private String rememberOrForget(String key) {
        try {
            if (rememberKey.isSelected()) {
                keychain.save(key);
                forgetKey.setDisable(false);
            }
            return "";
        } catch (FalException e) {
            return " (" + e.getMessage() + ")";
        }
    }

    private void finished(MediaGenerator.Media media, MediaType made, String keyWarning) {
        stopWaiting();
        lastResult = media;
        lastResultType = made;
        statusLabel.setStyle("");
        statusLabel.setText("Done in " + elapsed() + ". Saved to " + media.file() + keyWarning);
        resultLink.setText(media.url());
        showResult(true);
        openResult();
    }

    private void openResult() {
        String file = lastResult.file().toString();
        if (lastResultType == MediaType.SPEECH) {
            open("-a", "QuickTime Player", file);
        } else {
            open(file);
        }
    }

    private void stopWaiting() {
        clock.stop();
        spinner.setVisible(false);
        generateButton.setDisable(false);
    }

    private void showProgress() {
        statusLabel.setText(progressText + "  " + elapsed());
    }

    private String elapsed() {
        long seconds = (System.currentTimeMillis() - startedAt) / 1000;
        return seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }

    private void fail(String message) {
        statusLabel.setStyle("-fx-text-fill: #b91c1c;");
        statusLabel.setText(message);
    }

    private void showResult(boolean visible) {
        for (Node control : new Node[] {resultLink, openButton, showButton}) {
            control.setVisible(visible);
            control.setManaged(visible);
        }
    }

    private void loadSavedKey() {
        try {
            keychain.load().ifPresentOrElse(key -> {
                keyField.setText(key);
                rememberKey.setSelected(true);
            }, () -> forgetKey.setDisable(true));
        } catch (FalException e) {
            forgetKey.setDisable(true);
        }
    }

    private void forgetSavedKey() {
        try {
            keychain.forget();
            keyField.clear();
            rememberKey.setSelected(false);
            forgetKey.setDisable(true);
            statusLabel.setStyle("");
            statusLabel.setText("The saved key was removed from your Keychain.");
        } catch (FalException e) {
            fail(e.getMessage());
        }
    }

    private void open(String... arguments) {
        String[] command = new String[arguments.length + 1];
        command[0] = "/usr/bin/open";
        System.arraycopy(arguments, 0, command, 1, arguments.length);
        try {
            new ProcessBuilder(command).start();
        } catch (IOException e) {
            fail("Could not open the file: " + e.getMessage());
        }
    }

    private void addRow(int row, String name, Control field) {
        Label label = new Label(name);
        label.setMinWidth(160);
        field.setMaxWidth(Double.MAX_VALUE);
        GridPane.setHgrow(field, Priority.ALWAYS);
        settingsGrid.add(label, 0, row);
        settingsGrid.add(field, 1, row);
    }

    private static ComboBox<String> choice(MediaType.Setting setting) {
        ComboBox<String> box = new ComboBox<>();
        setting.options().forEach(option -> box.getItems().add(setting.shownAs(option)));
        box.setEditable(true);
        box.setValue(setting.shownAs(setting.defaultValue()));
        return box;
    }

    private static Label heading(String text) {
        Label label = new Label(text);
        label.setStyle("-fx-font-weight: bold; -fx-padding: 8 0 0 0;");
        return label;
    }

    private static Label hint(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.setStyle("-fx-text-fill: #6b7280; -fx-font-size: 11px;");
        return label;
    }

    public static void main(String[] args) {
        launch(args);
    }
}
