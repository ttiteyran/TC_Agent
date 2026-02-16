package com.tcagent.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;

/**
 * Manages the agent's configuration file, which stores persistent data such as the hostId.
 */
@Slf4j
@Component
public class AgentConfig {

    private static final String CONFIG_DIRECTORY = ".tcagent";
    private static final String CONFIG_FILENAME = "agent-config.json";
    
    private final ObjectMapper objectMapper;
    private final Path configFilePath;
    private String configBaseDir = "";
    
    /**
     * Configuration data that will be stored in the config file.
     */
    @Data
    public static class ConfigData {
        private String hostId;
    }
    
    private ConfigData configData;
    
    @Autowired
    public AgentConfig(ObjectMapper objectMapper) {
        // Use the injected ObjectMapper with JavaTimeModule already registered
        this.objectMapper = objectMapper;
        log.info("AgentConfig: ObjectMapper instance: {}", objectMapper.getClass().getName());
        
        // Try user home directory first
        String userHome = System.getProperty("user.home");
        log.info("AgentConfig: User home directory: {}", userHome);
        
        // Try to create config dir in user home
        Path userHomeConfigDir = Paths.get(userHome, CONFIG_DIRECTORY);
        log.info("AgentConfig: User home config directory path: {}", userHomeConfigDir.toAbsolutePath());
        
        Path configDir;
        boolean userHomeAccessible = false;
        
        try {
            if (!Files.exists(userHomeConfigDir)) {
                Files.createDirectories(userHomeConfigDir);
                log.info("Created agent configuration directory in user home: {}", userHomeConfigDir);
            }
            
            // Test if we can write to this directory
            Path testFile = userHomeConfigDir.resolve("test.tmp");
            Files.write(testFile, "test".getBytes());
            Files.delete(testFile);
            
            configDir = userHomeConfigDir;
            userHomeAccessible = true;
            configBaseDir = userHome;
            log.info("Using user home directory for configuration");
        } catch (IOException e) {
            log.warn("Could not use user home directory ({}), will try current working directory", e.getMessage());
            
            // Fallback to current working directory
            String currentDir = System.getProperty("user.dir");
            log.info("AgentConfig: Current working directory: {}", currentDir);
            
            configDir = Paths.get(currentDir, CONFIG_DIRECTORY);
            try {
                if (!Files.exists(configDir)) {
                    Files.createDirectories(configDir);
                    log.info("Created agent configuration directory in current working dir: {}", configDir);
                }
                configBaseDir = currentDir;
                log.info("Using current working directory for configuration");
            } catch (IOException e2) {
                log.error("Failed to create config directory in current working dir: {}", e2.getMessage());
                log.error("Stack trace:", e2);
                
                // Last resort - use a temporary directory
                try {
                    Path tempDir = Files.createTempDirectory("tcagent");
                    configDir = tempDir.resolve(CONFIG_DIRECTORY);
                    Files.createDirectories(configDir);
                    configBaseDir = tempDir.toString();
                    log.info("Using temporary directory for configuration: {}", tempDir);
                } catch (IOException e3) {
                    log.error("Failed to create temporary directory for config: {}", e3.getMessage());
                    // We're out of options, just use what we have and let it fail later if needed
                    configBaseDir = userHome;
                    log.error("Out of options, defaulting back to user home and hoping for the best");
                }
            }
        }
        
        // Display directory permissions if available
        try {
            log.info("AgentConfig: Directory readable: {}, writable: {}, executable: {}", 
                     Files.isReadable(configDir), Files.isWritable(configDir), Files.isExecutable(configDir));
        } catch (Exception e) {
            log.warn("Could not check directory permissions: {}", e.getMessage());
        }
        
        this.configFilePath = configDir.resolve(CONFIG_FILENAME);
        log.info("AgentConfig: Full config file path: {}", configFilePath.toAbsolutePath());
        
        this.configData = loadConfig();
        
        // Validate and log the config file state
        logConfigFileState();
        
        // Add debug logging to show if host ID was loaded
        if (this.configData.getHostId() != null) {
            log.info("Loaded existing host ID from config: {}", this.configData.getHostId());
        } else {
            log.info("No existing host ID found in config");
        }
    }
    
