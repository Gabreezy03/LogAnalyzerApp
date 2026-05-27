package com.loganalyzer.service;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Monitors multiple directories simultaneously using a single WatchService thread.
 * Directories can be added or removed while the service is running.
 */
public class MultiDirectoryWatchService {

    private WatchService watchService;
    private Thread watchThread;
    private volatile boolean running = false;

    private final Map<WatchKey, Path> keyToDir = new ConcurrentHashMap<>();
    private final Map<Path, WatchKey> dirToKey = new ConcurrentHashMap<>();

    private BiConsumer<Path, File> onFileChanged;
    private Consumer<String> onLog;

    // ── Lifecycle ────────────────────────────────────────────────────────────────

    public synchronized void start(BiConsumer<Path, File> onFileChanged, Consumer<String> onLog) {
        if (running) stop();
        this.onFileChanged = onFileChanged;
        this.onLog = onLog;
        running = true;

        try {
            watchService = FileSystems.getDefault().newWatchService();
        } catch (IOException e) {
            log("Failed to create WatchService: " + e.getMessage());
            running = false;
            return;
        }

        watchThread = new Thread(this::watchLoop, "multi-dir-watch-thread");
        watchThread.setDaemon(true);
        watchThread.start();
        log("Watch service started.");
    }

    public synchronized void stop() {
        running = false;
        keyToDir.clear();
        dirToKey.clear();
        try {
            if (watchService != null) {
                watchService.close();
                watchService = null;
            }
        } catch (IOException ignored) {}
        if (watchThread != null) {
            watchThread.interrupt();
            watchThread = null;
        }
        log("Watch service stopped.");
    }

    public boolean isRunning() {
        return running;
    }

    // ── Directory management (safe to call while running) ────────────────────────

    public synchronized void addDirectory(Path directory) {
        if (!running || watchService == null) return;
        if (dirToKey.containsKey(directory)) {
            log("Already watching: " + directory);
            return;
        }
        try {
            WatchKey key = directory.register(watchService,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY);
            keyToDir.put(key, directory);
            dirToKey.put(directory, key);
            log("Now watching: " + directory);
        } catch (IOException e) {
            log("Cannot watch " + directory + ": " + e.getMessage());
        }
    }

    public synchronized void removeDirectory(Path directory) {
        WatchKey key = dirToKey.remove(directory);
        if (key != null) {
            key.cancel();
            keyToDir.remove(key);
            log("Stopped watching: " + directory);
        }
    }

    public Set<Path> getWatchedDirectories() {
        return Collections.unmodifiableSet(dirToKey.keySet());
    }

    // ── Watch loop ───────────────────────────────────────────────────────────────

    private void watchLoop() {
        while (running) {
            WatchKey key;
            try {
                key = watchService.poll(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (ClosedWatchServiceException e) {
                break;
            }
            if (key == null) continue;

            Path dir = keyToDir.get(key);
            if (dir == null) {
                key.reset();
                continue;
            }

            for (WatchEvent<?> event : key.pollEvents()) {
                if (event.kind() == StandardWatchEventKinds.OVERFLOW) continue;

                @SuppressWarnings("unchecked")
                WatchEvent<Path> pathEvent = (WatchEvent<Path>) event;
                String name = pathEvent.context().toString().toLowerCase();

                if (name.endsWith(".log") || name.endsWith(".txt")) {
                    File changed = dir.resolve(pathEvent.context()).toFile();
                    log("Change detected: " + changed.getName() + " in " + dir.getFileName());
                    if (onFileChanged != null) {
                        onFileChanged.accept(dir, changed);
                    }
                }
            }

            if (!key.reset()) {
                Path gone = keyToDir.remove(key);
                if (gone != null) {
                    dirToKey.remove(gone);
                    log("Directory no longer accessible: " + gone);
                }
            }
        }
    }

    private void log(String msg) {
        if (onLog != null) onLog.accept(msg);
    }
}
