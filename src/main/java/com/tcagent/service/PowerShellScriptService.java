package com.tcagent.service;

import com.tcagent.config.AgentProperties;
import com.tcagent.model.ScriptExecutionRequest;
import com.tcagent.model.ScriptExecutionResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Service responsible for executing PowerShell scripts to update user environment variables
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PowerShellScriptService {
    
    private final AgentProperties agentProperties;
    
    private static final String POWERSHELL_EXE = "powershell.exe";
    private static final String PWSH_EXE = "pwsh.exe";
    private static final int DEFAULT_TIMEOUT_SECONDS = 30;
    
    /**
     * Get the configured timeout for script execution
     */
    private int getScriptTimeoutSeconds() {
        return agentProperties.getRdpEvents() != null ? 
            agentProperties.getRdpEvents().getScriptTimeoutSeconds() : DEFAULT_TIMEOUT_SECONDS;
    }
    
    /**
     * Execute PowerShell script to update user environment variable with MAC address
     * 
     * @param request The script execution request containing username and MAC address
     * @return ScriptExecutionResponse with execution results
     */
    @Retryable(
            value = {Exception.class},
            maxAttemptsExpression = "#{@agentProperties.retry.maxAttempts}",
            backoff = @Backoff(
                    delayExpression = "#{@agentProperties.retry.initialInterval}",
                    multiplierExpression = "#{@agentProperties.retry.multiplier}"
            )
    )
    public ScriptExecutionResponse updateUserEnvironmentVariable(ScriptExecutionRequest request) {
        log.info("Executing PowerShell script to update environment variable for user: {} with MAC: {}", 
                 request.getUserName(), request.getVariableValue());
        
        long startTime = System.currentTimeMillis();
        LocalDateTime executedAt = LocalDateTime.now();
        
        try {
            // Get the PowerShell script file path and build command
            String scriptPath = getScriptFilePath(request);
            List<String> command = buildPowerShellCommand(scriptPath, request);
            
            // Execute the command
            ProcessBuilder processBuilder = new ProcessBuilder(command);
            processBuilder.redirectErrorStream(false); // Keep error stream separate
            
            log.debug("Executing PowerShell command: {}", String.join(" ", command));
            
            Process process = processBuilder.start();
            
            // Read output and error streams
            StringBuilder output = new StringBuilder();
            StringBuilder errorOutput = new StringBuilder();
            
            // Start threads to read both streams
            Thread outputReader = new Thread(() -> readStream(process.getInputStream(), output));
            Thread errorReader = new Thread(() -> readStream(process.getErrorStream(), errorOutput));
            
            outputReader.start();
            errorReader.start();
            
            // Wait for process completion with timeout
            int timeoutSeconds = getScriptTimeoutSeconds();
            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            
            if (!finished) {
                process.destroyForcibly();
                long executionTime = System.currentTimeMillis() - startTime;
                log.error("PowerShell script execution timed out after {} seconds", timeoutSeconds);
                
                return ScriptExecutionResponse.builder()
                        .successful(false)
                        .exitCode(-1)
                        .output(output.toString())
                        .errorOutput("Script execution timed out")
                        .executionTimeMs(executionTime)
                        .executedAt(executedAt)
                        .errorMessage("Script execution timed out after " + timeoutSeconds + " seconds")
                        .build();
            }
            
            // Wait for output streams to complete
            outputReader.join(5000);
            errorReader.join(5000);
            
            int exitCode = process.exitValue();
            long executionTime = System.currentTimeMillis() - startTime;
            
            boolean successful = exitCode == 0;
            String outputStr = output.toString();
            String errorOutputStr = errorOutput.toString();
            
            if (successful) {
                log.info("PowerShell script executed successfully for user: {} in {} ms", 
                         request.getUserName(), executionTime);
                log.debug("Script output: {}", outputStr);
            } else {
                log.error("PowerShell script failed for user: {} with exit code: {} in {} ms", 
                          request.getUserName(), exitCode, executionTime);
                log.error("Script error output: {}", errorOutputStr);
            }
            
            return ScriptExecutionResponse.builder()
                    .successful(successful)
                    .exitCode(exitCode)
                    .output(outputStr)
                    .errorOutput(errorOutputStr)
                    .executionTimeMs(executionTime)
                    .executedAt(executedAt)
                    .errorMessage(successful ? null : "Script execution failed with exit code: " + exitCode)
                    .build();
                    
        } catch (Exception e) {
            long executionTime = System.currentTimeMillis() - startTime;
            log.error("Error executing PowerShell script for user: {}", request.getUserName(), e);
            
            return ScriptExecutionResponse.builder()
                    .successful(false)
                    .exitCode(-1)
                    .output("")
                    .errorOutput(e.getMessage())
                    .executionTimeMs(executionTime)
                    .executedAt(executedAt)
                    .errorMessage("Script execution failed: " + e.getMessage())
                    .build();
        }
    }
    
    /**
     * Get the path to the external PowerShell script file.
     * Extracts the script from resources to a fixed location for reuse.
     */
    private String getScriptFilePath(ScriptExecutionRequest request) throws IOException {
        // Validate required parameters
        String userName = request.getUserName();
        String variableName = request.getVariableName();
        String variableValue = request.getVariableValue();
        
        if (userName == null || userName.trim().isEmpty()) {
            throw new IllegalArgumentException("Username cannot be null or empty");
        }
        if (variableName == null || variableName.trim().isEmpty()) {
            throw new IllegalArgumentException("Variable name cannot be null or empty");
        }
        if (variableValue == null || variableValue.trim().isEmpty()) {
            throw new IllegalArgumentException("Variable value cannot be null or empty");
        }
        
        // Define fixed script path in working directory
        Path scriptsDir = Path.of("scripts");
        Path scriptFile = scriptsDir.resolve("update-environment-variable.ps1");
        
        // Create scripts directory if it doesn't exist
        if (!Files.exists(scriptsDir)) {
            Files.createDirectories(scriptsDir);
        }
        
        // Extract script from resources if it doesn't exist or is outdated
        if (!Files.exists(scriptFile) || needsUpdate(scriptFile)) {
            extractScriptFromResources(scriptFile);
        }
        
        log.debug("Using PowerShell script: {}", scriptFile.toAbsolutePath());
        return scriptFile.toAbsolutePath().toString();
    }
    
    /**
     * Check if the script file needs to be updated (simple timestamp check)
     */
    private boolean needsUpdate(Path scriptFile) throws IOException {
        // For simplicity, we'll just check if file is empty or doesn't exist
        return !Files.exists(scriptFile) || Files.size(scriptFile) == 0;
    }
    
    /**
     * Extract the PowerShell script from resources to the filesystem
     */
    private void extractScriptFromResources(Path scriptFile) throws IOException {
        ClassPathResource resource = new ClassPathResource("scripts/update-environment-variable.ps1");
        
        if (!resource.exists()) {
            throw new IOException("PowerShell script file not found in resources: scripts/update-environment-variable.ps1");
        }
        
        // Copy the script directly from resources (it's already UTF-8 with BOM encoded)
        try (var inputStream = resource.getInputStream()) {
            Files.copy(inputStream, scriptFile, StandardCopyOption.REPLACE_EXISTING);
        }
        
        log.info("PowerShell script extracted to: {}", scriptFile.toAbsolutePath());
    }
    
    /**
     * Build the PowerShell command with proper arguments for external script execution
     * Tries PowerShell Core (pwsh.exe) first, falls back to Windows PowerShell (powershell.exe)
     */
    private List<String> buildPowerShellCommand(String scriptPath, ScriptExecutionRequest request) {
        List<String> command = new ArrayList<>();
        
        // Try PowerShell Core first (better UTF-8 support), then Windows PowerShell
        String powerShellExecutable = determinePowerShellExecutable();
        command.add(powerShellExecutable);
        command.add("-ExecutionPolicy");
        command.add("Bypass");
        command.add("-NoProfile");
        command.add("-NonInteractive");
        command.add("-File");
        command.add(scriptPath);
        
        // Add script parameters
        command.add("-UserName");
        command.add(request.getUserName());
        command.add("-VarName");
        command.add(request.getVariableName());
        command.add("-VarValue");
        command.add(request.getVariableValue());
        
        log.debug("Using PowerShell executable: {}", powerShellExecutable);
        return command;
    }
    
    /**
     * Determines which PowerShell executable to use.
     * Prefers PowerShell Core (pwsh.exe) if available for better UTF-8 support,
     * falls back to Windows PowerShell (powershell.exe).
     */
    private String determinePowerShellExecutable() {
        // Try PowerShell Core first (better encoding handling)
        if (isExecutableAvailable(PWSH_EXE)) {
            return PWSH_EXE;
        }
        
        // Fall back to Windows PowerShell 5.1
        return POWERSHELL_EXE;
    }
    
    /**
     * Check if a PowerShell executable is available on the system
     */
    private boolean isExecutableAvailable(String executable) {
        try {
            ProcessBuilder pb = new ProcessBuilder(executable, "-Version");
            pb.redirectErrorStream(true);
            Process process = pb.start();
            boolean finished = process.waitFor(5, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return false;
            }
            return process.exitValue() == 0;
        } catch (Exception e) {
            log.debug("PowerShell executable {} not available: {}", executable, e.getMessage());
            return false;
        }
    }
    
    
    /**
     * Read from an input stream into a StringBuilder
     */
    private void readStream(java.io.InputStream inputStream, StringBuilder output) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append(System.lineSeparator());
            }
        } catch (IOException e) {
            log.warn("Error reading stream: {}", e.getMessage());
        }
    }
}
