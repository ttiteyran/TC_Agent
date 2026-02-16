package com.tcagent.service;

import com.tcagent.config.AgentConfig;
import com.tcagent.config.AgentProperties;
import com.tcagent.model.SystemMetrics;
import com.tcagent.model.VmRegistrationResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import jakarta.annotation.PostConstruct;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

@Slf4j
@Service
@RequiredArgsConstructor
public class MetricsSenderService {
    private final MetricsCollectorService metricsCollectorService;
    private final FileMetricsStorageService fileMetricsStorageService;
    private final ServerUrlResolverService serverUrlResolverService;
    private final AgentProperties agentProperties;
    private final AgentConfig agentConfig;
    private final RegistrationService registrationService;
    private final RestTemplate restTemplate;
    private final BlockingQueue<SystemMetrics> metricsQueue = new LinkedBlockingQueue<>();
    
    // Constants for metric types
    public static final String METRIC_TYPE_ALERT = "alert";
    public static final String METRIC_TYPE_PERIODIC = "periodic";

    @PostConstruct
    public void init() {
        log.info("Initializing MetricsSenderService with collection interval: {} ms", 
                agentProperties.getMetrics().getCollectionInterval());
        
        if (agentProperties.getDevelopmentMode().isEnabled()) {
            log.info("Development mode is ENABLED - metrics will be written to files ONLY");
        } else {
            log.info("Development mode is DISABLED - metrics will be sent to server at: {}", 
                    serverUrlResolverService.getFullServerUrl());
            
            // Log authentication status
            if (serverUrlResolverService.getAuthToken().isPresent()) {
                log.info("Authentication is configured for metrics transmission");
            } else {
                log.warn("No authentication token configured - metrics will be sent without authentication");
            }
        }
    }

    /**
     * Ensure VM is registered before collecting metrics.
     * Attempts fallback registration if needed.
     * @return true if VM is registered (or registration succeeded), false if registration failed
     */
    private boolean ensureVmRegistration() {
        if (!agentConfig.hasHostId()) {
            log.info("No host ID found in config, attempting fallback VM registration before collecting metrics...");
            
            try {
                // Use the temporary host ID from MetricsCollectorService for registration
                String temporaryHostId = metricsCollectorService.getCurrentHostId();
                log.info("Using temporary host ID for fallback registration: {}", temporaryHostId);
                
                VmRegistrationResponse response = registrationService.registerVm(temporaryHostId);
                
                if (response != null && response.getHostId() != null) {
                    boolean saved = agentConfig.setHostId(response.getHostId());
                    if (saved) {
                        log.info("Fallback VM registration successful, host ID saved: {}", response.getHostId());
                        // Update MetricsCollectorService to use the new host ID
                        metricsCollectorService.refreshHostIdFromConfig();
                        return true;
                    } else {
                        log.warn("Fallback VM registration successful but failed to save host ID");
                        return false;
                    }
                } else {
                    log.error("Fallback VM registration failed: response or hostId is null");
                    return false;
                }
            } catch (Exception e) {
                log.error("Fallback VM registration failed: {}", e.getMessage());
                return false;
            }
        }
        return true; // Already registered
    }
    
