package com.tcagent.service;

import com.tcagent.config.AgentProperties;
import com.tcagent.model.VmRegistrationRequest;
import com.tcagent.model.VmRegistrationResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import oshi.PlatformEnum;
import oshi.SystemInfo;
import oshi.hardware.GlobalMemory;
import oshi.hardware.HardwareAbstractionLayer;
import oshi.software.os.FileSystem;
import oshi.software.os.OSFileStore;
import oshi.software.os.OperatingSystem;

import java.util.UUID;

/**
 * Service responsible for registering the VM with the management server.
 */
@Service
public class RegistrationService {

    private static final Logger logger = LoggerFactory.getLogger(RegistrationService.class);
    
    private final RestTemplate restTemplate;
    private final AgentProperties agentProperties;
    private final NetworkInfoService networkInfoService;
    
    @Autowired
    public RegistrationService(
            RestTemplate restTemplate, 
            AgentProperties agentProperties,
            NetworkInfoService networkInfoService) {
        this.restTemplate = restTemplate;
        this.agentProperties = agentProperties;
        this.networkInfoService = networkInfoService;
    }
    
    /**
     * Register the VM with the management server.
     * This method will retry if the registration fails.
     *
     * @param hostId The host ID to use for registration, or null to generate a new one
     * @return The registration response from the server
     */
    @Retryable(
            value = {Exception.class},
            maxAttemptsExpression = "${agent.registration.retry-max-attempts:5}",
            backoff = @Backoff(
                    delayExpression = "${agent.registration.retry-initial-delay:1000}",
                    multiplierExpression = "${agent.registration.retry-multiplier:2.0}"
            )
    )
    public VmRegistrationResponse registerVm(String hostId) {
        logger.info("Registering VM with management server...");
        
        // Build the registration URL based on the configured management server
        String protocol = agentProperties.getManagementServer().getProtocol();
        String host = agentProperties.getManagementServer().getHost();
        int port = agentProperties.getManagementServer().getPort();
        String registrationEndpoint = agentProperties.getRegistration().getEndpoint();
        String registrationUrl = String.format("%s://%s:%d%s", protocol, host, port, registrationEndpoint);
        
        // If hostId is null, generate a new one
        if (hostId == null || hostId.isEmpty()) {
            hostId = UUID.randomUUID().toString();
            logger.info("Generated new host ID: {}", hostId);
        }
        
        VmRegistrationRequest request = buildRegistrationRequest(hostId);
        
        logger.debug("Sending registration request: {}", request);
        VmRegistrationResponse response = restTemplate.postForObject(
                registrationUrl, 
                request, 
                VmRegistrationResponse.class
        );
        
        logger.info("VM registration response: {}", response);
        return response;
    }
    
    /**
     * Build the VM registration request with system information.
     *
     * @param hostId The host ID to use
     * @return A populated registration request
     */
    private VmRegistrationRequest buildRegistrationRequest(String hostId) {
        // Initialize OSHI for accurate system information
        SystemInfo systemInfo = new SystemInfo();
        HardwareAbstractionLayer hardware = systemInfo.getHardware();
        OperatingSystem operatingSystem = systemInfo.getOperatingSystem();
        PlatformEnum platform = SystemInfo.getCurrentPlatform();
        
        // Get OS information
        String osName = operatingSystem.getFamily();
        String osVersion = operatingSystem.getVersionInfo().toString();
        
        // Get CPU count using OSHI (more accurate than Runtime)
        int cpuCount = hardware.getProcessor().getLogicalProcessorCount();
        
        // Get total physical memory using OSHI (NOT JVM heap memory)
        GlobalMemory memory = hardware.getMemory();
        long memorySize = memory.getTotal();
        
        // Get total disk size across ALL drives/file stores
        FileSystem fileSystem = operatingSystem.getFileSystem();
        long diskSize = 0;
        
        for (OSFileStore store : fileSystem.getFileStores()) {
            // Skip special filesystems on Unix-like systems
            if (platform != PlatformEnum.WINDOWS && 
                (store.getMount().startsWith("/dev") || 
                 store.getMount().startsWith("/sys") || 
                 store.getMount().startsWith("/proc") ||
                 store.getMount().startsWith("/run"))) {
                continue;
            }
            
            long total = store.getTotalSpace();
            if (total > 0) {  // Only count actual storage devices
                diskSize += total;
                logger.debug("Including disk store: {} with size: {} bytes", 
                    store.getName(), total);
            }
        }
        
        logger.info("Collected system info - CPU cores: {}, RAM: {} bytes, Disk: {} bytes", 
            cpuCount, memorySize, diskSize);
        
        String machineName = "";
        try {
            machineName = java.net.InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            logger.warn("Unable to determine host name", e);
        }
        
        // Get the first IP address from the list as the primary address
        String primaryIpAddress = null;
        java.util.List<String> localIps = networkInfoService.getLocalIpAddresses();
        if (!localIps.isEmpty()) {
            primaryIpAddress = localIps.get(0);
        }
        
        // MAC address is more complex and would require platform-specific code
        // For now, use a placeholder
        String macAddress = "00:00:00:00:00:00";
        
        return VmRegistrationRequest.builder()
                .hostId(hostId)
                .name(machineName)
                .ipAddress(primaryIpAddress)
                .macAddress(macAddress)
                .localIpAddresses(localIps)
                .wanIpAddress(networkInfoService.getWanIpAddress())
                .osType(osName)
                .osVersion(osVersion)
                .cpuCount(cpuCount)
                .memorySize(memorySize)
                .diskSize(diskSize)
                .rdpPort(agentProperties.getRegistration().getRdpPort())
                .machineName(machineName)
                .build();
    }
} 