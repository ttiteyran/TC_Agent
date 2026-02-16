# TC Agent Installation Guide

## Overview

The TC Agent is a Java-based application that runs on virtual machines to collect system metrics and send them to the TC Management Server.

## System Requirements

- Java 17 or higher
- 512MB RAM minimum (1GB recommended)
- 100MB free disk space

## Installation Steps

1. Extract the distribution zip file to your preferred installation directory:
   ```bash
   unzip tc-agent-1.0.0.zip -d /opt/tc-agent
   ```

2. Configure the application by editing the `application.yml` file:
   ```bash
   cd /opt/tc-agent
   nano application.yml
   ```
   
   At minimum, you should update the following settings:
   - `agent.management-server.url`: Set to the URL of your TC Management Server
   - `agent.development-mode.enabled`: Set to `false` for production use
   - Update any other settings as needed for your environment

## Running the Application

### Starting the Agent

```bash
java -jar tc-agent-1.0.0.jar
```

For production environments, we recommend running the agent as a service.

### Running as a Service (Linux)

1. Create a systemd service file:
   ```bash
   sudo nano /etc/systemd/system/tc-agent.service
   ```

2. Add the following content:
   ```
   [Unit]
   Description=TC Agent Service
   After=network.target

   [Service]
   Type=simple
   User=tc-agent
   WorkingDirectory=/opt/tc-agent
   ExecStart=/usr/bin/java -jar /opt/tc-agent/tc-agent-1.0.0.jar
   Restart=on-failure
   RestartSec=10
   StandardOutput=syslog
   StandardError=syslog
   SyslogIdentifier=tc-agent

   [Install]
   WantedBy=multi-user.target
   ```

3. Enable and start the service:
   ```bash
   sudo systemctl enable tc-agent
   sudo systemctl start tc-agent
   ```

### Running as a Service (Windows)

1. Install the Windows Service Wrapper (WinSW):
   Download from: https://github.com/winsw/winsw/releases

2. Create a configuration file named `tc-agent-service.xml`:
   ```xml
   <service>
     <id>tc-agent</id>
     <name>TC Agent Service</name>
     <description>TC Agent for VM Metrics Collection</description>
     <executable>java</executable>
     <arguments>-jar tc-agent-1.0.0.jar</arguments>
     <logmode>rotate</logmode>
   </service>
   ```

3. Install and start the service:
   ```
   winsw.exe install tc-agent-service.xml
   winsw.exe start tc-agent-service.xml
   ```

## Verification

To verify the agent is running properly:

1. Check the log file at `logs/tc-agent.log`
2. Verify metrics are being collected by checking the log for collection activities
3. Check that the agent can connect to the management server by looking for successful connection messages

## Troubleshooting

Common issues:

1. **Connection failures to management server**
   - Verify the management server URL in application.yml
   - Check network connectivity and firewall settings

2. **Permission issues**
   - Ensure the user running the agent has sufficient permissions

3. **JVM memory issues**
   - Adjust JVM memory settings with -Xms and -Xmx options

## Support

For additional support, please contact your TC administrator or refer to the documentation. 