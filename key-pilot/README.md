# Key-Pilot 🔑

> **Production-grade RSA key lifecycle controller** featuring atomic OpenSSL key generation, cryptographic modulus verification, safe key distribution, Rich CLI formatting, and an interactive real-time Terminal UI (TUI) dashboard.

Built with the same architecture, terminal theme, and cross-platform launcher conventions as **Compose-Pilot** and **Service-Manager**, targeting **Python 3.10+** with Rich CLI styling and automatic `.venv` provisioning.

---

## 📑 Table of Contents

1. [Architecture](#-architecture)
2. [CLI Command Reference](#-cli-command-reference)
3. [Interactive TUI Dashboard (`key-pilot ui`)](#-interactive-tui-dashboard-key-pilot-ui)
4. [Supported Invocation Methods](#-supported-invocation-methods)
5. [Configuration & Environment Variables](#-configuration--environment-variables)
6. [Testing & Verification](#-testing--verification)

---

## 🏗 Architecture

```mermaid
graph TD
    User["Developer / CI Pipeline"] --> CLI["key-pilot CLI / TUI"]

    subgraph UI_Layer ["Presentation & Interaction"]
        CLI --> Console["PilotConsole (Rich Theme & Symbols)"]
        CLI --> Tables["Status, Validation & Config Tables"]
        CLI --> GenUI["Live Interactive Generation Pipeline"]
        CLI --> TUI["Live Terminal Dashboard (TUI)"]
        CLI --> Prompts["Safety Confirmations & Prompts"]
    end

    subgraph Core_Layer ["Core Lifecycle Controller"]
        CLI --> Controller["KeyLifecycleController"]
        Controller --> ConfigMgr["Config Discovery & Validation"]
        Controller --> OpenSSLEngine["OpenSSLEngine (Atomic Generation & Modulus Hashing)"]
    end

    subgraph System_Layer ["System & Cryptography"]
        OpenSSLEngine --> OpenSSL["openssl CLI (genpkey / rsa)"]
        OpenSSLEngine --> PEM["PEM Key Files (0600 Private Key Permissions)"]
    end
```

---

## 🚀 CLI Command Reference

### Global Options
Options can be placed before or after the subcommand:

| Flag | Description | Default |
| :--- | :--- | :--- |
| `--path <dir>` | Target directory for RSA keys | `./key` |
| `-b, --bits <size>` | RSA key length in bits (min `512`) | `2048` |
| `--private <file>` | Private key filename | `private_key.pem` |
| `--public <file>` | Public key filename | `public_key.pem` |
| `-d, --dest <dir>` | Destination folder for `copy` | `./key_copy` |
| `-p, --project-name <name>` | Override display project name | Working dir name |
| `--config <file>` | Alternate JSON settings file | `.key-pilot.json` |
| `-f, --force` | Skip overwrite / removal confirmations | `false` |
| `--dry-run` | Preview operations without modifying files | `false` |
| `--no-color` | Disable ANSI colors and emojis | Auto-detected |

### Lifecycle Commands

| Command | Description |
| :--- | :--- |
| `generate [--force]` | Atomically generate RSA private/public key pair and verify modulus |
| `validate` / `verify` | Cryptographically validate private & public key modulus (MD5 & SHA-256) |
| `copy <both\|private\|public> [-d <dir>]` | Safely copy selected key(s) to destination folder |
| `remove <both\|private\|public> [-f]` | Remove selected key(s) with interactive confirmation |
| `status` / `ps` | Inspect key files, permissions, bit strength, and fingerprints |
| `pick <both\|private\|public>` | Display resolved key file path(s) |
| `config` / `settings [--save]` | View or interactively update configuration |
| `ui` / `dashboard` / `tui` | Launch full-terminal interactive TUI dashboard |
| `help` | Show command reference and active configuration |

---

## 🖥️ Interactive TUI Dashboard (`key-pilot ui`)

Launch the live dashboard:

```powershell
.\key-pilot.ps1 ui
```

Hotkeys inside the dashboard:
- `[g]` Generate new RSA key pair (with overwrite safety confirmation)
- `[v]` Validate cryptographic key pair match
- `[c]` Copy keys (`both` / `private` / `public`) to destination directory
- `[r]` Remove keys with confirmation prompt
- `[s]` Update configuration settings interactively
- `[h]` Refresh key inspection
- `[q]` Quit dashboard

---

## ⚡ Supported Invocation Methods

All wrapper scripts automatically create `.venv` and install `rich` on first run if `.venv` does not exist:

- **PowerShell (Windows):**
  ```powershell
  .\key-pilot.ps1 status
  .\key-pilot.ps1 generate
  ```
- **Command Prompt (Windows):**
  ```cmd
  key-pilot.bat status
  key-pilot.cmd validate
  ```
- **Bash (Linux / macOS / Git Bash):**
  ```bash
  ./key-pilot status
  ./key-pilot generate
  ```

---

## ⚙️ Configuration & Environment Variables

Precedence order (highest to lowest):
1. CLI flags (`--path`, `--bits`, `--private`, `--public`, `--dest`)
2. Environment variables:
   - `KEY_PILOT_PATH`
   - `KEY_PILOT_BITS`
   - `KEY_PILOT_PRIVATE`
   - `KEY_PILOT_PUBLIC`
   - `KEY_PILOT_DEST`
   - `KEY_PILOT_PROJECT_NAME`
3. Persisted `.key-pilot.json` (created via `key-pilot settings` or `--save`)
4. Built-in defaults (`./key`, `2048`, `private_key.pem`, `public_key.pem`, `./key_copy`)

---

## 🧪 Testing & Verification

```powershell
cd key-pilot
.\.venv\Scripts\python.exe -m pytest -v
```
