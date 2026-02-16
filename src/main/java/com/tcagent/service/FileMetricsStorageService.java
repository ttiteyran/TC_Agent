package com.tcagent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tcagent.model.SystemMetrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import jakarta.annotation.PostConstruct;

import java.io.*;
import java.net.InetAddress;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Arrays;

@Slf4j
@Service
@RequiredArgsConstructor
public class FileMetricsStorageService {
    private final ObjectMapper objectMapper;
    private static final String METRICS_DIR = "metrics";
    private static final DateTimeFormatter FILE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private Path metricsPath;

    @PostConstruct
    public void init() {
        try {
            // Create metrics directory in the execution directory
            metricsPath = Paths.get(METRICS_DIR).toAbsolutePath();
            Files.createDirectories(metricsPath);
            log.info("Initialized FileMetricsStorageService. Metrics will be stored in: {}", metricsPath);

            // Test write permissions
            Path testFile = metricsPath.resolve("test.tmp");
            try {
                Files.writeString(testFile, "test");
                Files.delete(testFile);
                log.debug("Successfully verified write permissions to metrics directory");
            } catch (IOException e) {
                log.error("Failed to write test file to metrics directory: {}", metricsPath);
                throw new RuntimeException("No write permissions to metrics directory", e);
            }
        } catch (IOException e) {
            log.error("Failed to create metrics directory at {}", metricsPath, e);
            throw new RuntimeException("Failed to initialize FileMetricsStorageService", e);
        }
    }

    public void storeMetrics(List<SystemMetrics> metrics) {
        if (metrics == null || metrics.isEmpty()) {
            log.debug("No metrics to store");
            return;
        }

        Path filePath = null;
        try {
            // Ensure metrics directory exists
            if (!Files.exists(metricsPath)) {
                log.info("Metrics directory does not exist, creating at: {}", metricsPath);
                Files.createDirectories(metricsPath);
            }

            // Get computer name
            String computerName = InetAddress.getLocalHost().getHostName();
            
            // Create filename with computer name and current datetime
            String filename = String.format("usage_metrics_%s_%s.json",
                    computerName,
                    LocalDateTime.now().format(FILE_DATE_FORMAT));

            filePath = metricsPath.resolve(filename);
            log.debug("Attempting to write metrics to file: {}", filePath);

            // Write metrics to a temporary file first
            Path tempFile = Files.createTempFile(metricsPath, "metrics_", ".tmp");
            try {
                objectMapper.writerWithDefaultPrettyPrinter()
                        .writeValue(tempFile.toFile(), metrics);

                // Atomically move the temp file to the target location
                Files.move(tempFile, filePath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                // Clean up temp file if it still exists
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException e) {
                    log.warn("Failed to delete temporary file: {}", tempFile);
                }
            }

            // Verify file was created and has content
            if (Files.exists(filePath) && Files.size(filePath) > 0) {
                log.info("Successfully wrote {} metrics to file: {}", metrics.size(), filePath);
            } else {
                throw new IOException("File was not created or is empty: " + filePath);
            }
            
            // Clean up old files (keep last 100 files)
            cleanupOldFiles();
        } catch (Exception e) {
            log.error("Failed to write metrics to file: {}", filePath, e);
            throw new RuntimeException("Failed to store metrics", e);
        }
    }

    private void cleanupOldFiles() {
        try {
            File metricsDir = metricsPath.toFile();
            if (!metricsDir.exists() || !metricsDir.isDirectory()) {
                log.warn("Metrics directory does not exist or is not a directory: {}", metricsPath);
                return;
            }

            File[] files = metricsDir.listFiles((dir, name) -> name.endsWith(".json"));
            if (files == null) {
                log.warn("Unable to list files in metrics directory: {}", metricsPath);
                return;
            }

            if (files.length > 100) {
                // Sort files by last modified time
                Arrays.sort(files, (f1, f2) -> Long.compare(f2.lastModified(), f1.lastModified()));
                
                // Delete oldest files
                for (int i = 100; i < files.length; i++) {
                    File file = files[i];
                    try {
                        if (file.delete()) {
                            log.debug("Deleted old metrics file: {}", file.getName());
                        } else {
                            log.warn("Failed to delete old metrics file: {}", file.getName());
                        }
                    } catch (Exception e) {
                        log.warn("Error deleting old metrics file: {}", file.getName(), e);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to cleanup old metrics files", e);
        }
    }
} 