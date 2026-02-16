package com.tcagent.service;

import com.tcagent.model.SystemMetrics;
import com.tcagent.config.AgentConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import oshi.PlatformEnum;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.GlobalMemory;
import oshi.hardware.HardwareAbstractionLayer;
import oshi.software.os.FileSystem;
import oshi.software.os.OSFileStore;
import oshi.software.os.OperatingSystem;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

@Slf4j
@Service
public class MetricsCollectorService {
    private String hostId;
    private final SystemInfo systemInfo;
    private final HardwareAbstractionLayer hardware;
    private final OperatingSystem operatingSystem;
    private final PlatformEnum platform;
    private final NetworkInfoService networkInfoService;
    private final AgentConfig agentConfig;
    private long[] previousTicks;
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public MetricsCollectorService(NetworkInfoService networkInfoService, AgentConfig agentConfig) {
        this.agentConfig = agentConfig;
        if (agentConfig.hasHostId()) {
            this.hostId = agentConfig.getHostId();
            log.info("Using existing host ID from configuration: {}", this.hostId);
        } else {
            // Generate temporary host ID for metrics collection
            // DO NOT save to config - registration will save it after success
            this.hostId = UUID.randomUUID().toString();
            log.info("Generated temporary host ID for metrics collection: {} (will be saved after successful registration)", this.hostId);
        }
        this.systemInfo = new SystemInfo();
        this.hardware = systemInfo.getHardware();
        this.operatingSystem = systemInfo.getOperatingSystem();
        this.platform = SystemInfo.getCurrentPlatform();
        this.previousTicks = hardware.getProcessor().getSystemCpuLoadTicks();
        this.networkInfoService = networkInfoService;
        log.info("Initialized MetricsCollectorService for host: {} on platform: {}", hostId, platform);
    }

    /**
     * Get the current host ID being used by this service.
     * This may be a temporary ID if registration hasn't completed yet.
     *
     * @return The current host ID
     */
    public String getCurrentHostId() {
        return hostId;
    }
    
    /**
     * Refresh the host ID from configuration.
     * This should be called after successful registration to update from temporary to real host ID.
     */
    public void refreshHostIdFromConfig() {
        if (agentConfig.hasHostId()) {
            String newHostId = agentConfig.getHostId();
            if (!newHostId.equals(this.hostId)) {
                log.info("Updating host ID from {} to {} after successful registration", this.hostId, newHostId);
                this.hostId = newHostId;
            }
        }
    }
    
    public SystemMetrics collectMetrics() {
        try {
            CentralProcessor processor = hardware.getProcessor();
            GlobalMemory memory = hardware.getMemory();
            
            // Calculate CPU usage - using more accurate method
            double cpuUsage = calculateCpuUsage(processor);
            
            // Calculate memory usage
            long totalMemory = memory.getTotal();
            long availableMemory = memory.getAvailable();
            long usedMemory = totalMemory - availableMemory;
            double memoryUsagePercentage = ((double) usedMemory / totalMemory) * 100.0;
            
            // Calculate disk usage with platform-specific handling
            FileSystem fileSystem = operatingSystem.getFileSystem();
            long totalDiskSpace = 0;
            long usedDiskSpace = 0;
            long freeDiskSpace = 0;
            
            for (OSFileStore store : fileSystem.getFileStores()) {
                // Skip special filesystems on Unix-like systems
                if (platform != PlatformEnum.WINDOWS && 
                    (store.getMount().startsWith("/dev") || 
                     store.getMount().startsWith("/sys") || 
                     store.getMount().startsWith("/proc") ||
                     store.getMount().startsWith("/run"))) {
                    continue;
                }
                
                long total = store.getTotalSpace();
                if (total > 0) {  // Only count actual storage devices
                    totalDiskSpace += total;
                    freeDiskSpace += store.getUsableSpace();
                    usedDiskSpace += (total - store.getUsableSpace());
                }
            }
            
            double diskUsagePercentage = totalDiskSpace > 0 ? 
                ((double) usedDiskSpace / totalDiskSpace) * 100.0 : 0.0;

            // Get the number of logical processors
            int logicalProcessorCount = processor.getLogicalProcessorCount();
            
            // Collect network IP addresses
            var localIps = networkInfoService.getLocalIpAddresses();
            var wanIp = networkInfoService.getWanIpAddress();
            
            // Get machine name
            String machineName;
            try {
                machineName = InetAddress.getLocalHost().getHostName();
                log.debug("Collected machine name: {}", machineName);
            } catch (UnknownHostException e) {
                machineName = "unknown-host";
                log.warn("Could not determine machine name, using default: {}", machineName);
            }
            
            log.debug("Collected IP addresses - Local: {}, WAN: {}", localIps, wanIp);

            // Get current time
            Instant now = Instant.now();
            String formattedTime = LocalDateTime.ofInstant(now, ZoneId.systemDefault())
                .format(TIME_FORMATTER);

            return SystemMetrics.builder()
                    .hostId(hostId)
                    .machineName(machineName)
                    .osName(operatingSystem.getFamily())
                    .osVersion(operatingSystem.getVersionInfo().toString())
                    .timestamp(now)
                    .collectionTime(formattedTime)
                    .localIpAddresses(localIps)
                    .wanIpAddress(wanIp)
                    .cpuUsagePercentage(cpuUsage)
                    .availableProcessors(logicalProcessorCount)
                    .totalMemory(totalMemory)
                    .usedMemory(usedMemory)
                    .freeMemory(availableMemory)
                    .memoryUsagePercentage(memoryUsagePercentage)
                    .totalDiskSpace(totalDiskSpace)
                    .usedDiskSpace(usedDiskSpace)
                    .freeDiskSpace(freeDiskSpace)
                    .diskUsagePercentage(diskUsagePercentage)
                    .build();
                    
        } catch (Exception e) {
            log.error("Error collecting system metrics", e);
            throw new RuntimeException("Failed to collect system metrics", e);
        }
    }

    private double calculateCpuUsage(CentralProcessor processor) {
        double cpuUsage;
        try {
            // Get current ticks
            long[] currentTicks = processor.getSystemCpuLoadTicks();
            
            // Calculate CPU usage based on tick differences
            cpuUsage = processor.getSystemCpuLoadBetweenTicks(previousTicks) * 100.0;
            
            // Store current ticks for next calculation
            previousTicks = currentTicks;
            
            // Handle invalid values
            if (Double.isNaN(cpuUsage) || cpuUsage < 0) {
                cpuUsage = 0.0;
            } else if (cpuUsage > 100.0) {
                cpuUsage = 100.0;
            }
        } catch (Exception e) {
            log.warn("Failed to calculate CPU usage using ticks, falling back to system CPU load", e);
            cpuUsage = processor.getSystemCpuLoad(1000) * 100.0;
        }
        return cpuUsage;
    }
} 