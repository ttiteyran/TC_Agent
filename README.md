# TC_Agent

A Java agent for collecting and reporting system resource metrics from Virtual Machines. The agent monitors CPU, Memory, and Disk usage and reports high resource utilization to a central management server.

## Features

- Collects system metrics (CPU, RAM, Disk) at configurable intervals
- Reports metrics only when resource usage exceeds 80%
- Captures local and WAN IP addresses for VM identification and grouping
- Supports multiple deployment environments with profiles
- Provides local file storage of metrics for backup and development
- Dynamic server URL resolution with multiple strategies
- Retries failed transmissions with exponential backoff
- **Netflix Eureka integration for cross-subnet service discovery**

## Quick Start

```bash
# Run in development mode (metrics stored in files only)
./gradlew bootRun

# Run with a specific management server URL
java -jar tc-agent.jar --agent.management-server.url=http://your-server:8080

# Run in production mode with Eureka service discovery
java -jar tc-agent.jar --spring.profiles.active=prod --eureka.client.serviceUrl.defaultZone=http://eureka-server:8761/eureka/
```

## Configuration

TC_Agent offers multiple ways to configure the application to adapt to different deployment scenarios.

### Configuration Methods (In Order of Precedence)

1. Command line arguments
2. Environment variables
3. External configuration files
4. Internal application.yml (default values)

### Key Configuration Properties

| Property | Description | Default Value | Environment Variable |
|----------|-------------|---------------|---------------------|
| agent.metrics.collection-interval | Time between metric collections (ms) | 30000 | AGENT_METRICS_COLLECTION_INTERVAL |
| agent.metrics.batch-size | Number of metrics to batch before sending | 100 | AGENT_METRICS_BATCH_SIZE |
| agent.network.collect-wan-ip | Whether to collect WAN/Public IP | true | AGENT_NETWORK_COLLECT_WAN_IP |
| agent.network.wan-ip-service-url | Service URL to determine public IP | https://api.ipify.org | AGENT_NETWORK_WAN_IP_SERVICE_URL |
| agent.management-server.url | URL of the management server | http://localhost:8080 | TC_MANAGEMENT_SERVER_URL |
| agent.management-server.endpoint | API endpoint for metrics | /api/v1/metrics | TC_MANAGEMENT_SERVER_ENDPOINT |
| agent.management-server.discovery.enabled | Enable server auto-discovery | false | AGENT_MANAGEMENT_SERVER_DISCOVERY_ENABLED |
| agent.management-server.discovery.service-name | Service name for discovery | tc-management | AGENT_MANAGEMENT_SERVER_DISCOVERY_SERVICE_NAME |
| agent.development-mode.enabled | Enable development mode | true (in dev profile) | AGENT_DEVELOPMENT_MODE_ENABLED |
| agent.retry.max-attempts | Max retry attempts for failed sends | 3 | AGENT_RETRY_MAX_ATTEMPTS |
| agent.retry.initial-interval | Initial retry interval (ms) | 1000 | AGENT_RETRY_INITIAL_INTERVAL |
| agent.retry.multiplier | Backoff multiplier for retries | 2.0 | AGENT_RETRY_MULTIPLIER |
| eureka.client.serviceUrl.defaultZone | Eureka server URL(s) | http://eureka-server:8761/eureka/ | EUREKA_SERVICE_URL |
| eureka.instance.preferIpAddress | Use IP address instead of hostname | true | EUREKA_INSTANCE_PREFER_IP_ADDRESS |

## Service Discovery with Eureka

TC_Agent uses Netflix Eureka for service discovery across different subnets and networks. This provides several benefits:

1. **Automatic server discovery**: The agent automatically finds the management server
2. **Cross-subnet communication**: Works even when the agent and server are on different networks
3. **Load balancing**: Distributes metrics across multiple management server instances
4. **High availability**: Handles server failures gracefully

### Eureka Configuration

Enable Eureka service discovery by:

1. Using the production profile which has Eureka enabled by default:
   ```bash
   java -jar tc-agent.jar --spring.profiles.active=prod
   ```

2. Or explicitly configuring Eureka:
   ```bash
   java -jar tc-agent.jar --eureka.client.enabled=true --eureka.client.serviceUrl.defaultZone=http://eureka-server:8761/eureka/
   ```

3. Setting environment variables:
   ```bash
   export EUREKA_SERVICE_URL=http://eureka-server:8761/eureka/
   java -jar tc-agent.jar
   ```

For detailed instructions on setting up Eureka, refer to the [Eureka Setup Guide](docs/EUREKA_SETUP_GUIDE.md).

## Deployment Guide

### Method 1: External Configuration File

Create an `application.yml` file in one of these locations:
- `./config/application.yml` (highest priority)
- `./application.yml`

```yaml
agent:
  metrics:
    collection-interval: 60000  # 1 minute
  network:
    collect-wan-ip: true  # Set to false if VMs don't have internet access
  management-server:
    url: http://customer-management-server:8080
  development-mode:
    enabled: false  # Set to false for production

# Eureka configuration for service discovery
eureka:
  client:
    enabled: true
    serviceUrl:
      defaultZone: http://eureka-server:8761/eureka/
  instance:
    preferIpAddress: true  # Critical for cross-subnet discovery
```

### Method 2: Environment Variables

```bash
# Linux/macOS
export TC_MANAGEMENT_SERVER_URL=http://customer-server:8080
export AGENT_METRICS_COLLECTION_INTERVAL=60000
export EUREKA_SERVICE_URL=http://eureka-server:8761/eureka/
java -jar tc-agent.jar

# Windows
set TC_MANAGEMENT_SERVER_URL=http://customer-server:8080
set AGENT_METRICS_COLLECTION_INTERVAL=60000
set EUREKA_SERVICE_URL=http://eureka-server:8761/eureka/
java -jar tc-agent.jar
```

