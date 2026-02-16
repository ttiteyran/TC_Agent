package com.tcagent.service;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import com.tcagent.dto.AgentSessionReportDto.ActiveRdpConnection;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Windows Session Monitor using Windows Terminal Services API (wtsapi32.dll) via JNA.
 * Monitors active RDP sessions on Windows VMs for license enforcement.
 */
@Service
@Slf4j
public class WindowsSessionMonitor {
    
    /**
     * JNA interface for Windows Terminal Services API
     * Using StdCallLibrary for proper Windows calling convention
     */
    public interface Wtsapi32 extends StdCallLibrary {
        Wtsapi32 INSTANCE = Native.load("wtsapi32", Wtsapi32.class);
        
        int WTS_CURRENT_SERVER_HANDLE = 0;
        
        /**
         * Enumerates all sessions on the terminal server
         * Maps to WTSEnumerateSessionsW (Unicode version)
         */
        boolean WTSEnumerateSessionsW(
            Pointer hServer, 
            int Reserved, 
            int Version,
            PointerByReference ppSessionInfo, 
            IntByReference pCount
        );
        
        /**
         * Frees memory allocated by WTS functions
         */
        void WTSFreeMemory(Pointer pMemory);
        
        /**
         * Retrieves session information
         * Maps to WTSQuerySessionInformationW (Unicode version)
         */
        boolean WTSQuerySessionInformationW(
            Pointer hServer, 
            int SessionId, 
            int WTSInfoClass,
            PointerByReference ppBuffer, 
            IntByReference pBytesReturned
        );
    }
    
    /**
     * WTS_CONNECTSTATE_CLASS enumeration
     * Defines the connection state of a Terminal Services session
     */
    public static class WTS_CONNECTSTATE_CLASS {
        public static final int WTSActive = 0;       // ✅ User actively connected
        public static final int WTSConnected = 1;
        public static final int WTSConnectQuery = 2;
        public static final int WTSShadow = 3;
        public static final int WTSDisconnected = 4;  // ❌ Logged in but not connected
        public static final int WTSIdle = 5;
        public static final int WTSListen = 6;
        public static final int WTSReset = 7;
        public static final int WTSDown = 8;
        public static final int WTSInit = 9;
    }
    
    /**
     * WTS_SESSION_INFO structure
     * Contains information about a Terminal Services session
     */
    @Structure.FieldOrder({"SessionId", "pWinStationName", "State"})
    public static class WTS_SESSION_INFO extends Structure {
        public int SessionId;
        public String pWinStationName;
        public int State;
        
        public WTS_SESSION_INFO() {
            super();
        }
        
        public WTS_SESSION_INFO(Pointer p) {
            super(p);
            read();
        }
    }
    
    /**
     * WTS_CLIENT_ADDRESS structure
     * Contains the client IP address information
     */
    @Structure.FieldOrder({"AddressFamily", "Address"})
    public static class WTS_CLIENT_ADDRESS extends Structure {
        public int AddressFamily;  // AF_INET = 2 (IPv4), AF_INET6 = 23 (IPv6)
        public byte[] Address = new byte[20];  // IP address bytes
        
        public WTS_CLIENT_ADDRESS() {
            super();
        }
        
        public WTS_CLIENT_ADDRESS(Pointer p) {
            super(p);
            read();
        }
        
        /**
         * Converts the address bytes to a readable IP string
         */
        public String toIpString() {
            if (AddressFamily == 2) { // AF_INET (IPv4)
                // IPv4 address is in bytes 2-5 (skip first 2 bytes)
                return String.format("%d.%d.%d.%d",
                    Address[2] & 0xFF,
                    Address[3] & 0xFF,
                    Address[4] & 0xFF,
                    Address[5] & 0xFF);
            } else if (AddressFamily == 23) { // AF_INET6 (IPv6)
                // IPv6 address formatting (simplified)
                StringBuilder sb = new StringBuilder();
                for (int i = 2; i < 18; i += 2) {
                    if (i > 2) sb.append(":");
                    sb.append(String.format("%02x%02x", Address[i] & 0xFF, Address[i+1] & 0xFF));
                }
                return sb.toString();
            }
            return "";
        }
    }
    
    // WTS Information Class constants
    private static final int WTSUserName = 5;
    private static final int WTSClientAddress = 14;
    private static final int WTSClientName = 10;
    
