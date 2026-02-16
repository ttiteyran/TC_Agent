package com.tcagent.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Enumeration;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * Configuration for Service Discovery.
 * Uses reflection to load Eureka classes at runtime to avoid compile-time dependency issues.
 * This allows the application to function properly even if Spring Cloud dependencies
 * are not available on the classpath.
 * 
 * NOTE: This entire class is currently disabled and preserved for future use.
 * We are currently using only the configuration file for server URL.
 */
@Configuration
// Changed to false to disable this config completely
@ConditionalOnProperty(name = "agent.management-server.discovery.enabled", havingValue = "false", matchIfMissing = false)
@ConditionalOnClass(name = "org.springframework.cloud.client.discovery.EnableDiscoveryClient")
public class DiscoveryClientConfig {

    /**
     * This configuration is active only when discovery is enabled
     */
    @Configuration
    @ConditionalOnProperty(name = "agent.management-server.discovery.enabled", havingValue = "true")
    public static class EurekaDiscoveryEnabledConfig {
    
        /**
         * Dynamically enable discovery client using reflection to avoid compile-time dependencies
         */
        @Bean
        @ConditionalOnClass(name = "org.springframework.cloud.client.discovery.EnableDiscoveryClient")
        public Object enableDiscoveryClient() {
            try {
                // Try to find and apply the EnableDiscoveryClient annotation
                Class.forName("org.springframework.cloud.client.discovery.EnableDiscoveryClient");
                // Return a marker bean to indicate success
                return new Object();
            } catch (ClassNotFoundException e) {
                // If the class is not found, that's okay, just don't enable discovery
                return null;
            }
        }
    }
    
    /**
     * This configuration is active only when discovery is disabled 
     * and ensures Eureka client is not started
     */
    @Configuration
    @ConditionalOnProperty(name = "agent.management-server.discovery.enabled", havingValue = "false", matchIfMissing = true)
    public static class EurekaDiscoveryDisabledConfig {
        
        /**
         * Disables Eureka client registration and fetching
         */
        @Bean
        public Object disableEurekaClientConfig() {
            // This bean is just a marker that will be activated when 
            // discovery is disabled. The presence of this configuration
            // class with the property condition will prevent 
            // auto-configuration of Eureka client.
            return new Object();
        }
    }
    
    /**
     * Creates Eureka client config bean if available
     * Currently disabled and preserved for future use.
     */
    @Bean
    @ConditionalOnClass(name = "org.springframework.cloud.netflix.eureka.EurekaClientConfigBean")
    public Object eurekaClientConfig() {
        /* Disabled for now
        try {
            // Use reflection to create EurekaClientConfigBean
            Class<?> configClass = Class.forName("org.springframework.cloud.netflix.eureka.EurekaClientConfigBean");
            Object clientConfig = configClass.getDeclaredConstructor().newInstance();
            
            // Call setHealthCheckEnabled
            Method setHealthCheckEnabledMethod = configClass.getMethod("setHealthCheckEnabled", boolean.class);
            setHealthCheckEnabledMethod.invoke(clientConfig, true);
            
            // Set registry fetch interval
            Method setRegistryFetchIntervalMethod = configClass.getMethod("setRegistryFetchIntervalSeconds", int.class);
            setRegistryFetchIntervalMethod.invoke(clientConfig, 30);
            
            // Set connect timeout
            Method setConnectTimeoutMethod = configClass.getMethod("setEurekaServerConnectTimeoutSeconds", int.class);
            setConnectTimeoutMethod.invoke(clientConfig, 10);
            
            // Set read timeout
            Method setReadTimeoutMethod = configClass.getMethod("setEurekaServerReadTimeoutSeconds", int.class);
            setReadTimeoutMethod.invoke(clientConfig, 30);
            
            return clientConfig;
        } catch (Exception e) {
            // Log error but don't fail
            return null;
        }
        */
        return null; // Always return null to disable Eureka client config
    }
    
