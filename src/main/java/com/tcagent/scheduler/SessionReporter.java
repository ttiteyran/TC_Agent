package com.tcagent.scheduler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.tcagent.config.AgentConfig;
import com.tcagent.config.AgentProperties;
import com.tcagent.dto.AgentSessionReportDto;
import com.tcagent.service.LinuxSessionMonitor;
import com.tcagent.service.WindowsSessionMonitor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Session Reporter - Scheduled task that reports active RDP/SSH connections
 * to the management server every 60 seconds.
 * 
 * This enables accurate license enforcement by tracking actual OS-level 
 * connection state rather than relying solely on client-side reporting.
 */
@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(
    prefix = "agent.session-tracking",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = false
)
public class SessionReporter {
    
    private final AgentProperties agentProperties;
    private final AgentConfig agentConfig;
    private final WindowsSessionMonitor windowsMonitor;
    private final LinuxSessionMonitor linuxMonitor;
    private final RestTemplate restTemplate;
    
    // ObjectMapper for JSON serialization (for logging purposes)
    private final ObjectMapper objectMapper = new ObjectMapper()
        .registerModule(new JavaTimeModule())
        .configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false)
        .configure(SerializationFeature.INDENT_OUTPUT, true);
    
    /**
     * Reports active RDP/SSH connections every 60 seconds.
     * This enables accurate license enforcement on the server side.
     * 
     * Fixed rate ensures reports are sent consistently, regardless of how long
     * the previous execution took.
     */
    @Scheduled(fixedRateString = "${agent.session-tracking.report-interval:60000}")
    public void reportActiveSessions() {
        try {
            log.info("=== Session Report Cycle Started ===");
            
            // Get host ID
            String hostId = agentConfig.getHostId();
            if (hostId == null || hostId.isEmpty()) {
                log.warn("Cannot report sessions: Host ID not available");
                return;
            }
            log.info("Host ID: {}", hostId);
            
            // Detect OS and get appropriate connections
            String os = System.getProperty("os.name").toLowerCase();
            log.info("Operating System: {}", os);
            
            List<AgentSessionReportDto.ActiveRdpConnection> activeConnections;
            
            if (os.contains("win")) {
                log.info("Querying Windows RDP sessions...");
                activeConnections = windowsMonitor.getActiveRdpConnections();
            } else {
                log.info("Querying Linux SSH sessions...");
                activeConnections = linuxMonitor.getActiveConnections();
            }
            
            // Log collected sessions
            log.info("Sessions collected: {} active connection(s)", activeConnections.size());
            if (!activeConnections.isEmpty()) {
                log.info("Active users:");
                activeConnections.forEach(conn -> 
                    log.info("  → User: {}, SessionID: {}, State: {}, ClientIP: {}, ClientHost: {}", 
                             conn.getUsername(), 
                             conn.getSessionId(),
                             conn.getConnectionState(),
                             conn.getClientIpAddress(),
                             conn.getClientHostname())
                );
            } else {
                log.info("No active connections detected");
            }
            
            // Build report
            AgentSessionReportDto report = AgentSessionReportDto.builder()
                .hostId(hostId)
                .reportTime(LocalDateTime.now())
                .activeConnections(activeConnections)
                .build();
            
            log.info("Report prepared - Ready to send to management server");
            
            // Serialize to JSON for logging
            try {
                String jsonPayload = objectMapper.writeValueAsString(report);
                log.info("\n┌─────────────────────────────────────────────────────────────┐");
                log.info("│ JSON Payload Being Sent to Server:                         │");
                log.info("└─────────────────────────────────────────────────────────────┘");
                log.info("\n{}\n", jsonPayload);
            } catch (Exception e) {
                log.warn("Failed to serialize report to JSON for logging: {}", e.getMessage());
            }
            
            // Send to server
            String serverUrl = agentProperties.getManagementServer().getUrl();
            String endpoint = agentProperties.getSessionTracking().getEndpoint();
            String url = serverUrl + endpoint;
            
            log.info("Sending HTTP POST to: {}", url);
            log.info("Content-Type: application/json");
            
            long startTime = System.currentTimeMillis();
            ResponseEntity<String> response = restTemplate.postForEntity(url, report, String.class);
            long endTime = System.currentTimeMillis();
            long responseTime = endTime - startTime;
            
            log.info("\n┌─────────────────────────────────────────────────────────────┐");
            log.info("│ Server Response:                                            │");
            log.info("└─────────────────────────────────────────────────────────────┘");
            log.info("HTTP Status: {} {}", response.getStatusCode().value(), response.getStatusCode());
            log.info("Response Time: {}ms", responseTime);
            
            if (response.getHeaders() != null && !response.getHeaders().isEmpty()) {
                log.info("Response Headers:");
                response.getHeaders().forEach((key, values) -> 
                    log.info("  {}: {}", key, String.join(", ", values))
                );
            }
            
            if (response.getBody() != null && !response.getBody().isEmpty()) {
                log.info("Response Body:\n{}", response.getBody());
            } else {
                log.info("Response Body: (empty)");
            }
            
            log.info("✓ Successfully sent session report to server");
            log.info("=== Session Report Cycle Complete ===\n");
            
        } catch (Exception e) {
            log.error("\n┌─────────────────────────────────────────────────────────────┐");
            log.error("│ ✗ ERROR: Failed to Send Session Report                     │");
            log.error("└─────────────────────────────────────────────────────────────┘");
            log.error("Error Type: {}", e.getClass().getSimpleName());
            log.error("Error Message: {}", e.getMessage());
            
            // Log specific error details based on exception type
            if (e instanceof org.springframework.web.client.HttpClientErrorException) {
                var httpError = (org.springframework.web.client.HttpClientErrorException) e;
                log.error("HTTP Status: {} {}", httpError.getStatusCode().value(), httpError.getStatusCode());
                log.error("Response Body: {}", httpError.getResponseBodyAsString());
            } else if (e instanceof org.springframework.web.client.HttpServerErrorException) {
                var httpError = (org.springframework.web.client.HttpServerErrorException) e;
                log.error("HTTP Status: {} {}", httpError.getStatusCode().value(), httpError.getStatusCode());
                log.error("Response Body: {}", httpError.getResponseBodyAsString());
            } else if (e instanceof org.springframework.web.client.ResourceAccessException) {
                log.error("Network Error: Unable to connect to server");
                log.error("This usually means the management server is not reachable");
            }
            
            log.error("Full Stack Trace:", e);
            log.error("=== Session Report Cycle Failed ===\n");
            log.info("Will retry in {} seconds...", 
                     agentProperties.getSessionTracking().getReportInterval() / 1000);
            // Don't throw - let it retry on next cycle
        }
    }
    
    /**
     * Reports an empty session list on startup to let the server know the agent is active.
     * This helps with initial reconciliation.
     */
    @Scheduled(initialDelay = 5000, fixedRate = Long.MAX_VALUE)
    public void sendInitialReport() {
        log.info("\n╔═══════════════════════════════════════════════════════════╗");
        log.info("║  Session Tracking ENABLED - Initial Report Starting      ║");
        log.info("║  Report Interval: {}ms                              ║", 
                 agentProperties.getSessionTracking().getReportInterval());
        log.info("╚═══════════════════════════════════════════════════════════╝\n");
        reportActiveSessions();
    }
}
