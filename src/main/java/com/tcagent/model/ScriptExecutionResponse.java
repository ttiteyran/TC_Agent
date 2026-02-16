package com.tcagent.model;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Model representing the response from a PowerShell script execution
 */
@Data
@Builder
public class ScriptExecutionResponse {
    
    /**
     * Whether the script execution was successful
     */
    private boolean successful;
    
    /**
     * Exit code from the PowerShell script
     */
    private int exitCode;
    
    /**
     * Standard output from the script
     */
    private String output;
    
    /**
     * Error output from the script (if any)
     */
    private String errorOutput;
    
    /**
     * Execution time in milliseconds
     */
    private long executionTimeMs;
    
    /**
     * Timestamp when the script was executed
     */
    private LocalDateTime executedAt;
    
    /**
     * Error message if execution failed
     */
    private String errorMessage;
}
