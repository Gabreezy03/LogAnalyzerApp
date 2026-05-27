package com.loganalyzer;

import com.loganalyzer.controller.MainController;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class App extends Application {

    private static final Logger log = LoggerFactory.getLogger(App.class);

    @Override
    public void start(Stage stage) {
        log.info("=== Log Analyzer Pro starting ===");
        log.info("Java version : {}", System.getProperty("java.version"));
        log.info("JavaFX version: {}", System.getProperty("javafx.version"));
        log.info("OS           : {}", System.getProperty("os.name"));
        log.info("User home    : {}", System.getProperty("user.home"));

        try {
            log.info("Loading main.fxml...");
            FXMLLoader fxmlLoader = new FXMLLoader(App.class.getResource("main.fxml"));

            if (fxmlLoader.getLocation() == null) {
                throw new IOException("main.fxml not found on classpath at com/loganalyzer/main.fxml");
            }

            Scene scene = new Scene(fxmlLoader.load(), 1100, 750);
            log.info("Scene created successfully");

            stage.setTitle("Log Analyzer Pro");
            stage.setScene(scene);
            stage.setMinWidth(1100);
            stage.setMinHeight(750);

            // Window icon
            try {
                Image icon = new Image(App.class.getResourceAsStream("sxi_logo.png"));
                stage.getIcons().add(icon);
            } catch (Exception ignored) {}

            MainController controller = fxmlLoader.getController();
            if (controller == null) {
                throw new IllegalStateException("MainController is null — check fx:controller in main.fxml");
            }
            controller.setStage(stage);
            log.info("MainController initialised");

            stage.show();
            log.info("Stage shown — application ready");

        } catch (Exception e) {
            log.error("FATAL: Application failed to start", e);
            writeCrashReport(e);
            showErrorAlert(e);
        }
    }

    /** Writes a crash report next to the log file so users can find it easily */
    private void writeCrashReport(Exception e) {
        try {
            Path logDir = Paths.get(System.getProperty("user.home"), "LogAnalyzerPro", "logs");
            Files.createDirectories(logDir);
            File crash = logDir.resolve("crash-report.txt").toFile();

            StringWriter sw = new StringWriter();
            e.printStackTrace(new PrintWriter(sw));

            Files.writeString(crash.toPath(),
                    "=== Log Analyzer Pro Crash Report ===\n" +
                    "Java    : " + System.getProperty("java.version") + "\n" +
                    "OS      : " + System.getProperty("os.name") + "\n" +
                    "Message : " + e.getMessage() + "\n\n" +
                    sw);

            log.info("Crash report written to: {}", crash.getAbsolutePath());
        } catch (IOException ex) {
            log.error("Could not write crash report", ex);
        }
    }

    /** Shows a basic error dialog so the user knows something went wrong */
    private void showErrorAlert(Exception e) {
        try {
            javafx.scene.control.Alert alert = new javafx.scene.control.Alert(
                    javafx.scene.control.Alert.AlertType.ERROR);
            alert.setTitle("Log Analyzer Pro — Startup Error");
            alert.setHeaderText("The application failed to start.");
            alert.setContentText(
                    e.getMessage() + "\n\n" +
                    "A crash report has been saved to:\n" +
                    System.getProperty("user.home") + "\\LogAnalyzerPro\\logs\\crash-report.txt");
            alert.showAndWait();
        } catch (Exception ignored) {}
        Platform.exit();
    }

    public static void main(String[] args) {
        log.info("main() called — launching JavaFX");
        try {
            launch(args);
        } catch (Exception e) {
            log.error("Unhandled exception in main()", e);
        }
    }
}