    /**
     * Scheduled method that collects metrics when any threshold is exceeded (CPU, RAM, Disk >= 80%)
     * Sets the type to "alert" when thresholds are exceeded
     */
    @Scheduled(fixedDelayString = "${agent.metrics.collection-interval}")
    public void collectHighResourceMetrics() {
        long startTime = System.currentTimeMillis();
        log.debug("Starting high resource metrics check...");
        
        // Ensure VM is registered before collecting metrics
        if (!ensureVmRegistration()) {
            log.warn("VM registration failed, skipping metrics collection");
            return;
        }
        
        try {
            SystemMetrics metrics = metricsCollectorService.collectMetrics();
            
            // Check if any resource usage is high
            boolean isHighResourceUsage = metrics.getCpuUsagePercentage() >= 80.0 ||
                                          metrics.getDiskUsagePercentage() >= 80.0 ||
                                          metrics.getMemoryUsagePercentage() >= 80.0;
            
            if (isHighResourceUsage) {
                // This is an alert metric
                metrics.setType(METRIC_TYPE_ALERT);
                
                log.info("High resource usage detected - CPU: {}%, Disk: {}%, RAM: {}%", 
                       String.format("%.2f", metrics.getCpuUsagePercentage()),
                       String.format("%.2f", metrics.getDiskUsagePercentage()),
                       String.format("%.2f", metrics.getMemoryUsagePercentage()));
                        
                metricsQueue.offer(metrics);
                long duration = System.currentTimeMillis() - startTime;
                log.debug("Collected and queued alert metrics for host: {} in {} ms", metrics.getHostId(), duration);
            } else {
                log.debug("Resource usage below threshold - CPU: {}%, Disk: {}%, RAM: {}% - not sending metrics", 
                       String.format("%.2f", metrics.getCpuUsagePercentage()),
                       String.format("%.2f", metrics.getDiskUsagePercentage()),
                       String.format("%.2f", metrics.getMemoryUsagePercentage()));
            }
        } catch (Exception e) {
            log.error("Failed to collect high resource metrics", e);
        }
    }
    
    /**
     * Scheduled method that collects metrics every 10 minutes regardless of resource usage
     * Always sets the type to "periodic" but also creates an "alert" type clone when thresholds are exceeded
     */
    @Scheduled(fixedRate = 600000) // 10 minutes = 600,000 ms
    public void collectPeriodicMetrics() {
        long startTime = System.currentTimeMillis();
        log.debug("Starting periodic metrics collection...");
        
        // Ensure VM is registered before collecting metrics
        if (!ensureVmRegistration()) {
            log.warn("VM registration failed, skipping periodic metrics collection");
            return;
        }
        
        try {
            SystemMetrics metrics = metricsCollectorService.collectMetrics();
            
            // Always mark the original metrics as periodic
            metrics.setType(METRIC_TYPE_PERIODIC);
            
            // Check if any resource usage is high
            boolean isHighResourceUsage = metrics.getCpuUsagePercentage() >= 80.0 ||
                                          metrics.getDiskUsagePercentage() >= 80.0 ||
                                          metrics.getMemoryUsagePercentage() >= 80.0;
            
            // Queue the periodic metrics
            metricsQueue.offer(metrics);
            
            if (isHighResourceUsage) {
                // Create a clone of the metrics object with type "alert"
                SystemMetrics alertMetrics = cloneWithAlertType(metrics);
                
                log.info("Periodic collection detected high resource usage - CPU: {}%, Disk: {}%, RAM: {}% - creating additional alert metric", 
                       String.format("%.2f", metrics.getCpuUsagePercentage()),
                       String.format("%.2f", metrics.getDiskUsagePercentage()),
                       String.format("%.2f", metrics.getMemoryUsagePercentage()));
                
                // Queue the alert metrics as well
                metricsQueue.offer(alertMetrics);
                
                long duration = System.currentTimeMillis() - startTime;
                log.debug("Collected and queued both periodic and alert metrics for host: {} in {} ms", 
                        metrics.getHostId(), duration);
            } else {
                log.info("Periodic metrics collection (10-minute interval) - CPU: {}%, Disk: {}%, RAM: {}%", 
                       String.format("%.2f", metrics.getCpuUsagePercentage()),
                       String.format("%.2f", metrics.getDiskUsagePercentage()),
                       String.format("%.2f", metrics.getMemoryUsagePercentage()));
                
                long duration = System.currentTimeMillis() - startTime;
                log.debug("Collected and queued periodic metrics for host: {} in {} ms", 
                        metrics.getHostId(), duration);
            }
        } catch (Exception e) {
            log.error("Failed to collect periodic metrics", e);
        }
    }