    /**
     * Log the current state of the configuration file
     */
    private void logConfigFileState() {
        if (Files.exists(configFilePath)) {
            try {
                BasicFileAttributes attrs = Files.readAttributes(configFilePath, BasicFileAttributes.class);
                log.info("Config file exists - Size: {}, Created: {}, Last Modified: {}", 
                         attrs.size(), attrs.creationTime(), attrs.lastModifiedTime());
                
                log.info("Config file permissions - Readable: {}, Writable: {}", 
                         Files.isReadable(configFilePath), Files.isWritable(configFilePath));
                
                // Read and log file contents
                String content = new String(Files.readAllBytes(configFilePath));
                log.info("Config file content: {}", content);
            } catch (IOException e) {
                log.warn("Could not read config file attributes: {}", e.getMessage());
            }
        } else {
            log.info("Config file does not exist yet");
        }
    }
    
    /**
     * Load the configuration from the config file.
     * If the file doesn't exist or cannot be read, returns a new empty config.
     *
     * @return The loaded configuration data
     */
    private ConfigData loadConfig() {
        if (Files.exists(configFilePath)) {
            try {
                log.info("Loading agent configuration from: {}", configFilePath);
                ConfigData loaded = objectMapper.readValue(configFilePath.toFile(), ConfigData.class);
                log.info("Successfully loaded configuration: hostId={}", loaded.getHostId());
                return loaded;
            } catch (IOException e) {
                log.warn("Failed to load agent configuration: {}", e.getMessage());
                // Log the complete error stack trace at debug level
                log.error("Full error details:", e);
            }
        } else {
            log.info("No existing configuration file found at: {}", configFilePath);
        }
        
        log.info("Creating new empty configuration");
        return new ConfigData();
    }
    
    /**
     * Save the configuration to the config file.
     *
     * @return true if saved successfully, false otherwise
     */
    public boolean saveConfig() {
        try {
            log.info("Saving agent configuration to: {}", configFilePath);
            objectMapper.writeValue(configFilePath.toFile(), configData);
            log.info("Successfully saved host ID: {}", configData.getHostId());
            
            // Verify file was written correctly
            if (Files.exists(configFilePath)) {
                String content = new String(Files.readAllBytes(configFilePath));
                log.info("Verified saved config file content: {}", content);
                
                // Ensure file is readable
                if (!Files.isReadable(configFilePath)) {
                    log.error("Config file is not readable after saving!");
                    return false;
                }
                
                return true;
            } else {
                log.error("Failed to save configuration: File doesn't exist after write operation");
                return false;
            }
        } catch (IOException e) {
            log.error("Failed to save agent configuration: {}", e.getMessage());
            // Log the complete error stack trace at debug level
            log.error("Full error details:", e);
            return false;
        }
    }
    
    /**
     * Get the host ID from the configuration.
     *
     * @return The host ID, or null if not set
     */
    public String getHostId() {
        return configData.getHostId();
    }
    
    /**
     * Set the host ID in the configuration and save it.
     *
     * @param hostId The host ID to set
     * @return true if saved successfully, false otherwise
     */
    public boolean setHostId(String hostId) {
        log.info("Setting host ID to: {} (previous value: {})", hostId, configData.getHostId());
        configData.setHostId(hostId);
        return saveConfig();
    }
    
    /**
     * Check if the host ID is set in the configuration.
     *
     * @return true if the host ID is set, false otherwise
     */
    public boolean hasHostId() {
        boolean hasId = configData.getHostId() != null && !configData.getHostId().isEmpty();
        log.info("Checking if host ID exists: {} (value: {})", hasId, configData.getHostId());
        return hasId;
    }
    
    /**
     * Get the configuration base directory being used
     *
     * @return The base directory path
     */
    public String getConfigBaseDir() {
        return configBaseDir;
    }
} 