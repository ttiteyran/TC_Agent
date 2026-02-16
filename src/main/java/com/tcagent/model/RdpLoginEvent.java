package com.tcagent.model;

import lombok.Builder;
import lombok.Data;
import lombok.extern.jackson.Jacksonized;

import java.time.LocalDateTime;

/**
 * Model representing an RDP login event that requires MAC address update
 */
@Data
@Builder
@Jacksonized
public class RdpLoginEvent {
    
    /**
     * The username that logged in via RDP
     */
    private String userName;
    
    /**
     * The MAC address of the client machine that initiated the RDP connection
     */
    private String clientMacAddress;
    
    /**
     * Whether the login was successful or not
     */
    private boolean successful;
    
    /**
     * Timestamp when the login event occurred (defaults to current time)
     */
    @Builder.Default
    private LocalDateTime timestamp = LocalDateTime.now();
}
