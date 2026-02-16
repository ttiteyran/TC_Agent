package com.tcagent.service;

import com.tcagent.config.AgentProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

@Slf4j
@Service
public class NetworkInfoService {
    
    private final RestTemplate restTemplate;
    private final AgentProperties agentProperties;
    
    public NetworkInfoService(RestTemplate restTemplate, AgentProperties agentProperties) {
        this.restTemplate = restTemplate;
        this.agentProperties = agentProperties;
        log.info("Initialized NetworkInfoService - WAN IP collection {}", 
                agentProperties.getNetwork().isCollectWanIp() ? "enabled" : "disabled");
    }
    
    /**
     * Collects all local non-loopback IPv4 addresses from all active network interfaces
     * 
     * @return List of local IP addresses
     */
    public List<String> getLocalIpAddresses() {
        List<String> localIps = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> networkInterfaces = NetworkInterface.getNetworkInterfaces();
            while (networkInterfaces.hasMoreElements()) {
                NetworkInterface networkInterface = networkInterfaces.nextElement();
                // Skip interfaces that are loopback, virtual or not up
                if (networkInterface.isLoopback() || !networkInterface.isUp()) {
                    continue;
                }
                
                Enumeration<InetAddress> addresses = networkInterface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    // Only include IPv4 addresses that are not loopback
                    if (!address.isLoopbackAddress() && address.getHostAddress().matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) {
                        localIps.add(address.getHostAddress());
                    }
                }
            }
        } catch (SocketException e) {
            log.error("Failed to get local IP addresses", e);
        }
        return localIps;
    }
    
    /**
     * Attempts to retrieve the WAN/Public IP address by querying an external service
     * Falls back to null if the service is unreachable or if collection is disabled
     * 
     * @return The WAN IP address or null if unavailable
     */
    public String getWanIpAddress() {
        if (!agentProperties.getNetwork().isCollectWanIp()) {
            log.debug("WAN IP collection disabled by configuration");
            return null;
        }
        
        try {
            String serviceUrl = agentProperties.getNetwork().getWanIpServiceUrl();
            log.debug("Retrieving WAN IP from service: {}", serviceUrl);
            return restTemplate.getForObject(serviceUrl, String.class);
        } catch (RestClientException e) {
            log.warn("Failed to get WAN IP address: {}", e.getMessage());
            return null;
        }
    }
} 