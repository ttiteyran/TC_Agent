package com.tcagent.service;

import com.tcagent.config.AgentProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import jakarta.annotation.PostConstruct;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Service responsible for resolving the management server URL.
 * Currently using only configuration file method. 
 * Other methods are commented out for future use:
 * - Environment variables (disabled)
 * - DNS resolution (disabled)
 * - DNS SRV records lookup (disabled)
 * - Eureka service discovery (disabled)
 * - Load balancing across multiple server instances (disabled)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServerUrlResolverService {
    private final AgentProperties agentProperties;
    private final RestTemplate restTemplate;
    
    // Removed generic Object discoveryClient autowiring which was causing injection conflicts
    
    private String resolvedUrl;
    private List<String> availableServerUrls = Collections.emptyList();
    private AtomicInteger serverIndex = new AtomicInteger(0);
    private boolean resolvedUrlHealthy = false;
    
    private static final String ENV_SERVER_URL = "TC_MANAGEMENT_SERVER_URL";
    private static final String ENV_SERVER_ENDPOINT = "TC_MANAGEMENT_SERVER_ENDPOINT";
    private static final String ENV_SERVER_PORT = "TC_MANAGEMENT_SERVER_PORT";
    private static final String ENV_SERVER_PROTOCOL = "TC_MANAGEMENT_SERVER_PROTOCOL";
    private static final String ENV_SERVER_AUTH_TOKEN = "TC_MANAGEMENT_SERVER_AUTH_TOKEN";
    
    @PostConstruct
    public void init() {
        resolveServerUrl();
        log.info("Management server URL initially resolved to: {}", resolvedUrl);
        
        // Initial health check
        checkServerHealth();
    }
    
    /**
     * Returns the fully resolved management server URL including the endpoint path
     * If load balancing is enabled, rotates through available servers
     */
    public String getFullServerUrl() {
        // If we have a list of available servers and load balancing is enabled, use round-robin
        if (agentProperties.getManagementServer().isLoadBalancingEnabled() && !availableServerUrls.isEmpty()) {
            String baseUrl = getNextAvailableServer();
            return baseUrl + agentProperties.getManagementServer().getEndpoint();
        }
        return resolvedUrl + agentProperties.getManagementServer().getEndpoint();
    }
    
    /**
     * Returns just the base server URL without the endpoint
     */
    public String getBaseServerUrl() {
        if (agentProperties.getManagementServer().isLoadBalancingEnabled() && !availableServerUrls.isEmpty()) {
            return getNextAvailableServer();
        }
        return resolvedUrl;
    }
    
    /**
     * Gets authentication token if configured
     */
    public Optional<String> getAuthToken() {
        /* Disabled for now - will only use token from configuration
        // Try environment variable first
        String envToken = System.getenv(ENV_SERVER_AUTH_TOKEN);
        if (envToken != null && !envToken.isEmpty()) {
            return Optional.of(envToken);
        }
        */
        
        // Use configured token (if any)
        String configToken = agentProperties.getManagementServer().getAuthToken();
        if (configToken != null && !configToken.isEmpty()) {
            return Optional.of(configToken);
        }
        
        return Optional.empty();
    }
    
    /**
     * Resolves the server URL using only configuration from application.yml
     * All other methods are commented out for future use.
     */
    private void resolveServerUrl() {
        /* Disabled for now - environment variables
        // Try environment variables first
        Optional<String> envUrl = resolveFromEnvironment();
        if (envUrl.isPresent()) {
            resolvedUrl = envUrl.get();
            log.debug("Using management server URL from environment: {}", resolvedUrl);
            return;
        }
        */
        
        /* Disabled for now - service discovery  
        // Then try service discovery if enabled
        if (agentProperties.getManagementServer().getDiscovery().isEnabled()) {
            // Try Eureka discovery if available
            if (isEurekaAvailable()) {
                Optional<List<String>> eurekaUrls = resolveFromEureka();
                if (eurekaUrls.isPresent() && !eurekaUrls.get().isEmpty()) {
                    availableServerUrls = eurekaUrls.get();
                    resolvedUrl = availableServerUrls.get(0);
                    log.debug("Using management server URLs from Eureka: {}", availableServerUrls);
                    return;
                }
            }
            
            // Then try DNS discovery
            Optional<String> discoveredUrl = resolveFromDnsDiscovery();
            if (discoveredUrl.isPresent()) {
                resolvedUrl = discoveredUrl.get();
                log.debug("Using management server URL from DNS discovery: {}", resolvedUrl);
                return;
            }
            
            // Try DNS SRV record discovery if enabled
            if (agentProperties.getManagementServer().getDiscovery().isSrvLookupEnabled()) {
                Optional<List<String>> srvUrls = resolveFromDnsSrv();
                if (srvUrls.isPresent()) {
                    availableServerUrls = srvUrls.get();
                    if (!availableServerUrls.isEmpty()) {
                        resolvedUrl = availableServerUrls.get(0);
                        log.debug("Using management server URLs from DNS SRV: {}", availableServerUrls);
                        return;
                    }
                }
            }
        }
        */
        
        // Now only using configuration
        String protocol = agentProperties.getManagementServer().getProtocol();
        String host = agentProperties.getManagementServer().getHost();
        int port = agentProperties.getManagementServer().getPort();
        
        resolvedUrl = String.format("%s://%s:%d", protocol, host, port);
        log.debug("Using management server URL from configuration: {}", resolvedUrl);
        
        // Remove trailing slash if present
        if (resolvedUrl != null && resolvedUrl.endsWith("/")) {
            resolvedUrl = resolvedUrl.substring(0, resolvedUrl.length() - 1);
        }
    }
    
    /**
     * Checks if Eureka client is available in the classpath and autowired
     * Currently disabled and preserved for future use.
     */
    /*
    private boolean isEurekaAvailable() {
        // Service discovery is disabled in this version.
        // Discovery client functionality has been completely removed to avoid autowiring conflicts.
        log.debug("Eureka service discovery is disabled in this version");
        return false;
    }
    */
    
    /**
     * Tries to resolve the management server URL from Eureka service registry
     * Uses reflection to avoid compile-time dependency on Eureka classes
     * Currently disabled and preserved for future use.
     */
    /*
    private Optional<List<String>> resolveFromEureka() {
        // Service discovery is disabled in this version.
        // Discovery client functionality has been completely removed to avoid autowiring conflicts.
        return Optional.empty();
    }
    */
    
    /**
     * Tries to resolve the server URL from environment variables
     * Currently disabled and preserved for future use.
     */
    /*
    private Optional<String> resolveFromEnvironment() {
        String serverUrl = System.getenv(ENV_SERVER_URL);
        if (serverUrl != null && !serverUrl.isEmpty()) {
            // Check for protocol, host, port overrides
            String protocol = System.getenv(ENV_SERVER_PROTOCOL);
            String portStr = System.getenv(ENV_SERVER_PORT);
            
            // If we have a complete URL, use it directly
            if (serverUrl.startsWith("http://") || serverUrl.startsWith("https://")) {
                // Only override with individual components if specified
                if (protocol != null && !protocol.isEmpty() && portStr != null && !portStr.isEmpty()) {
                    try {
                        URI uri = new URI(serverUrl);
                        int port = Integer.parseInt(portStr);
                        serverUrl = String.format("%s://%s:%d", protocol, uri.getHost(), port);
                    } catch (Exception e) {
                        log.warn("Failed to parse server URL with overrides, using original: {}", serverUrl);
                    }
                }
            } else {
                // We just have a hostname, construct full URL
                String proto = (protocol != null && !protocol.isEmpty()) ? protocol : "https";
                int port = 8080;
                if (portStr != null && !portStr.isEmpty()) {
                    try {
                        port = Integer.parseInt(portStr);
                    } catch (NumberFormatException e) {
                        log.warn("Invalid port number: {}, using default: 8080", portStr);
                    }
                }
                serverUrl = String.format("%s://%s:%d", proto, serverUrl, port);
            }
            
            // Check if an endpoint override exists in env vars
            String endpoint = System.getenv(ENV_SERVER_ENDPOINT);
            if (endpoint != null && !endpoint.isEmpty()) {
                // Update the endpoint in properties
                agentProperties.getManagementServer().setEndpoint(endpoint);
                log.debug("Updated metrics endpoint from environment: {}", endpoint);
            }
            
            // Remove trailing slash if present
            if (serverUrl.endsWith("/")) {
                serverUrl = serverUrl.substring(0, serverUrl.length() - 1);
            }
            
            return Optional.of(serverUrl);
        }
        return Optional.empty();
    }
    */
    
    /**
     * Basic DNS resolution method
     * Currently disabled and preserved for future use.
     */
    /*
    private Optional<String> resolveFromDnsDiscovery() {
        String serviceName = agentProperties.getManagementServer().getDiscovery().getServiceName();
        log.debug("Attempting to discover service using DNS: {}", serviceName);
        
        try {
            // Simple implementation: try to resolve the service name as a hostname
            InetAddress address = InetAddress.getByName(serviceName);
            String host = address.getHostAddress();
            
            // Get protocol and port from configuration
            String protocol = agentProperties.getManagementServer().getProtocol();
            int port = agentProperties.getManagementServer().getPort();
            
            // Construct the URL
            String url = String.format("%s://%s:%d", protocol, host, port);
            log.debug("Discovered service at: {}", url);
            return Optional.of(url);
        } catch (UnknownHostException e) {
            log.warn("Failed to discover service '{}' using DNS: {}", serviceName, e.getMessage());
            return Optional.empty();
        }
    }
    */
    
    /**
     * Tries to resolve the server URL from DNS SRV records
     * This allows for proper service discovery with port information in DNS
     * Currently disabled and preserved for future use.
     */
    /*
    private Optional<List<String>> resolveFromDnsSrv() {
        String serviceName = agentProperties.getManagementServer().getDiscovery().getServiceName();
        String domain = agentProperties.getManagementServer().getDiscovery().getSrvDomain();
        
        if (domain == null || domain.isEmpty()) {
            log.warn("SRV lookup enabled but no domain specified");
            return Optional.empty();
        }
        
        log.debug("Attempting to discover service using DNS SRV records: {}", serviceName);
        
        try {
            // In a real implementation, this would query DNS SRV records
            // For now, this is a placeholder that simulates SRV record discovery
            
            // This would be replaced with actual DNS SRV resolution code
            log.warn("DNS SRV record lookup not implemented yet");
            return Optional.empty();
            
            /* Example implementation with javax.naming (would need additional dependency):
            DirContext ctx = new InitialDirContext();
            String lookupName = String.format("_http._tcp.%s.%s", serviceName, domain);
            Attributes attrs = ctx.getAttributes(lookupName, new String[] { "SRV" });
            Attribute attr = attrs.get("SRV");
            
            if (attr == null) {
                return Optional.empty();
            }
            
            List<String> urls = new ArrayList<>();
            for (int i = 0; i < attr.size(); i++) {
                String srvRecord = (String) attr.get(i);
                String[] parts = srvRecord.split(" ");
                int port = Integer.parseInt(parts[2]);
                String target = parts[3];
                
                if (target.endsWith(".")) {
                    target = target.substring(0, target.length() - 1);
                }
                
                urls.add(String.format("%s://%s:%d", 
                   agentProperties.getManagementServer().getProtocol(), target, port));
            }
            return Optional.of(urls);
            */
    /*
        } catch (Exception e) {
            log.warn("Failed to discover service '{}' using DNS SRV: {}", serviceName, e.getMessage());
            return Optional.empty();
        }
    }
    */
    
    /**
     * Returns the next available server for load balancing
     */
    private String getNextAvailableServer() {
        if (availableServerUrls.isEmpty()) {
            return resolvedUrl;
        }
        
        int index = serverIndex.getAndIncrement() % availableServerUrls.size();
        return availableServerUrls.get(index);
    }
    
    /**
     * Scheduled task to refresh the server list and check server health
     * Server list refresh is effectively disabled since only configuration is used
     */
    @Scheduled(fixedDelayString = "${agent.management-server.discovery.refresh-interval:300000}")
    public void refreshServerList() {
        log.debug("Refreshing management server list");
        resolveServerUrl();  // This will now only use configuration file
        checkServerHealth();
    }
    
    /**
     * Checks the health of the resolved server(s)
     */
    @Scheduled(fixedDelayString = "${agent.management-server.health-check-interval:60000}")
    public void checkServerHealth() {
        if (!agentProperties.getManagementServer().isHealthCheckEnabled()) {
            return;
        }
        
        log.debug("Performing health check on management server(s)");
        
        if (agentProperties.getManagementServer().isLoadBalancingEnabled() && !availableServerUrls.isEmpty()) {
            // Check all servers if load balancing is enabled
            List<String> healthyServers = new ArrayList<>();
            for (String url : availableServerUrls) {
                if (isServerHealthy(url)) {
                    healthyServers.add(url);
                }
            }
            
            // Update the list of available servers
            if (!healthyServers.isEmpty()) {
                log.debug("Found {} healthy servers out of {}", healthyServers.size(), availableServerUrls.size());
                availableServerUrls = healthyServers;
                resolvedUrlHealthy = true;
            } else {
                log.warn("No healthy servers found among {} URLs", availableServerUrls.size());
                resolvedUrlHealthy = false;
            }
        } else {
            // Just check the main resolved URL
            resolvedUrlHealthy = isServerHealthy(resolvedUrl);
            if (!resolvedUrlHealthy) {
                log.warn("Management server is not healthy: {}", resolvedUrl);
            }
        }
    }
    
    /**
     * Checks if a specific server is healthy
     */
    @Retryable(
        value = {Exception.class},
        maxAttemptsExpression = "#{2}",
        backoff = @Backoff(delay = 1000, multiplier = 1.5)
    )
    private boolean isServerHealthy(String serverUrl) {
        String healthEndpoint = serverUrl + agentProperties.getManagementServer().getHealthEndpoint();
        log.debug("Checking health of server: {}", healthEndpoint);
        
        try {
            ResponseEntity<String> response = restTemplate.getForEntity(healthEndpoint, String.class);
            boolean isHealthy = response.getStatusCode() == HttpStatus.OK;
            log.debug("Server {} health check result: {}", serverUrl, isHealthy ? "HEALTHY" : "UNHEALTHY");
            return isHealthy;
        } catch (RestClientException e) {
            log.debug("Health check failed for server {}: {}", serverUrl, e.getMessage());
            return false;
        }
    }
    
    /**
     * Returns whether the currently resolved URL is healthy
     */
    public boolean isServerHealthy() {
        return resolvedUrlHealthy;
    }
} 