    @Scheduled(fixedRate = 5000) // Process queue every 5 seconds
    public void sendQueuedMetrics() {
        List<SystemMetrics> batchMetrics = new ArrayList<>();
        int batchSize = agentProperties.getMetrics().getBatchSize();
        
        // Try to drain the queue with a timeout to avoid blocking too long
        metricsQueue.drainTo(batchMetrics, batchSize);
        
        if (!batchMetrics.isEmpty()) {
            log.debug("Processing batch of {} metrics", batchMetrics.size());
            
            // Always store metrics in file first
            try {
                fileMetricsStorageService.storeMetrics(batchMetrics);
                log.debug("Successfully stored {} metrics to file", batchMetrics.size());
            } catch (Exception e) {
                log.error("Failed to store metrics to file", e);
            }
            
            // Only attempt to send to server if not in development mode
            if (!agentProperties.getDevelopmentMode().isEnabled()) {
                // Check if the server is healthy before attempting to send
                // if (serverUrlResolverService.isServerHealthy()) {
                    // Then try to send to server
                    try {
                        sendMetricsBatch(batchMetrics);
                    } catch (Exception e) {
                        log.warn("Failed to send metrics to server (metrics are saved to file): {}", e.getMessage());
                    }
               /* } else {
                    log.warn("Management server is not healthy, skipping metrics transmission (metrics are saved to file)");
                } */
            } else {
                log.debug("Development mode enabled - skipping sending metrics to server");
            }
        }
    }

    @Retryable(
        value = {Exception.class},
        maxAttemptsExpression = "#{@agentProperties.retry.maxAttempts}",
        backoff = @Backoff(
            delayExpression = "#{@agentProperties.retry.initialInterval}",
            multiplierExpression = "#{@agentProperties.retry.multiplier}"
        )
    )
    private void sendMetricsBatch(List<SystemMetrics> metrics) {
        String url = serverUrlResolverService.getFullServerUrl();
        
        log.debug("Sending {} metrics to management server at: {}", metrics.size(), url);
        
        try {
            // Create headers with authentication if available
            HttpHeaders headers = new HttpHeaders();
            headers.set("Content-Type", "application/json");
            headers.set("User-Agent", "TC-Agent/" + getClass().getPackage().getImplementationVersion());
            
            // Add authentication token if available
            serverUrlResolverService.getAuthToken().ifPresent(token -> 
                headers.set("Authorization", "Bearer " + token));
            
            // Create entity with headers
            HttpEntity<List<SystemMetrics>> requestEntity = new HttpEntity<>(metrics, headers);
            
            // Send the request
            ResponseEntity<Void> response = restTemplate.postForEntity(url, requestEntity, Void.class);
            
            if (response.getStatusCode() == HttpStatus.ACCEPTED) {
                log.debug("Successfully sent {} metrics to management server", metrics.size());
            } else {
                log.warn("Unexpected response status: {} when sending metrics", response.getStatusCode());
                throw new RuntimeException("Failed to send metrics: unexpected response status " + response.getStatusCode());
            }
        } catch (Exception e) {
            log.error("Error sending metrics to management server: {}", e.getMessage());
            throw e; // Retry mechanism will handle this
        }
    }

    /**
     * Creates a clone of the metrics object with type set to "alert"
     */
    private SystemMetrics cloneWithAlertType(SystemMetrics original) {
        return SystemMetrics.builder()
                .hostId(original.getHostId())
                .machineName(original.getMachineName())
                .osName(original.getOsName())
                .osVersion(original.getOsVersion())
                .timestamp(original.getTimestamp())
                .collectionTime(original.getCollectionTime())
                .type(METRIC_TYPE_ALERT)
                .localIpAddresses(original.getLocalIpAddresses())
                .wanIpAddress(original.getWanIpAddress())
                .cpuUsagePercentage(original.getCpuUsagePercentage())
                .availableProcessors(original.getAvailableProcessors())
                .totalMemory(original.getTotalMemory())
                .usedMemory(original.getUsedMemory())
                .freeMemory(original.getFreeMemory())
                .memoryUsagePercentage(original.getMemoryUsagePercentage())
                .totalDiskSpace(original.getTotalDiskSpace())
                .usedDiskSpace(original.getUsedDiskSpace())
                .freeDiskSpace(original.getFreeDiskSpace())
                .diskUsagePercentage(original.getDiskUsagePercentage())
                .build();
    }
} 