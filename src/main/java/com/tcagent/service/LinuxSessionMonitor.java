package com.tcagent.service;

import com.tcagent.dto.AgentSessionReportDto.ActiveRdpConnection;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Linux Session Monitor for tracking active SSH/VNC/RDP connections on Linux VMs.
 * Uses standard Linux commands to detect active remote sessions.
 */
@Service
@Slf4j
public class LinuxSessionMonitor {
    
    /**
     * Gets active SSH/VNC/RDP connections on Linux.
     * 
     * @return List of active connections
     */
    public List<ActiveRdpConnection> getActiveConnections() {
        List<ActiveRdpConnection> connections = new ArrayList<>();
        
        // Check for active SSH connections
        connections.addAll(getActiveSshSessions());
        
        // Add VNC/xrdp support if needed
        // connections.addAll(getActiveVncSessions());
        
        log.info("Found {} active connections on Linux", connections.size());
        return connections;
    }
    
    /**
     * Gets active SSH sessions using the 'who' command.
     * This command shows who is currently logged in to the system.
     * 
     * @return List of active SSH connections
     */
    private List<ActiveRdpConnection> getActiveSshSessions() {
        List<ActiveRdpConnection> connections = new ArrayList<>();
        
        try {
            // Run 'who' command to get active SSH sessions
            // Output format: username  pts/0  2024-01-21 10:30 (192.168.1.100)
            Process process = Runtime.getRuntime().exec("who");
            BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream())
            );
            
            String line;
            while ((line = reader.readLine()) != null) {
                // Parse the 'who' command output
                // Format: username  pts/0  2024-01-21 10:30 (192.168.1.100)
                String[] parts = line.trim().split("\\s+");
                
                // pts (pseudo-terminal slave) indicates a remote SSH session
                if (parts.length >= 1 && line.contains("pts/")) {
                    String username = parts[0];
                    String terminal = null;
                    String clientIp = null;
                    
                    // Find the terminal (pts/X)
                    for (String part : parts) {
                        if (part.startsWith("pts/")) {
                            terminal = part;
                            break;
                        }
                    }
                    
                    // Extract IP address from parentheses
                    Pattern ipPattern = Pattern.compile("\\(([^)]+)\\)");
                    Matcher matcher = ipPattern.matcher(line);
                    if (matcher.find()) {
                        clientIp = matcher.group(1);
                    }
                    
                    // Skip if username is missing or is a system account
                    if (isSystemAccount(username)) {
                        log.trace("Skipping system account: user={}, terminal={}", 
                                 username, terminal);
                        continue;
                    }
                    
                    log.debug("Found active SSH session: user={}, terminal={}, ip={}", 
                             username, terminal, clientIp);
                    
                    connections.add(ActiveRdpConnection.builder()
                        .username(username)
                        .sessionId(terminal != null ? terminal : "unknown")
                        .connectionState("ACTIVE")
                        .clientIpAddress(clientIp != null ? clientIp : "unknown")
                        .clientHostname(clientIp != null ? clientIp : "unknown")
                        .connectionTime(LocalDateTime.now())
                        .loginTime(LocalDateTime.now())
                        .build());
                }
            }
            
            reader.close();
            process.waitFor();
            
        } catch (Exception e) {
            log.error("Error checking SSH sessions: {}", e.getMessage(), e);
        }
        
        log.debug("Found {} active SSH sessions", connections.size());
        return connections;
    }
    
    /**
     * Checks if a username belongs to a system account that should be filtered out.
     * 
     * @param username The username to check
     * @return true if this is a system account, false otherwise
     */
    private boolean isSystemAccount(String username) {
        if (username == null || username.isEmpty()) {
            return true;
        }
        
        // Convert to lowercase for case-insensitive comparison (Linux is case-sensitive but safer)
        String lowerUsername = username.toLowerCase().trim();
        
        // Filter out common Linux system accounts
        // Root and privileged accounts
        if (lowerUsername.equals("root") ||
            lowerUsername.equals("admin") ||
            lowerUsername.equals("administrator")) {
            return true;
        }
        
        // System service accounts
        if (lowerUsername.equals("daemon") ||
            lowerUsername.equals("bin") ||
            lowerUsername.equals("sys") ||
            lowerUsername.equals("sync") ||
            lowerUsername.equals("games") ||
            lowerUsername.equals("man") ||
            lowerUsername.equals("lp") ||
            lowerUsername.equals("mail") ||
            lowerUsername.equals("news") ||
            lowerUsername.equals("uucp") ||
            lowerUsername.equals("proxy") ||
            lowerUsername.equals("www-data") ||
            lowerUsername.equals("backup") ||
            lowerUsername.equals("list") ||
            lowerUsername.equals("irc") ||
            lowerUsername.equals("gnats") ||
            lowerUsername.equals("nobody") ||
            lowerUsername.equals("systemd-network") ||
            lowerUsername.equals("systemd-resolve") ||
            lowerUsername.equals("systemd-timesync") ||
            lowerUsername.equals("messagebus") ||
            lowerUsername.equals("syslog") ||
            lowerUsername.equals("_apt") ||
            lowerUsername.equals("tss") ||
            lowerUsername.equals("uuidd") ||
            lowerUsername.equals("tcpdump") ||
            lowerUsername.equals("landscape") ||
            lowerUsername.equals("pollinate") ||
            lowerUsername.equals("sshd") ||
            lowerUsername.equals("systemd-coredump") ||
            lowerUsername.equals("lxd") ||
            lowerUsername.equals("mysql") ||
            lowerUsername.equals("postgres") ||
            lowerUsername.equals("redis") ||
            lowerUsername.equals("mongodb")) {
            return true;
        }
        
        // Filter by common service account prefixes
        // SECURITY: Be specific about systemd accounts to prevent bypass
        // Don't use startsWith("systemd-") as users could create "systemd-myname"
        if (lowerUsername.startsWith("_") ||              // System accounts with underscore
            lowerUsername.startsWith("system:")) {        // System namespace accounts
            return true;
        }
        
        return false;
    }
    
    /**
     * Gets active VNC/xrdp sessions (placeholder for future implementation).
     * Can be implemented if VNC or xrdp monitoring is needed.
     * 
     * @return List of active VNC connections
     */
    @SuppressWarnings("unused")
    private List<ActiveRdpConnection> getActiveVncSessions() {
        List<ActiveRdpConnection> connections = new ArrayList<>();
        
        try {
            // Check for xrdp sessions
            // netstat -tnp | grep xrdp
            // Or check /var/run/xrdp sessions
            
            // TODO: Implement if VNC/xrdp support is needed
            log.trace("VNC/xrdp session monitoring not yet implemented");
            
        } catch (Exception e) {
            log.error("Error checking VNC sessions: {}", e.getMessage(), e);
        }
        
        return connections;
    }
}
