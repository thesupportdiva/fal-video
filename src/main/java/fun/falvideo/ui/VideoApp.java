package fun.falvideo.ui;

import fun.falvideo.FalException;
import fun.falvideo.KeychainStore;
import fun.falvideo.VideoGenerator;
import fun.falvideo.VideoSettings;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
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

public class VideoApp extends Application {

    private static final Path VIDEO_FOLDER = Path.of(System.getProperty("user.home"), "Movies", "fal-video");

    private final KeychainStore keychain = new KeychainStore("fal-video");

    private final PasswordField keyField = new PasswordField();
    private final CheckBox rememberKey = new CheckBox("Remember in my Keychain");
    private final Button forgetKey = new Button("Forget");
    private final TextArea promptField = new TextArea();
    private final TextField modelField = new TextField(VideoSettings.DEFAULT_MODEL);
    private final TextField durationField = new TextField("5");
    private final ComboBox<String> resolutionField = choice("768P", "480P", "768P", "1080P");
    private final ComboBox<String> aspectField = choice("16:9", "21:9", "16:9", "4:3", "1:1", "3:4", "9:16");
    private final ComboBox<String> expansionField = choice("balanced", "disabled", "balanced", "quality");
    private final TextField seedField = new TextField();
    private final TextArea extraField = new TextArea();
    private final Button generateButton = new Button("Generate video");
    private final ProgressIndicator spinner = new ProgressIndicator();
    private final Label statusLabel = new Label("Ready.");
    private final Hyperlink videoLink = new Hyperlink();
    private final Button playButton = new Button("Play video");
    private final Button showButton = new Button("Show in Finder");

    private final Timeline clock = new Timeline(new KeyFrame(Duration.seconds(1), tick -> showProgress()));
    private String progressText = "";
    private long startedAt;
    private VideoGenerator.Video lastVideo;

    @Override
    public void start(Stage stage) {
        stage.setTitle("fal video maker");
        stage.setScene(new Scene(layout(), 640, 760));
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

        promptField.setPromptText("Describe the video, for example: a red fox running through snow");
        promptField.setWrapText(true);
        promptField.setPrefRowCount(4);

        seedField.setPromptText("empty = random");
        extraField.setPromptText("One per line, for example:\nenable_safety_checker=true");
        extraField.setPrefRowCount(3);

        GridPane settings = new GridPane();
        settings.setHgap(10);
        settings.setVgap(8);
        addSetting(settings, 0, "Model", modelField);
        addSetting(settings, 1, "Length in seconds", durationField);
        addSetting(settings, 2, "Resolution", resolutionField);
        addSetting(settings, 3, "Shape (aspect ratio)", aspectField);
        addSetting(settings, 4, "Prompt rewriting", expansionField);
        addSetting(settings, 5, "Seed", seedField);
        addSetting(settings, 6, "Other settings", extraField);

        generateButton.setDefaultButton(true);
        generateButton.setOnAction(click -> generate());
        spinner.setVisible(false);
        spinner.setPrefSize(22, 22);
        HBox actionRow = new HBox(10, generateButton, spinner);
        actionRow.setAlignment(Pos.CENTER_LEFT);

        statusLabel.setWrapText(true);
        videoLink.setOnAction(click -> getHostServices().showDocument(lastVideo.url()));
        playButton.setOnAction(click -> open(lastVideo.file().toString()));
        showButton.setOnAction(click -> open("-R", lastVideo.file().toString()));
        HBox resultRow = new HBox(8, playButton, showButton);
        showResult(false);

        VBox root = new VBox(8,
                heading("fal API key"), keyRow, rememberKey,
                heading("What should the video show?"), promptField,
                heading("Video settings"),
                hint("Leave a box empty to leave that setting out. A different model may use different settings."),
                settings,
                actionRow, statusLabel, videoLink, resultRow);
        root.setPadding(new Insets(18));
        return root;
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
            fail("Describe the video you want first.");
            return;
        }
        if (model.isEmpty()) {
            fail("The model box is empty.");
            return;
        }
        Map<String, Object> input;
        try {
            input = VideoSettings.fromForm(prompt, formSettings(), extraField.getText());
        } catch (FalException e) {
            fail(e.getMessage());
            return;
        }
        String keyWarning = rememberOrForget(key);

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
                VideoGenerator.Video video = new VideoGenerator(key, VIDEO_FOLDER)
                        .generate(model, input, line -> Platform.runLater(() -> {
                            progressText = line;
                            showProgress();
                        }));
                Platform.runLater(() -> finished(video, keyWarning));
            } catch (RuntimeException e) {
                String reason = e instanceof FalException ? e.getMessage() : "Something went wrong: " + e;
                Platform.runLater(() -> {
                    stopWaiting();
                    fail(reason);
                });
            }
        }, "fal-video-generation");
        worker.setDaemon(true);
        worker.start();
    }

    private Map<String, String> formSettings() {
        Map<String, String> settings = new LinkedHashMap<>();
        settings.put("duration", durationField.getText());
        settings.put("resolution", resolutionField.getEditor().getText());
        settings.put("aspect_ratio", aspectField.getEditor().getText());
        settings.put("prompt_expansion_mode", expansionField.getEditor().getText());
        settings.put("seed", seedField.getText());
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

    private void finished(VideoGenerator.Video video, String keyWarning) {
        stopWaiting();
        lastVideo = video;
        statusLabel.setStyle("");
        statusLabel.setText("Done in " + elapsed() + ". Saved to " + video.file() + keyWarning);
        videoLink.setText(video.url());
        showResult(true);
        open(video.file().toString());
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
        for (var control : new javafx.scene.Node[] {videoLink, playButton, showButton}) {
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
            fail("Could not open the video: " + e.getMessage());
        }
    }

    private static void addSetting(GridPane grid, int row, String name, javafx.scene.control.Control field) {
        Label label = new Label(name);
        label.setMinWidth(150);
        field.setMaxWidth(Double.MAX_VALUE);
        GridPane.setHgrow(field, Priority.ALWAYS);
        grid.add(label, 0, row);
        grid.add(field, 1, row);
    }

    private static ComboBox<String> choice(String selected, String... options) {
        ComboBox<String> box = new ComboBox<>();
        box.getItems().addAll(options);
        box.setEditable(true);
        box.setValue(selected);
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
