# Multi-Platform Code Separation Guide

PharmaFlow is structured so all React UI components (`frontend/src/components/`) and API services (`frontend/src/services/`) remain **100% platform-agnostic**. Every target-specific concern—storage, receipt printing, file downloads, and backend base URL resolution—is separated into dedicated modules under `pharmaflow-pms/frontend/src/platform/`.

---

## Platform Directory Layout

```text
pharmaflow-pms/frontend/src/platform/
├── contracts.ts                       # Shared interfaces (StorageAdapter, PrinterAdapter, FileExportAdapter, ApiClient)
├── tauriBridge.ts                     # Optional Tauri v2 IPC runtime detector & command invoker
├── httpClient.ts                      # Transport-agnostic HTTP client + ApiError
├── runtime.ts                         # Detects target OS/runtime and builds the active PlatformRuntime
├── storage.ts                         # Public StorageAdapter facade used by UI
├── printer.ts                         # Public PrinterAdapter facade used by ReceiptPreviewModal
├── apiClient.ts                       # Public ApiClient facade used by pharmaApi
└── adapters/
    ├── web/
    │   ├── webStorage.ts              # window.localStorage + memory fallback
    │   ├── webPrinter.ts              # CSS @media print isolation (80MM / 58MM / A4)
    │   ├── webFileExport.ts           # Blob anchor download trigger
    │   ├── webNetworkResolver.ts      # Vite /api proxy & VITE_API_BASE_URL resolver
    │   └── webPlatform.ts             # Web runtime factory
    ├── desktop/
    │   ├── desktopFactory.ts          # Shared Tauri v2 desktop bridge primitives
    │   ├── macosPlatform.ts           # macOS target (WKWebView + CUPS/USB ESC-POS + Application Support)
    │   ├── windowsPlatform.ts         # Windows target (WebView2 + Win32 Spooler/RAW ESC-POS + AppData)
    │   └── linuxPlatform.ts           # Linux target (WebKitGTK + CUPS /dev/usb/lp* + XDG Config)
    └── mobile/
        ├── mobileFactory.ts           # Shared mobile storage, thermal print & share-sheet bridge
        ├── androidPlatform.ts         # Android target (Bluetooth SPP ESC-POS / PrintManager + LAN discovery)
        └── iosPlatform.ts             # iOS / iPadOS target (BLE ESC-POS / AirPrint + Share Sheet)
```

---

## How Each Platform Target Works

| Target | Entry Factory | Storage Namespace | Printing Path | File Export Path | Default API URL |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Web Browser** | `createWebPlatformRuntime` | `pharmaflow.web.*` (`localStorage`) | Browser `@media print` (`80MM`/`58MM`/`A4`) | Browser Blob download | Same-origin `/api` proxy |
| **macOS** | `createMacosPlatformRuntime` | `pharmaflow.macos.*` (`plugin:store`) | `macos_print_receipt` IPC -> CUPS/USB or print sheet | `macos_save_export_file` IPC | `http://localhost:8080` (or override) |
| **Windows** | `createWindowsPlatformRuntime` | `pharmaflow.windows.*` (`plugin:store`) | `windows_print_receipt` IPC -> Win32 Spooler/RAW | `windows_save_export_file` IPC | `http://localhost:8080` (or override) |
| **Linux** | `createLinuxPlatformRuntime` | `pharmaflow.linux.*` (`plugin:store`) | `linux_print_receipt` IPC -> CUPS `/dev/usb/lp*` | `linux_save_export_file` IPC | `http://localhost:8080` (or override) |
| **Android** | `createAndroidPlatformRuntime` | `pharmaflow.android.*` (`plugin:store`) | `android_print_receipt` IPC -> BT SPP / PrintManager | `android_share_export_file` IPC | `http://10.0.2.2:8080` / LAN IP |
| **iOS** | `createIosPlatformRuntime` | `pharmaflow.ios.*` (`plugin:store`) | `ios_print_receipt` IPC -> BLE ESC-POS / AirPrint | `ios_share_export_file` IPC | `http://localhost:8080` / LAN IP |

---

## Native macOS Tauri v2 Desktop Shell (`src-tauri`)

The macOS Desktop build (`universal-apple-darwin`) lives in `pharmaflow-pms/frontend/src-tauri/` and includes:
- **Self-Contained Runtime Preparation (`pharmaflow-pms/scripts/prepare-macos-runtime.sh`)**: Packages `pharmaflow-backend.jar` and builds a minimal `jlink` Java 25 JRE into `src-tauri/resources/jre/`.
- **Dual Operating Modes**:
  - **Mode A (Main Server Mac)**: Supervises local PostgreSQL (`~/Library/Application Support/com.raysi.pharmaflow/pgdata` initialized via `initdb`) and launches the Spring Boot JAR on a local port (`18080` default), shutting both down cleanly on quit.
  - **Mode B (Secondary LAN Counter)**: Connects directly over LAN (`http://192.168.x.x:8080` or `:18080`) without spawning local DB or backend processes.
- **Native macOS Printing & System Tray**: Registers `list_system_printers`, `print_raw_escpos` (`lp -d <printer> -o raw`), `macos_print_receipt` (native print sheet with `@page` 80mm/58mm/A4 fallback), window state persistence, `Cmd+F`/`Cmd+H`/`Cmd+P` POS shortcuts, and menu bar tray actions (`Open POS Window`, `Trigger Backup Now`, `Quit PharmaFlow`).
- **Unsigned Local Testing Note**: After mounting the generated `.dmg` on another Mac, clear the macOS quarantine attribute if Gatekeeper warns about an unsigned developer build:
  ```bash
  xattr -cr /Applications/PharmaFlow.app
  ```
