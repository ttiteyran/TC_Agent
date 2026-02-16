package com.tcagent.model;

import lombok.Builder;
import lombok.Data;
import lombok.extern.jackson.Jacksonized;
import jakarta.validation.constraints.NotBlank;

import java.util.Map;

/**
 * Model representing a request to execute the PowerShell script for updating user environment variables
 */
@Data
@Builder
@Jacksonized
public class ScriptExecutionRequest {
    
    /**
     * The username for which to update the environment variable
     */
    @NotBlank(message = "Username cannot be null or empty")
    private String userName;
    
    /**
     * The variable name to set (e.g., "REMOTECLIENT_MAC")
     */
    @NotBlank(message = "Variable name cannot be null or empty")
    private String variableName;
    
    /**
     * The variable value to set (e.g., MAC address)
     */
    @NotBlank(message = "Variable value cannot be null or empty")
    private String variableValue;
    
    /**
     * Additional variables to set in the environment (optional)
     */
    private Map<String, String> additionalVariables;
    
    /**
     * Whether to force execution even if user profile doesn't exist
     */
    private boolean forceExecution;
}
