package com.tcagent.controller;

import com.tcagent.model.RdpLoginEvent;
import com.tcagent.service.RdpEventHandlerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.util.HashMap;
import java.util.Map;

/**
 * REST controller for handling RDP login event notifications from the management server
 */
@Slf4j
@RestController
@RequestMapping("/api/rdp")
@RequiredArgsConstructor
public class RdpEventController {
    
    private final RdpEventHandlerService rdpEventHandlerService;
    
    /**
     * Handle RDP login event notification from the management server
     * 
     * @param loginEvent The RDP login event details
     * @return Response indicating success or failure of the operation
     */
    @PostMapping("/login-event")
    public ResponseEntity<Map<String, Object>> handleRdpLoginEvent(@Valid @RequestBody RdpLoginEvent loginEvent) {
        log.info("Received RDP login event for user: {} with MAC: {} (successful: {})", 
                 loginEvent.getUserName(), loginEvent.getClientMacAddress(), loginEvent.isSuccessful());
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            // Process the RDP login event
            boolean processed = rdpEventHandlerService.handleRdpLoginEvent(loginEvent);
            
            if (processed) {
                response.put("status", "success");
                response.put("message", "RDP login event processed successfully");
                response.put("userName", loginEvent.getUserName());
                response.put("timestamp", loginEvent.getTimestamp());
                
                log.info("Successfully processed RDP login event for user: {}", loginEvent.getUserName());
                return ResponseEntity.ok(response);
            } else {
                response.put("status", "skipped");
                response.put("message", "RDP login event was not processed (may not meet processing criteria)");
                response.put("userName", loginEvent.getUserName());
                
                log.info("RDP login event for user: {} was skipped", loginEvent.getUserName());
                return ResponseEntity.ok(response);
            }
            
        } catch (Exception e) {
            log.error("Error processing RDP login event for user: {}", loginEvent.getUserName(), e);
            
            response.put("status", "error");
            response.put("message", "Failed to process RDP login event");
            response.put("error", e.getMessage());
            response.put("userName", loginEvent.getUserName());
            
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }
    
    /**
     * Health check endpoint specifically for RDP event handling functionality
     * 
     * @return Health status of RDP event handling
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> rdpEventHealth() {
        Map<String, Object> health = new HashMap<>();
        
        try {
            boolean isHealthy = rdpEventHandlerService.isHealthy();
            
            if (isHealthy) {
                health.put("status", "UP");
                health.put("message", "RDP event handling is operational");
                return ResponseEntity.ok(health);
            } else {
                health.put("status", "DOWN");
                health.put("message", "RDP event handling is not operational");
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(health);
            }
            
        } catch (Exception e) {
            log.error("Error checking RDP event handler health", e);
            health.put("status", "DOWN");
            health.put("error", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(health);
        }
    }
    
    /**
     * Test endpoint for manual testing of RDP event processing
     * This endpoint should only be enabled in development/test environments
     */
    @PostMapping("/test-login-event")
    @ResponseStatus(HttpStatus.OK)
    @ConditionalOnProperty(name = "agent.rdp-events.enable-test-endpoint", havingValue = "true")
    public Map<String, Object> testRdpLoginEvent(
            @RequestParam String userName,
            @RequestParam String macAddress,
            @RequestParam(defaultValue = "true") boolean successful) {
        
        log.warn("Test RDP login event triggered for user: {} with MAC: {} (successful: {})", userName, macAddress, successful);
        
        // Create a test RDP login event
        RdpLoginEvent testEvent = RdpLoginEvent.builder()
                .userName(userName)
                .clientMacAddress(macAddress)
                .successful(successful)
                .build();
        
        try {
            boolean processed = rdpEventHandlerService.handleRdpLoginEvent(testEvent);
            
            Map<String, Object> result = new HashMap<>();
            result.put("status", processed ? "success" : "skipped");
            result.put("message", "Test RDP login event " + (processed ? "processed" : "skipped"));
            result.put("testEvent", testEvent);
            
            return result;
            
        } catch (Exception e) {
            log.error("Error in test RDP login event", e);
            
            Map<String, Object> result = new HashMap<>();
            result.put("status", "error");
            result.put("message", "Test failed: " + e.getMessage());
            result.put("testEvent", testEvent);
            
            return result;
        }
    }
}