### Method 3: Command-Line Arguments

```bash
java -jar tc-agent.jar --agent.management-server.url=http://customer-server:8080 --agent.metrics.collection-interval=60000 --eureka.client.serviceUrl.defaultZone=http://eureka-server:8761/eureka/
```

### Method 4: Spring Profiles

The application comes with two pre-configured profiles:

1. `dev` (default): Enables development mode, detailed logging, Eureka disabled
2. `prod`: Disables development mode, enables Eureka, sets production-ready logging levels

```bash
# Activate production profile
java -jar tc-agent.jar --spring.profiles.active=prod
```

## Development Mode vs Production Mode

### Development Mode

When development mode is enabled:
- Metrics are only stored in local files
- No metrics are sent to the management server
- Detailed debug logging is enabled
- Eureka service discovery is disabled

```bash
# Enable development mode explicitly
java -jar tc-agent.jar --agent.development-mode.enabled=true
```

### Production Mode

When development mode is disabled:
- Metrics are stored in local files for backup
- Metrics are sent to the management server
- Default logging level is INFO
- Eureka service discovery is enabled

```bash
# Disable development mode explicitly
java -jar tc-agent.jar --agent.development-mode.enabled=false
```

## Server Discovery

TC_Agent supports multiple ways to determine the management server URL:

1. **Eureka Service Discovery**: Preferred for production (cross-subnet capable)
2. **Environment Variables**: Set `TC_MANAGEMENT_SERVER_URL`
3. **DNS Resolution**: Enable with `agent.management-server.discovery.enabled=true`
4. **Configuration**: Specify in `application.yml` or command line

The server resolver follows this priority order:
1. Environment variables (highest priority)
2. Eureka service discovery (if enabled)
3. DNS resolution (if enabled)
4. Configuration file (lowest priority)

## Metric Files

Metrics are stored as JSON files in the `metrics` directory. These files:
- Use naming format: `usage_metrics_HOSTNAME_TIMESTAMP.json`
- Are retained up to 100 files (oldest files are deleted)
- Include all system metrics, even in production mode

Example file structure:
```json
[{
  "hostId": "f8c94750-8bc4-4751-9458-97596370bad2",
  "osName": "Windows",
  "osVersion": "10 build 19045",
  "timestamp": 1740682450.703298000,
  "localIpAddresses": ["192.168.1.100", "10.0.0.15"],
  "wanIpAddress": "203.0.113.42",
  "cpuUsagePercentage": 17.356093908171896,
  "availableProcessors": 12,
  "totalMemory": 16965545984,
  "usedMemory": 14750420992,
  "freeMemory": 2215124992,
  "memoryUsagePercentage": 86.94339106982434,
  "totalDiskSpace": 1253540237312,
  "usedDiskSpace": 129126752256,
  "freeDiskSpace": 1124413485056,
  "diskUsagePercentage": 10.300965889446832
}]
```

## IP Address Collection

TC_Agent collects two types of IP addresses:

1. **Local IP Addresses**: All non-loopback IPv4 addresses from active network interfaces
2. **WAN/Public IP Address**: The external/public IP address of the VM (requires internet access)

This enables grouping metrics by IP in the management server and provides better VM identification.

### Disabling WAN IP Collection

If your VMs don't have internet access or you don't want to collect WAN IPs for privacy reasons:

```yaml
agent:
  network:
    collect-wan-ip: false
```

## Threshold Configuration

By default, metrics are only collected and reported when resource usage exceeds 80%. 
This threshold is hardcoded in the current version but can be made configurable by request.

## Docker Deployment

For containerized environments:

```dockerfile
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY build/libs/tc-agent.jar app.jar
EXPOSE 8090
ENV TC_MANAGEMENT_SERVER_URL=http://management-server:8080
ENV EUREKA_SERVICE_URL=http://eureka-server:8761/eureka/
CMD ["java", "-jar", "app.jar", "--spring.profiles.active=prod"]
```

## Troubleshooting

### Common Issues

#### Connection Refused
```
Failed to send metrics to server: Connection refused
```
**Solution**: Verify management server URL and ensure the server is running

#### Permission Denied
```
Failed to write metrics to file: Permission denied
```
**Solution**: Ensure the agent has write permissions to the metrics directory

#### Eureka Registration Issues
```
Failed to register with Eureka
```
**Solution**: Verify network connectivity to Eureka server and correct configuration

### Logs

Logs are stored in `./logs/tc-agent.log` and contain detailed information about:
- Metrics collection intervals
- Resource usage stats
- Connection issues
- File storage success/failures
- Eureka registration status

### Health Check

The application provides a health endpoint at:
```
http://localhost:8090/actuator/health
```

## Building From Source

```bash
# Build JAR file
./gradlew clean build

# Build and run
./gradlew bootRun
```

## Documentation

For detailed documentation, see the [docs](docs/) directory:

- [Developer Guide](docs/DEVELOPER_GUIDE.md) - Development setup and contribution guidelines
- [Operations Guide](docs/OPERATIONS_GUIDE.md) - Production deployment and operations
- **[RDP Event Handling](docs/RDP_EVENT_HANDLING.md) - RDP login event processing and user environment variable updates**
- **[Windows Service Deployment](docs/WINDOWS_SERVICE_DEPLOYMENT.md) - Complete customer deployment guide**
- [Eureka Setup Guide](docs/EUREKA_SETUP_GUIDE.md) - Service discovery configuration
- [Service Discovery Guide](docs/SERVICE_DISCOVERY_GUIDE.md) - Service discovery patterns

## License

This software is proprietary and confidential. 