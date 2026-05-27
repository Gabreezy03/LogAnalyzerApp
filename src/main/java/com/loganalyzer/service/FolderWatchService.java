package com.loganalyzer.service;

import java.io.File;
import java.nio.file.*;
import java.util.function.Consumer;

public class FolderWatchService {

    private Thread watchThread;
    private volatile boolean running = false;
    private WatchService watchService;

    /**
     * Starts watching the given directory for new or modified .log files.
     * When a .log file change is detected, the newest .log file in the directory
     * is passed to the onNewLogFile consumer.
     *
     * @param directory    the directory Path to watch
     * @param onNewLogFile called with the newest .log File when a change is detected
     */
    public void startWatching(Path directory, Consumer<File> onNewLogFile) {
        stop();
        running = true;

        watchThread = new Thread(() -> {
            try {
                watchService = FileSystems.getDefault().newWatchService();
                directory.register(watchService,
                        StandardWatchEventKinds.ENTRY_CREATE,
                        StandardWatchEventKinds.ENTRY_MODIFY);

                while (running) {
                    WatchKey key;
                    try {
                        key = watchService.poll(2, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                    if (key == null) continue;

                    for (WatchEvent<?> event : key.pollEvents()) {
                        WatchEvent.Kind<?> kind = event.kind();
                        if (kind == StandardWatchEventKinds.OVERFLOW) continue;

                        @SuppressWarnings("unchecked")
                        WatchEvent<Path> pathEvent = (WatchEvent<Path>) event;
                        String name = pathEvent.context().toString().toLowerCase();

                        if (name.endsWith(".log")) {
                            File newest = findNewestLogFile(directory.toFile());
                            if (newest != null) {
                                onNewLogFile.accept(newest);
                            }
                        }
                    }

                    boolean valid = key.reset();
                    if (!valid) break;
                }
            } catch (Exception e) {
                // Watch loop terminated
            } finally {
                try {
                    if (watchService != null) watchService.close();
                } catch (Exception ignored) {}
            }
        }, "folder-watch-thread");

        watchThread.setDaemon(true);
        watchThread.start();
    }

    /**
     * Convenience overload accepting a File directory.
     */
    public void start(File directory, Consumer<File> onNewLogFile, Consumer<String> onLog) {
        stop();
        running = true;

        watchThread = new Thread(() -> {
            try {
                watchService = FileSystems.getDefault().newWatchService();
                Path dirPath = directory.toPath();
                dirPath.register(watchService,
                        StandardWatchEventKinds.ENTRY_CREATE,
                        StandardWatchEventKinds.ENTRY_MODIFY);
                if (onLog != null) onLog.accept("Watching: " + directory.getAbsolutePath());

                while (running) {
                    WatchKey key;
                    try {
                        key = watchService.poll(2, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                    if (key == null) continue;

                    for (WatchEvent<?> event : key.pollEvents()) {
                        WatchEvent.Kind<?> kind = event.kind();
                        if (kind == StandardWatchEventKinds.OVERFLOW) continue;

                        @SuppressWarnings("unchecked")
                        WatchEvent<Path> pathEvent = (WatchEvent<Path>) event;
                        String name = pathEvent.context().toString().toLowerCase();

                        if (name.endsWith(".log")) {
                            File newest = findNewestLogFile(directory);
                            if (newest != null) {
                                if (onLog != null) onLog.accept("Detected: " + newest.getName());
                                onNewLogFile.accept(newest);
                            }
                        }
                    }

                    boolean valid = key.reset();
                    if (!valid) break;
                }
            } catch (Exception e) {
                if (running && onLog != null) {
                    onLog.accept("Watch error: " + e.getMessage());
                }
            } finally {
                try {
                    if (watchService != null) watchService.close();
                } catch (Exception ignored) {}
            }
        }, "folder-watch-thread");

        watchThread.setDaemon(true);
        watchThread.start();
    }

    /**
     * Stops the watch thread and closes the WatchService.
     */
    public void stop() {
        running = false;
        try {
            if (watchService != null) {
                watchService.close();
                watchService = null;
            }
        } catch (Exception ignored) {}
        if (watchThread != null) {
            watchThread.interrupt();
            watchThread = null;
        }
    }

    public boolean isRunning() {
        return running;
    }

    /**
     * Returns the newest .log file in the given directory by lastModified timestamp.
     */
    private File findNewestLogFile(File directory) {
        File[] logs = directory.listFiles((dir, name) -> name.toLowerCase().endsWith(".log"));
        if (logs == null || logs.length == 0) return null;
        File newest = logs[0];
        for (File f : logs) {
            if (f.lastModified() > newest.lastModified()) {
                newest = f;
            }
        }
        return newest;
    }
}
