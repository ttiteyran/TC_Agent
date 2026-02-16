package com.tcagent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "agent")
public class AgentProperties {
    private Metrics metrics = new Metrics();
    private Network network = new Network();
    private ManagementServer managementServer = new ManagementServer();
    private Registration registration = new Registration();
    private Retry retry = new Retry();
    private DevelopmentMode developmentMode = new DevelopmentMode();
    private RdpEvents rdpEvents = new RdpEvents();
    private SessionTracking sessionTracking = new SessionTracking();

    @Data
    public static class Metrics {
        private long collectionInterval = 30000;
        private int batchSize = 100;
    }
    
    @Data
    public static class Network {
        private String wanIpServiceUrl = "https://api.ipify.org";
        private boolean collectWanIp = true;
    }

    @Data
    public static class ManagementServer {
        private String url = "http://localhost:8080";
        private String endpoint = "/api/metrics";
        private String protocol = "http";
        private String host = "localhost";
        private int port = 8080;
        private String healthEndpoint = "/actuator/health";
        private String authToken = "";
        private boolean healthCheckEnabled = true;
        private long healthCheckInterval = 60000; // 1 minute
        private boolean loadBalancingEnabled = false;
        private Discovery discovery = new Discovery();
        
        @Data
        public static class Discovery {
            private boolean enabled = false;
            private String serviceName = "tc-management";
            private boolean srvLookupEnabled = false;
            private String srvDomain = "";
            private long refreshInterval = 300000; // 5 minutes
        }
        
        /**
         * Parse the URL into its components if it's explicitly set
         */
        public void setUrl(String url) {
            this.url = url;
            
            // Only parse if this is a complete URL
            if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                try {
                    java.net.URL parsedUrl = new java.net.URL(url);
                    this.protocol = parsedUrl.getProtocol();
                    this.host = parsedUrl.getHost();
                    this.port = parsedUrl.getPort() == -1 ? (protocol.equals("https") ? 443 : 80) : parsedUrl.getPort();
                } catch (Exception e) {
                    // Keep defaults if parsing fails
                }
            }
        }
    }
    
    @Data
    public static class Registration {
        private String endpoint = "/api/agent/register";
        private int retryMaxAttempts = 5;
        private long retryInitialDelay = 1000;
        private double retryMultiplier = 2.0;
        private int rdpPort = 3389; // Default RDP port
    }

    @Data
    public static class Retry {
        private int maxAttempts = 3;
        private long initialInterval = 1000;
        private double multiplier = 2.0;
    }
    
    @Data
    public static class DevelopmentMode {
        private boolean enabled = false;
    }
    
    @Data
    public static class RdpEvents {
        private boolean enabled = true;
        private boolean processFailedLogins = false;
        private String defaultVariableName = "REMOTECLIENT_MAC";
        private int scriptTimeoutSeconds = 30;
        private boolean asyncProcessing = false;
        private boolean enableTestEndpoint = false;
    }
    
    @Data
    public static class SessionTracking {
        private boolean enabled = true;
        private long reportInterval = 60000; // 60 seconds
        private String endpoint = "/api/agent/sessions";
    }
} 