    /**
     * Gets list of ACTIVELY CONNECTED RDP sessions.
     * CRITICAL: Only returns ACTIVE connections, not disconnected users!
     * 
     * @return List of active RDP connections
     */
    public List<ActiveRdpConnection> getActiveRdpConnections() {
        List<ActiveRdpConnection> connections = new ArrayList<>();
        
        PointerByReference ppSessionInfo = new PointerByReference();
        IntByReference pCount = new IntByReference();
        
        try {
            // Enumerate all sessions on the local server
            boolean result = Wtsapi32.INSTANCE.WTSEnumerateSessionsW(
                new Pointer(Wtsapi32.WTS_CURRENT_SERVER_HANDLE),
                0, 1, ppSessionInfo, pCount
            );
            
            if (!result) {
                log.error("Failed to enumerate Windows sessions");
                return connections;
            }
            
            int count = pCount.getValue();
            Pointer pSessionInfo = ppSessionInfo.getValue();
            
            // Read the array of session info structures from memory
            WTS_SESSION_INFO firstSession = new WTS_SESSION_INFO(pSessionInfo);
            WTS_SESSION_INFO[] sessions = (WTS_SESSION_INFO[]) firstSession.toArray(count);
            
            log.debug("Found {} total Windows sessions", count);
            
            // Process each session
            for (WTS_SESSION_INFO session : sessions) {
                // ⚠️ CRITICAL: Only include ACTIVE connections
                // Disconnected users should NOT count toward license limits
                if (session.State == WTS_CONNECTSTATE_CLASS.WTSActive) {
                    
                    // Skip Session 0 (Services/Console session - system only)
                    if (session.SessionId == 0) {
                        log.trace("Skipping Session 0 (Services session)");
                        continue;
                    }
                    
                    String username = getSessionInfo(session.SessionId, WTSUserName);
                    
                    // Skip system sessions and service accounts
                    if (isSystemAccount(username)) {
                        log.trace("Skipping system account: sessionId={}, username={}", 
                                 session.SessionId, username);
                        continue;
                    }
                    
                    // Get client information
                    String clientName = getSessionInfo(session.SessionId, WTSClientName);
                    String clientIp = getClientIpAddress(session.SessionId);
                    
                    log.debug("Found ACTIVE RDP session: user={}, sessionId={}, client={}, ip={}", 
                             username, session.SessionId, clientName, clientIp);
                    
                    // Build connection object
                    connections.add(ActiveRdpConnection.builder()
                        .username(username)
                        .sessionId(String.valueOf(session.SessionId))
                        .connectionState("ACTIVE")
                        .clientIpAddress(clientIp)
                        .clientHostname(clientName)
                        .connectionTime(LocalDateTime.now())
                        .loginTime(LocalDateTime.now())
                        .build());
                }
            }
            
            // Free allocated memory
            Wtsapi32.INSTANCE.WTSFreeMemory(ppSessionInfo.getValue());
            
        } catch (Exception e) {
            log.error("Error querying Windows sessions: {}", e.getMessage(), e);
        }
        
        log.info("Found {} ACTIVE RDP connections", connections.size());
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
        
        // Convert to uppercase for case-insensitive comparison
        String upperUsername = username.toUpperCase().trim();
        
        // Filter out Windows system accounts
        if (upperUsername.equals("SYSTEM") ||
            upperUsername.equals("LOCAL SERVICE") ||
            upperUsername.equals("NETWORK SERVICE") ||
            upperUsername.equals("ADMINISTRATOR")) {  // Optional: filter built-in admin
            return true;
        }
        
        // Filter accounts with special prefixes/suffixes
        if (upperUsername.startsWith("DWM-") ||          // Desktop Window Manager
            upperUsername.startsWith("UMFD-") ||         // User Mode Font Driver
            upperUsername.startsWith("NT AUTHORITY\\") || // NT Authority accounts
            upperUsername.endsWith("$")) {               // Machine/Service accounts
            return true;
        }
        
        return false;
    }
    
    /**
     * Gets the client IP address for a specific session
     * 
     * @param sessionId The session ID
     * @return The client IP address as a string, or empty string if not available
     */
    private String getClientIpAddress(int sessionId) {
        PointerByReference ppBuffer = new PointerByReference();
        IntByReference pBytesReturned = new IntByReference();
        
        try {
            boolean result = Wtsapi32.INSTANCE.WTSQuerySessionInformationW(
                new Pointer(Wtsapi32.WTS_CURRENT_SERVER_HANDLE),
                sessionId, WTSClientAddress, ppBuffer, pBytesReturned
            );
            
            if (result && ppBuffer.getValue() != null) {
                WTS_CLIENT_ADDRESS clientAddress = new WTS_CLIENT_ADDRESS(ppBuffer.getValue());
                String ipAddress = clientAddress.toIpString();
                Wtsapi32.INSTANCE.WTSFreeMemory(ppBuffer.getValue());
                
                // Return empty string if IP is 0.0.0.0 (console session)
                if ("0.0.0.0".equals(ipAddress)) {
                    return "";
                }
                
                return ipAddress;
            }
        } catch (Exception e) {
            log.trace("Failed to get client IP: sessionId={}, error={}", 
                     sessionId, e.getMessage());
        }
        
        return "";
    }
    
    /**
     * Retrieves specific session information from Windows
     * 
     * @param sessionId The session ID
     * @param infoClass The type of information to retrieve
     * @return The requested information as a string, or null if not available
     */
    private String getSessionInfo(int sessionId, int infoClass) {
        PointerByReference ppBuffer = new PointerByReference();
        IntByReference pBytesReturned = new IntByReference();
        
        try {
            boolean result = Wtsapi32.INSTANCE.WTSQuerySessionInformationW(
                new Pointer(Wtsapi32.WTS_CURRENT_SERVER_HANDLE),
                sessionId, infoClass, ppBuffer, pBytesReturned
            );
            
            if (result && ppBuffer.getValue() != null) {
                String value = ppBuffer.getValue().getWideString(0);
                Wtsapi32.INSTANCE.WTSFreeMemory(ppBuffer.getValue());
                return value;
            }
        } catch (Exception e) {
            log.trace("Failed to get session info: sessionId={}, class={}, error={}", 
                     sessionId, infoClass, e.getMessage());
        }
        
        return null;
    }
}
