package com.tcagent.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;
import java.util.List;

/**
 * DTO for reporting active RDP/SSH sessions from agent to management server.
 * This enables bulletproof license enforcement by tracking actual OS-level connection state.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AgentSessionReportDto {
    
    /**
     * Unique identifier for this VM/Host
     */
    private String hostId;
    
    /**
     * Timestamp when this report was generated
     */
    private LocalDateTime reportTime;
    
    /**
     * List of currently active RDP/SSH connections
     */
    private List<ActiveRdpConnection> activeConnections;
    
    /**
     * Represents a single active RDP/SSH connection
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ActiveRdpConnection {
        
        /**
         * Username of the connected user
         */
        private String username;
        
        /**
         * Session ID from the operating system
         */
        private String sessionId;
        
        /**
         * Connection state (should be "ACTIVE" for active connections)
         */
        private String connectionState;
        
        /**
         * IP address of the client machine
         */
        private String clientIpAddress;
        
        /**
         * Hostname of the client machine
         */
        private String clientHostname;
        
        /**
         * Time when the connection was established
         */
        private LocalDateTime connectionTime;
        
        /**
         * Time when the user logged in
         */
        private LocalDateTime loginTime;
    }
}
