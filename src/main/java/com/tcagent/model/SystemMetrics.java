package com.tcagent.model;

import lombok.Data;
import lombok.Builder;

import java.time.Instant;
import java.util.List;

@Data
@Builder
public class SystemMetrics {
    private String hostId;              // Unique identifier for the VM
    private String machineName;         // Machine hostname
    private String osName;              // Operating system name
    private String osVersion;           // Operating system version
    private Instant timestamp;          // Time when metrics were collected
    private String collectionTime;      // Human-readable time when metrics were collected
    private String type;                // Type of metrics: "periodic" or "alert"
    
    // IP Address information
    private List<String> localIpAddresses;  // List of local network IP addresses
    private String wanIpAddress;            // WAN/Public IP address
    
    // CPU metrics
    private double cpuUsagePercentage;  // Total CPU usage as percentage
    private int availableProcessors;    // Number of available processors
    
    // Memory metrics
    private long totalMemory;           // Total physical memory
    private long usedMemory;            // Used physical memory
    private long freeMemory;            // Free physical memory
    private double memoryUsagePercentage; // Memory usage as percentage
    
    // Disk metrics
    private long totalDiskSpace;        // Total disk space
    private long usedDiskSpace;         // Used disk space
    private long freeDiskSpace;         // Free disk space
    private double diskUsagePercentage; // Disk usage as percentage
} 