    /**
     * Creates Eureka instance config bean if available
     * Currently disabled and preserved for future use.
     */
    @Bean
    @ConditionalOnClass(name = "org.springframework.cloud.netflix.eureka.EurekaInstanceConfigBean")
    public Object eurekaInstanceConfig(Environment env) {
        /* Disabled for now
        try {
            // First get the InetUtils class
            Class<?> inetUtilsClass = Class.forName("org.springframework.cloud.commons.util.InetUtils");
            
            // We need to create an InetUtils instance, but it requires a properties object
            Class<?> inetUtilsPropertiesClass = Class.forName("org.springframework.cloud.commons.util.InetUtilsProperties");
            Object inetUtilsProperties = inetUtilsPropertiesClass.getDeclaredConstructor().newInstance();
            
            // Create the InetUtils instance
            Constructor<?> inetUtilsConstructor = inetUtilsClass.getConstructor(inetUtilsPropertiesClass);
            Object inetUtils = inetUtilsConstructor.newInstance(inetUtilsProperties);
            
            // Create the EurekaInstanceConfigBean
            Class<?> configClass = Class.forName("org.springframework.cloud.netflix.eureka.EurekaInstanceConfigBean");
            Constructor<?> configConstructor = configClass.getConstructor(inetUtilsClass);
            Object config = configConstructor.newInstance(inetUtils);
            
            // Set preferIpAddress
            Method setPreferIpAddressMethod = configClass.getMethod("setPreferIpAddress", boolean.class);
            setPreferIpAddressMethod.invoke(config, true);
            
            // Get an IP address to use
            String ipAddress = findNonLoopbackAddress();
            if (ipAddress != null) {
                // Set IP address
                Method setIpAddressMethod = configClass.getMethod("setIpAddress", String.class);
                setIpAddressMethod.invoke(config, ipAddress);
                
                // Set port
                int port = env.getProperty("server.port", Integer.class, 8090);
                Method setNonSecurePortMethod = configClass.getMethod("setNonSecurePort", int.class);
                setNonSecurePortMethod.invoke(config, port);
                
                // Set instance ID
                String instanceId = ipAddress + ":" + port;
                Method setInstanceIdMethod = configClass.getMethod("setInstanceId", String.class);
                setInstanceIdMethod.invoke(config, instanceId);
                
                // Set hostname
                Method setHostnameMethod = configClass.getMethod("setHostname", String.class);
                setHostnameMethod.invoke(config, ipAddress);
            }
            
            // Set lease renewal interval
            Method setLeaseRenewalMethod = configClass.getMethod("setLeaseRenewalIntervalInSeconds", int.class);
            setLeaseRenewalMethod.invoke(config, 30);
            
            // Set lease expiration 
            Method setLeaseExpirationMethod = configClass.getMethod("setLeaseExpirationDurationInSeconds", int.class);
            setLeaseExpirationMethod.invoke(config, 90);
            
            return config;
        } catch (Exception e) {
            // Log error but don't fail
            return null;
        }
        */
        return null; // Always return null to disable Eureka instance config
    }
    
    /**
     * Helper method to find the non-loopback IP address of this instance.
     * Useful for cross-subnet communication.
     * Currently disabled and preserved for future use.
     */
    private String findNonLoopbackAddress() {
        /* Disabled for now
        try {
            Enumeration<NetworkInterface> networkInterfaces = NetworkInterface.getNetworkInterfaces();
            while (networkInterfaces.hasMoreElements()) {
                NetworkInterface networkInterface = networkInterfaces.nextElement();
                
                // Skip inactive or loopback interfaces
                if (!networkInterface.isUp() || networkInterface.isLoopback()) {
                    continue;
                }
                
                // Try to find a suitable IP
                Enumeration<InetAddress> addresses = networkInterface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (!address.isLoopbackAddress() && address.getHostAddress().matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (SocketException e) {
            // Fall back to default behavior
        }
        */
        return null;
    }
} 