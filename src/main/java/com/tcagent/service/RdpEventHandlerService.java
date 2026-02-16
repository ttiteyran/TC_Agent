package com.tcagent.service;

import com.tcagent.config.AgentProperties;
import com.tcagent.model.RdpLoginEvent;
import com.tcagent.model.ScriptExecutionRequest;
import com.tcagent.model.ScriptExecutionResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

/**
 * Service responsible for handling RDP login events and orchestrating the environment variable updates
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RdpEventHandlerService {
    
    private final PowerShellScriptService powerShellScriptService;
    private final AgentProperties agentProperties;
    
    /**
     * Get the configured variable name for environment variable updates
     */
    private String getVariableName() {
        if (agentProperties.getRdpEvents() != null) {
            String configuredName = agentProperties.getRdpEvents().getDefaultVariableName();
            if (configuredName != null && !configuredName.trim().isEmpty()) {
                return configuredName.trim();
            }
        }
        return "REMOTECLIENT_MAC"; // Default fallback
    }
    
    /**
     * Handle an RDP login event by updating the user's environment variable with the client MAC address
     * 
     * @param loginEvent The RDP login event to process
     * @return true if the event was processed, false if it was skipped
     */
    public boolean handleRdpLoginEvent(RdpLoginEvent loginEvent) {
        log.info("Processing RDP login event for user: {} with MAC: {} (successful: {})", 
                 loginEvent.getUserName(), loginEvent.getClientMacAddress(), loginEvent.isSuccessful());
        
        // Check if RDP event processing is enabled
        if (agentProperties.getRdpEvents() != null && !agentProperties.getRdpEvents().isEnabled()) {
            log.info("RDP event processing is disabled, skipping event for user: {}", loginEvent.getUserName());
            return false;
        }
        
        // Validate the event
        if (!isValidLoginEvent(loginEvent)) {
            log.warn("Invalid or incomplete RDP login event, skipping processing");
            return false;
        }
        
        // Check if we should process this event based on configuration
        if (!shouldProcessEvent(loginEvent)) {
            log.info("RDP login event does not meet processing criteria, skipping");
            return false;
        }
        
        try {
            // Get and validate the required values before building the request
            String userName = loginEvent.getUserName();
            String variableName = getVariableName();
            String macAddress = loginEvent.getClientMacAddress();
            
            // Validate all required fields are present
            if (userName == null || userName.trim().isEmpty()) {
                log.error("Cannot process RDP event: username is null or empty");
                return false;
            }
            if (variableName == null || variableName.trim().isEmpty()) {
                log.error("Cannot process RDP event: variable name is null or empty (check configuration)");
                return false;
            }
            if (macAddress == null || macAddress.trim().isEmpty()) {
                log.error("Cannot process RDP event: MAC address is null or empty");
                return false;
            }
            
            log.debug("Building script request - User: '{}', Variable: '{}', MAC: '{}'", 
                     userName, variableName, macAddress);
            
            // Build the script execution request with validated values
            ScriptExecutionRequest scriptRequest = ScriptExecutionRequest.builder()
                    .userName(userName.trim())
                    .variableName(variableName.trim())
                    .variableValue(macAddress.trim())
                    .forceExecution(false)
                    .build();
            
            // Execute the PowerShell script synchronously for immediate feedback
            ScriptExecutionResponse response = powerShellScriptService.updateUserEnvironmentVariable(scriptRequest);
            
            if (response.isSuccessful()) {
                log.info("Successfully updated environment variable for user: {} with MAC: {} (execution time: {} ms)", 
                         loginEvent.getUserName(), loginEvent.getClientMacAddress(), response.getExecutionTimeMs());
                return true;
            } else {
                log.error("Failed to update environment variable for user: {} - {}", 
                          loginEvent.getUserName(), response.getErrorMessage());
                return false;
            }
            
        } catch (Exception e) {
            log.error("Error processing RDP login event for user: {}", loginEvent.getUserName(), e);
            return false;
        }
    }
    
    /**
     * Handle an RDP login event asynchronously
     * This can be used when the management server doesn't need to wait for the completion
     * 
     * @param loginEvent The RDP login event to process
     * @return CompletableFuture that will complete when processing is done
     */
    @Async
    public CompletableFuture<Boolean> handleRdpLoginEventAsync(RdpLoginEvent loginEvent) {
        log.info("Processing RDP login event asynchronously for user: {}", loginEvent.getUserName());
        
        try {
            boolean result = handleRdpLoginEvent(loginEvent);
            return CompletableFuture.completedFuture(result);
        } catch (Exception e) {
            log.error("Error in async RDP login event processing for user: {}", loginEvent.getUserName(), e);
            return CompletableFuture.completedFuture(false);
        }
    }
    
    /**
     * Validate that the login event contains all necessary information
     * 
     * @param loginEvent The event to validate
     * @return true if valid, false otherwise
     */
    private boolean isValidLoginEvent(RdpLoginEvent loginEvent) {
        if (loginEvent == null) {
            log.warn("RDP login event is null");
            return false;
        }
        
        if (loginEvent.getUserName() == null || loginEvent.getUserName().trim().isEmpty()) {
            log.warn("RDP login event has no username");
            return false;
        }
        
        if (loginEvent.getClientMacAddress() == null || loginEvent.getClientMacAddress().trim().isEmpty()) {
            log.warn("RDP login event has no client MAC address");
            return false;
        }
        
        // Validate MAC address format (basic validation)
        String macAddress = loginEvent.getClientMacAddress().trim();
        if (!isValidMacAddressFormat(macAddress)) {
            log.warn("RDP login event has invalid MAC address format: {}", macAddress);
            return false;
        }
        
        return true;
    }
    
    /**
     * Determine if this event should be processed based on configuration
     * 
     * @param loginEvent The event to check
     * @return true if the event should be processed
     */
    private boolean shouldProcessEvent(RdpLoginEvent loginEvent) {
        // For now, process all successful login events
        // This can be extended with more sophisticated filtering based on configuration
        
        if (!loginEvent.isSuccessful()) {
            // Check if we should process unsuccessful login attempts
            // This could be configurable
            boolean processFailedLogins = agentProperties.getRdpEvents() != null 
                    && agentProperties.getRdpEvents().isProcessFailedLogins();
            
            if (!processFailedLogins) {
                log.debug("Skipping failed login event for user: {}", loginEvent.getUserName());
                return false;
            }
        }
        
        return true;
    }
    
    /**
     * Basic validation of MAC address format
     * 
     * @param macAddress The MAC address to validate
     * @return true if the format appears valid
     */
    private boolean isValidMacAddressFormat(String macAddress) {
        if (macAddress == null) {
            return false;
        }
        
        // Support common MAC address formats:
        // AA:BB:CC:DD:EE:FF
        // AA-BB-CC-DD-EE-FF
        // AABBCCDDEEFF
        String cleanMac = macAddress.replaceAll("[:-]", "");
        
        // Should be exactly 12 hex characters
        return cleanMac.matches("^[0-9A-Fa-f]{12}$");
    }
    
    /**
     * Check if the RDP event handler is healthy and can process events
     * 
     * @return true if healthy, false otherwise
     */
    public boolean isHealthy() {
        try {
            // Basic health check - verify that PowerShell is available
            ProcessBuilder pb = new ProcessBuilder("powershell.exe", "-Command", "Write-Output 'test'");
            Process process = pb.start();
            boolean finished = process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
            
            if (finished && process.exitValue() == 0) {
                log.debug("RDP event handler health check passed");
                return true;
            } else {
                log.warn("RDP event handler health check failed - PowerShell not available or timed out");
                return false;
            }
        } catch (Exception e) {
            log.error("Error during RDP event handler health check", e);
            return false;
        }
    }
}
