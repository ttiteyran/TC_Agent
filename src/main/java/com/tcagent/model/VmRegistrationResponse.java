package com.tcagent.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO for VM registration response.
 * This is received from the management server after registration.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VmRegistrationResponse {
    
    private String status;
    private Long vmId;
    private String hostId;
    private String message;
} 