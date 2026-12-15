# Service Manager (Local Process Controller)

A production-grade, sequential local microservice orchestrator for Windows, Linux, and macOS with zero Docker dependencies. Built with Python and Rich to mirror the interactive TUI experience, animations, spinners, and CLI ergonomics of **Compose-Pilot**.

---

## 🌟 Key Features

1. **Strict Sequential Startup Order (`1 → 2 → ... → N`)**:
   - Services launch sequentially according to their exact declaration order in `service.yaml`.
   - Each service must pass its TCP socket and HTTP Actuator health check (`health_url`) before the next service begins.
2. **10-Second Animated Cooldown Barrier**:
   - Enforces a real-time animated 10-second cooldown timer between consecutive service starts with dynamic countdown progress bars.
3. **Graceful Reverse Teardown (`N → ... → 2 → 1`)**:
   - Ingress proxies and API gateways are stopped first, followed downstream by core microservices and configuration registries.
   - Cleans up child processes via process trees (`taskkill /T /F` on Windows, process groups on POSIX).
4. **Rich Interactive Live TUI**:
   - Top summary banner, dynamic progress bar, real-time service status table, and rolling activity feed.
5. **Interactive Logs & Menu Picker**:
   - Live stream single service or interleaved multi-service logs with color badges.
   - Interactive prompt when no service is specified.
6. **Zero Docker Overhead**:
   - Runs native host processes (`gradlew.bat bootRun`, `python`, `node`, etc.) directly on your machine.

---

## 🚀 Quick Start

Run from the root or inside the `service-manager/` folder:

```powershell
# Display help and discovered services
.\service-manager.ps1 help

# Validate service.yaml configuration
.\service-manager.ps1 config

# Check health and status of all services
.\service-manager.ps1 status

# Start all services sequentially with live TUI and 10s cooldown
.\service-manager.ps1 start

# Start only a specific service
.\service-manager.ps1 start user-service

# Stop all services (reverse teardown)
.\service-manager.ps1 stop

# Stop a specific service
.\service-manager.ps1 stop user-service

# Follow live logs (interactive menu if service is omitted)
.\service-manager.ps1 logs
.\service-manager.ps1 logs user-service
```

---

## 📋 Available Commands

| Command | Description |
|---|---|
| `start [service]` | Start all services in YAML order or a specific service (with live TUI) |
| `stop [service]` | Stop all services in reverse order or a specific service |
| `stop [service] -f` | Stop without interactive confirmation prompt |
| `restart [service]` | Restart all services or a specific service |
| `status`, `ps` | Display status table, PIDs, ports, and active endpoints |
| `logs [svc] [n]` | Stream live logs (interactive picker if omitted, `n` = lines) |
| `config`, `validate` | Validate and display resolved configuration table |
| `ui`, `dashboard`, `tui` | Launch real-time full-terminal interactive dashboard |
| `help` | Show usage and discovered services |

---

## ⚙️ Configuration (`service.yaml`)

```yaml
project_name: "fraud-safe-digital-banking-system"
project_root: ".."
delay_between_services: 10  # 10s cooldown between consecutive services

global_env:
  ENVIRONMENT: "development"
  CONFIG_SERVER_URL: "http://127.0.0.1:8888"

local_services:
  - name: config-server
    display_name: "Spring Cloud Config Server"
    directory: "services/config-server"
    exec_start: "gradlew.bat bootRun"
    port: 8888
    health_url: "http://127.0.0.1:8888/actuator/health"
    startup_timeout: 90
    env:
      PORT: "8888"
```
