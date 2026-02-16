package com.tcagent.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.util.List;

/**
 * DTO for VM registration request.
 * This is sent to the management server to register the VM.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VmRegistrationRequest {
    
    private String hostId;
    private String name;
    private String ipAddress;
    private String macAddress;
    private List<String> localIpAddresses;
    private String wanIpAddress;
    private String osType;
    private String osVersion;
    private Integer cpuCount;
    private Long memorySize;
    private Long diskSize;
    private Integer rdpPort;
    private String machineName;
} 