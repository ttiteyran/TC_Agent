package com.tcagent;

import com.tcagent.config.AgentConfig;
import com.tcagent.config.AgentProperties;
import com.tcagent.model.VmRegistrationResponse;
import com.tcagent.service.RegistrationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.retry.annotation.EnableRetry;

/**
 * Main application entry point for TC_Agent
 * 
 * The application will use service discovery if:
 * 1. The Spring Cloud dependencies are on the classpath
 * 2. The agent.management-server.discovery.enabled property is set to true
 * 
 * Service discovery is disabled in dev mode by default.
 */
@SpringBootApplication
@EnableScheduling  // Enable scheduled tasks for metrics collection
@EnableRetry      // Enable retry mechanism for failed operations
public class TCAgentApplication {
    
    private static final Logger logger = LoggerFactory.getLogger(TCAgentApplication.class);
    
    public static void main(String[] args) {
        SpringApplication.run(TCAgentApplication.class, args);
    }
    
    /**
     * Perform VM registration on startup if needed.
     * If registration fails, MetricsSenderService will attempt fallback registration
     * before sending metrics to the server.
     */
    @Bean
    public CommandLineRunner vmRegistration(
            RegistrationService registrationService, 
            AgentConfig agentConfig,
            AgentProperties agentProperties) {
        return args -> {
            // Registration is always enabled as a core functionality
            logger.info("VM registration is always enabled");
            
            // Check if we need to register the VM
            if (!agentConfig.hasHostId()) {
                logger.info("No host ID found, registering VM with management server...");
                
                try {
                    // Register VM with null hostId to generate a new one
                    VmRegistrationResponse response = registrationService.registerVm(null);
                    
                    if (response != null && response.getHostId() != null) {
                        // Save the host ID to config ONLY after successful registration
                        boolean saved = agentConfig.setHostId(response.getHostId());
                        if (saved) {
                            logger.info("VM successfully registered with host ID: {}", response.getHostId());
                        } else {
                            logger.warn("VM registered but failed to save host ID to configuration");
                        }
                    } else {
                        logger.error("VM registration failed: response or hostId is null");
                    }
                } catch (Exception e) {
                    logger.error("Failed to register VM: {}", e.getMessage(), e);
                    logger.info("VM will operate with temporary host ID until fallback registration succeeds");
                }
            } else {
                logger.info("VM already registered with host ID: {}", agentConfig.getHostId());
            }
        };
    }
} 