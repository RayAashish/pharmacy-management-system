use serde::{Deserialize, Serialize};
use std::fs::{self, File, OpenOptions};
use std::io::{Read, Write};
use std::net::{TcpListener, TcpStream, UdpSocket};
use std::path::{Path, PathBuf};
use std::process::{Child, Command, Stdio};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};
use tauri::menu::{Menu, MenuItem, PredefinedMenuItem, Submenu};
use tauri::tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use tauri::{AppHandle, Emitter, Manager, RunEvent, State, WindowEvent};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum DesktopConnectionMode {
    Standalone,
    Client,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DesktopConfig {
    pub mode: DesktopConnectionMode,
    pub client_server_url: String,
    pub preferred_port: u16,
    pub default_printer: Option<String>,
}

impl Default for DesktopConfig {
    fn default() -> Self {
        Self {
            mode: DesktopConnectionMode::Standalone,
            client_server_url: "http://192.168.1.10:8080".to_string(),
            preferred_port: 18080,
            default_printer: None,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DesktopRuntimeStatus {
    pub mode: DesktopConnectionMode,
    pub server_url: String,
    pub local_lan_url: Option<String>,
    pub backend_port: Option<u16>,
    pub postgres_port: Option<u16>,
    pub state: String,
    pub message: String,
    pub java_binary: Option<String>,
    pub postgres_binary: Option<String>,
    pub default_printer: Option<String>,
    pub app_data_dir: String,
    pub pg_data_dir: String,
    pub log_file: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SystemPrinterInfo {
    pub name: String,
    pub is_default: bool,
    pub status: String,
}

struct ManagedServices {
    config: DesktopConfig,
    status: DesktopRuntimeStatus,
    backend_child: Option<Child>,
    managed_pg: Option<(PathBuf, PathBuf, u16)>,
    app_data_dir: PathBuf,
    tray_status_item: Option<MenuItem<tauri::Wry>>,
    is_quitting: bool,
}

#[derive(Clone)]
struct SupervisorHandle(Arc<Mutex<ManagedServices>>);

fn load_config(config_path: &Path) -> DesktopConfig {
    if let Ok(raw) = fs::read_to_string(config_path) {
        if let Ok(parsed) = serde_json::from_str::<DesktopConfig>(&raw) {
            return parsed;
        }
    }
    DesktopConfig::default()
}

fn save_config(config_path: &Path, config: &DesktopConfig) {
    if let Some(parent) = config_path.parent() {
        let _ = fs::create_dir_all(parent);
    }
    if let Ok(json) = serde_json::to_string_pretty(config) {
        let _ = fs::write(config_path, json);
    }
}

fn detect_lan_ip() -> String {
    if let Ok(sock) = UdpSocket::bind("0.0.0.0:0") {
        if sock.connect("8.8.8.8:80").is_ok() {
            if let Ok(addr) = sock.local_addr() {
                let ip = addr.ip().to_string();
                if !ip.starts_with("127.") {
                    return ip;
                }
            }
        }
    }
    "127.0.0.1".to_string()
}

fn pick_available_port(preferred: u16) -> Option<u16> {
    if TcpListener::bind(("127.0.0.1", preferred)).is_ok() {
        return Some(preferred);
    }
    if let Ok(listener) = TcpListener::bind(("127.0.0.1", 0)) {
        if let Ok(addr) = listener.local_addr() {
            return Some(addr.port());
        }
    }
    None
}

fn find_postgres_bin_dir(app: &AppHandle) -> Option<PathBuf> {
    let mut candidates: Vec<PathBuf> = Vec::new();
    if let Ok(res_dir) = app.path().resource_dir() {
        candidates.push(res_dir.join("resources/postgres/bin"));
        candidates.push(res_dir.join("postgres/bin"));
    }
    candidates.extend([
        PathBuf::from("/opt/homebrew/bin"),
        PathBuf::from("/opt/homebrew/opt/postgresql@17/bin"),
        PathBuf::from("/opt/homebrew/opt/postgresql@16/bin"),
        PathBuf::from("/opt/homebrew/opt/postgresql@15/bin"),
        PathBuf::from("/usr/local/opt/postgresql@17/bin"),
        PathBuf::from("/usr/local/opt/postgresql@16/bin"),
        PathBuf::from("/usr/local/bin"),
        PathBuf::from("/Applications/Postgres.app/Contents/Versions/latest/bin"),
        PathBuf::from("/Applications/Postgres.app/Contents/Versions/17/bin"),
        PathBuf::from("/Applications/Postgres.app/Contents/Versions/16/bin"),
    ]);
    if let Ok(path_env) = std::env::var("PATH") {
        for segment in path_env.split(':') {
            if !segment.is_empty() {
                candidates.push(PathBuf::from(segment));
            }
        }
    }

    for dir in candidates {
        if dir.join("initdb").is_file() && dir.join("pg_ctl").is_file() {
            return Some(dir);
        }
    }
    None
}

fn is_executable_viable(java_bin: &Path) -> bool {
    if !java_bin.is_file() {
        return false;
    }
    Command::new(java_bin)
        .arg("-version")
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .status()
        .map(|s| s.success())
        .unwrap_or(false)
}

fn find_java_binary(app: &AppHandle) -> Option<PathBuf> {
    let mut candidates: Vec<PathBuf> = Vec::new();
    if let Ok(res_dir) = app.path().resource_dir() {
        candidates.push(res_dir.join("resources/jre/bin/java"));
        candidates.push(res_dir.join("jre/bin/java"));
    }
    if let Ok(exe) = std::env::current_exe() {
        if let Some(macos_dir) = exe.parent() {
            candidates.push(macos_dir.join("../Resources/resources/jre/bin/java"));
            candidates.push(macos_dir.join("../Resources/jre/bin/java"));
        }
    }
    if let Ok(cwd) = std::env::current_dir() {
        candidates.push(cwd.join("src-tauri/resources/jre/bin/java"));
        candidates.push(cwd.join("resources/jre/bin/java"));
    }
    if let Ok(output) = Command::new("/usr/libexec/java_home").args(["-v", "25"]).output() {
        if output.status.success() {
            let home = String::from_utf8_lossy(&output.stdout).trim().to_string();
            if !home.is_empty() {
                candidates.push(PathBuf::from(home).join("bin/java"));
            }
        }
    }
    candidates.push(PathBuf::from("/opt/homebrew/opt/openjdk@25/bin/java"));
    candidates.push(PathBuf::from("/usr/local/opt/openjdk@25/bin/java"));
    candidates.push(PathBuf::from("java"));

    for bin in candidates {
        if bin.as_os_str() == "java" {
            if let Ok(status) = Command::new("java")
                .arg("-version")
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .status()
            {
                if status.success() {
                    return Some(bin);
                }
            }
        } else if is_executable_viable(&bin) {
            return Some(bin);
        }
    }
    None
}

fn find_backend_jar(app: &AppHandle) -> Option<PathBuf> {
    let mut candidates: Vec<PathBuf> = Vec::new();
    if let Ok(res_dir) = app.path().resource_dir() {
        candidates.push(res_dir.join("resources/pharmaflow-backend.jar"));
        candidates.push(res_dir.join("pharmaflow-backend.jar"));
    }
    if let Ok(exe) = std::env::current_exe() {
        if let Some(macos_dir) = exe.parent() {
            candidates.push(macos_dir.join("../Resources/resources/pharmaflow-backend.jar"));
            candidates.push(macos_dir.join("../Resources/pharmaflow-backend.jar"));
        }
    }
    if let Ok(cwd) = std::env::current_dir() {
        candidates.push(cwd.join("src-tauri/resources/pharmaflow-backend.jar"));
        candidates.push(cwd.join("resources/pharmaflow-backend.jar"));
        candidates.push(cwd.join("../backend/target/pharmaflow-0.1.0.jar"));
        candidates.push(cwd.join("../../pharmaflow-pms/backend/target/pharmaflow-0.1.0.jar"));
    }
    candidates.into_iter().find(|p| p.is_file())
}

fn find_appcds_archive(app: &AppHandle) -> Option<PathBuf> {
    let mut candidates: Vec<PathBuf> = Vec::new();
    if let Ok(res_dir) = app.path().resource_dir() {
        candidates.push(res_dir.join("resources/pharmaflow.jsa"));
        candidates.push(res_dir.join("pharmaflow.jsa"));
    }
    if let Ok(exe) = std::env::current_exe() {
        if let Some(macos_dir) = exe.parent() {
            candidates.push(macos_dir.join("../Resources/resources/pharmaflow.jsa"));
            candidates.push(macos_dir.join("../Resources/pharmaflow.jsa"));
        }
    }
    if let Ok(cwd) = std::env::current_dir() {
        candidates.push(cwd.join("src-tauri/resources/pharmaflow.jsa"));
        candidates.push(cwd.join("resources/pharmaflow.jsa"));
    }
    candidates.into_iter().find(|p| {
        p.is_file()
            && fs::metadata(p).map(|m| m.len() > 1024).unwrap_or(false)
    })
}

fn supports_compact_object_headers(java_bin: &Path) -> bool {
    Command::new(java_bin)
        .args(["-XX:+UseCompactObjectHeaders", "-version"])
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .status()
        .map(|s| s.success())
        .unwrap_or(false)
}

fn read_pg_running_port(pg_ctl: &Path, pgdata: &Path) -> Option<u16> {
    let ok = Command::new(pg_ctl)
        .arg("-D")
        .arg(pgdata)
        .arg("status")
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .status()
        .map(|s| s.success())
        .unwrap_or(false);
    if !ok {
        return None;
    }
    if let Ok(pid_file) = fs::read_to_string(pgdata.join("postmaster.pid")) {
        if let Some(port_line) = pid_file.lines().nth(3) {
            if let Ok(port) = port_line.trim().parse::<u16>() {
                return Some(port);
            }
        }
    }
    Some(15432)
}

fn ensure_local_postgres(
    pg_bin_dir: &Path,
    pgdata: &Path,
    pgsock: &Path,
    pg_log: &Path,
) -> Result<u16, String> {
    let initdb = pg_bin_dir.join("initdb");
    let pg_ctl = pg_bin_dir.join("pg_ctl");
    let createdb = pg_bin_dir.join("createdb");
    let psql = pg_bin_dir.join("psql");

    let _ = fs::create_dir_all(pgsock);
    if let Some(parent) = pg_log.parent() {
        let _ = fs::create_dir_all(parent);
    }

    if let Some(running_port) = read_pg_running_port(&pg_ctl, pgdata) {
        return Ok(running_port);
    }

    if !pgdata.join("PG_VERSION").exists() {
        let _ = fs::create_dir_all(pgdata);
        let out = Command::new(&initdb)
            .env("LC_ALL", "C")
            .arg("-D")
            .arg(pgdata)
            .args(["-U", "pharmaflow", "-A", "trust", "--encoding=UTF8", "--locale=C"])
            .output()
            .map_err(|e| format!("Failed to invoke initdb: {e}"))?;
        if !out.status.success() {
            return Err(format!(
                "initdb failed: {}",
                String::from_utf8_lossy(&out.stderr).trim()
            ));
        }
    }

    // Safely configure local socket dir & loopback binding in postgresql.conf
    // (avoids whitespace splitting in `pg_ctl -o` for "~/Library/Application Support/...")
    let conf_path = pgdata.join("postgresql.conf");
    if let Ok(mut conf_text) = fs::read_to_string(&conf_path) {
        if !conf_text.contains("# PharmaFlow managed cluster settings") {
            let escaped_sock = pgsock.to_string_lossy().replace('\'', "''");
            conf_text.push_str(&format!(
                "\n# PharmaFlow managed cluster settings\nlisten_addresses = '127.0.0.1'\nunix_socket_directories = '{escaped_sock}'\n"
            ));
            let _ = fs::write(&conf_path, conf_text);
        }
    }

    let pg_port = pick_available_port(15432)
        .ok_or_else(|| "Unable to allocate a free local TCP port for PostgreSQL".to_string())?;
    let opts = format!(
        "-p {pg_port} -c shared_buffers=128MB -c work_mem=4MB -c maintenance_work_mem=32MB -c max_connections=30"
    );

    let start_out = Command::new(&pg_ctl)
        .env("LC_ALL", "C")
        .arg("-D")
        .arg(pgdata)
        .arg("-l")
        .arg(pg_log)
        .args(["-w", "-t", "20", "-o", &opts, "start"])
        .output()
        .map_err(|e| format!("Failed to execute pg_ctl start: {e}"))?;

    if !start_out.status.success() {
        return Err(format!(
            "pg_ctl start failed: {} {}",
            String::from_utf8_lossy(&start_out.stdout).trim(),
            String::from_utf8_lossy(&start_out.stderr).trim()
        ));
    }

    // Create pharmaflow database if missing
    let db_exists = Command::new(&psql)
        .args([
            "-h",
            "127.0.0.1",
            "-p",
            &pg_port.to_string(),
            "-U",
            "pharmaflow",
            "-d",
            "postgres",
            "-tAc",
            "SELECT 1 FROM pg_database WHERE datname='pharmaflow'",
        ])
        .output()
        .map(|o| String::from_utf8_lossy(&o.stdout).trim() == "1")
        .unwrap_or(false);

    if !db_exists {
        let create_out = Command::new(&createdb)
            .args([
                "-h",
                "127.0.0.1",
                "-p",
                &pg_port.to_string(),
                "-U",
                "pharmaflow",
                "pharmaflow",
            ])
            .output()
            .map_err(|e| format!("Failed to run createdb: {e}"))?;
        if !create_out.status.success() {
            let err_text = String::from_utf8_lossy(&create_out.stderr);
            if !err_text.contains("already exists") {
                return Err(format!("createdb failed: {}", err_text.trim()));
            }
        }
    }

    Ok(pg_port)
}

fn check_http_health(server_url: &str) -> Result<String, String> {
    let trimmed = server_url.trim().trim_end_matches('/');
    if trimmed.is_empty() {
        return Err("Server URL is empty".to_string());
    }
    let health_url = format!("{trimmed}/api/v1/health");

    if let Some(rest) = health_url.strip_prefix("http://") {
        let (host_port, path) = match rest.find('/') {
            Some(idx) => (&rest[..idx], &rest[idx..]),
            None => (rest, "/api/v1/health"),
        };
        let normalized_hp = if host_port.contains(':') {
            host_port.to_string()
        } else {
            format!("{host_port}:80")
        };
        if let Ok(addrs) = std::net::ToSocketAddrs::to_socket_addrs(&normalized_hp.as_str()) {
            for addr in addrs {
                if let Ok(mut stream) = TcpStream::connect_timeout(&addr, Duration::from_millis(1200)) {
                    let _ = stream.set_read_timeout(Some(Duration::from_millis(1500)));
                    let req = format!(
                        "GET {} HTTP/1.1\r\nHost: {}\r\nConnection: close\r\n\r\n",
                        path, host_port
                    );
                    if stream.write_all(req.as_bytes()).is_ok() {
                        let mut buf = String::new();
                        if stream.read_to_string(&mut buf).is_ok() {
                            if let Some((head, body)) = buf.split_once("\r\n\r\n") {
                                if head.contains("200") && body.contains("\"status\":\"UP\"") {
                                    return Ok(body.trim().to_string());
                                }
                                return Err(format!("Server responded: {}", head.lines().next().unwrap_or("")));
                            }
                        }
                    }
                }
            }
        }
    }

    // Fallback via macOS system curl for HTTPS or edge cases
    let out = Command::new("/usr/bin/curl")
        .args(["-sf", "--max-time", "3", &health_url])
        .output()
        .map_err(|e| format!("Health probe error: {e}"))?;
    if out.status.success() {
        let body = String::from_utf8_lossy(&out.stdout).trim().to_string();
        if body.contains("\"status\":\"UP\"") {
            return Ok(body);
        }
        return Ok(body);
    }
    Err(format!("Unable to reach {health_url}"))
}

fn update_tray_label(state: &ManagedServices, label: &str) {
    if let Some(item) = &state.tray_status_item {
        let _ = item.set_text(label);
    }
}

fn emit_runtime_status(app: &AppHandle, status: &DesktopRuntimeStatus) {
    let _ = app.emit("pharmaflow://runtime-status", status.clone());
}

fn stop_managed_services_locked(state: &mut ManagedServices) {
    if let Some(mut child) = state.backend_child.take() {
        let _ = child.kill();
        let _ = child.wait();
    }
    if let Some((pg_ctl, pgdata, _port)) = state.managed_pg.take() {
        let _ = Command::new(pg_ctl)
            .arg("-D")
            .arg(&pgdata)
            .args(["stop", "-m", "fast"])
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .status();
    }
}

fn launch_standalone_async(app: AppHandle, handle: SupervisorHandle) {
    std::thread::spawn(move || {
        let (app_data_dir, preferred_port) = {
            let guard = handle.0.lock().unwrap();
            (guard.app_data_dir.clone(), guard.config.preferred_port)
        };

        let pgdata = app_data_dir.join("pgdata");
        let pgsock = app_data_dir.join("pgsock");
        let backups_dir = app_data_dir.join("backups");
        let logs_dir = app_data_dir.join("logs");
        let _ = fs::create_dir_all(&backups_dir);
        let _ = fs::create_dir_all(&logs_dir);
        let pg_log = logs_dir.join("postgres.log");
        let backend_log = logs_dir.join("backend.log");

        let pg_bin_dir = match find_postgres_bin_dir(&app) {
            Some(dir) => dir,
            None => {
                let mut guard = handle.0.lock().unwrap();
                guard.status.state = "ERROR".to_string();
                guard.status.message = "PostgreSQL binaries (initdb/pg_ctl) not found. Install PostgreSQL 16+ or switch to LAN Client Mode.".to_string();
                update_tray_label(&guard, "NepalPharma — DB Not Found");
                let snap = guard.status.clone();
                drop(guard);
                emit_runtime_status(&app, &snap);
                return;
            }
        };

        let pg_port = match ensure_local_postgres(&pg_bin_dir, &pgdata, &pgsock, &pg_log) {
            Ok(port) => port,
            Err(err) => {
                let mut guard = handle.0.lock().unwrap();
                guard.status.state = "ERROR".to_string();
                guard.status.message = err;
                guard.status.postgres_binary = Some(pg_bin_dir.to_string_lossy().to_string());
                update_tray_label(&guard, "NepalPharma — PG Error");
                let snap = guard.status.clone();
                drop(guard);
                emit_runtime_status(&app, &snap);
                return;
            }
        };

        let java_bin = match find_java_binary(&app) {
            Some(bin) => bin,
            None => {
                let mut guard = handle.0.lock().unwrap();
                guard.status.state = "ERROR".to_string();
                guard.status.message = "Bundled Java 25 JRE not found or incompatible with CPU architecture. Install OpenJDK 25 or switch to LAN Client Mode.".to_string();
                update_tray_label(&guard, "NepalPharma — Java Missing");
                let snap = guard.status.clone();
                drop(guard);
                emit_runtime_status(&app, &snap);
                return;
            }
        };

        let jar_path = match find_backend_jar(&app) {
            Some(jar) => jar,
            None => {
                let mut guard = handle.0.lock().unwrap();
                guard.status.state = "ERROR".to_string();
                guard.status.message = "Bundled pharmaflow-backend.jar not found.".to_string();
                update_tray_label(&guard, "NepalPharma — JAR Missing");
                let snap = guard.status.clone();
                drop(guard);
                emit_runtime_status(&app, &snap);
                return;
            }
        };

        let http_port = match pick_available_port(preferred_port) {
            Some(p) => p,
            None => {
                let mut guard = handle.0.lock().unwrap();
                guard.status.state = "ERROR".to_string();
                guard.status.message = "Unable to bind local port for NepalPharma backend.".to_string();
                let snap = guard.status.clone();
                drop(guard);
                emit_runtime_status(&app, &snap);
                return;
            }
        };

        let log_file_out: File = match OpenOptions::new().create(true).append(true).open(&backend_log) {
            Ok(f) => f,
            Err(e) => {
                let mut guard = handle.0.lock().unwrap();
                guard.status.state = "ERROR".to_string();
                guard.status.message = format!("Cannot open backend log file: {e}");
                let snap = guard.status.clone();
                drop(guard);
                emit_runtime_status(&app, &snap);
                return;
            }
        };
        let log_file_err = log_file_out
            .try_clone()
            .unwrap_or_else(|_| OpenOptions::new().create(true).append(true).open(&backend_log).unwrap());

        let jdbc_url = format!("jdbc:postgresql://127.0.0.1:{pg_port}/pharmaflow");
        let mut jvm_args: Vec<String> = vec![
            "-Xms128m".into(),
            "-Xmx384m".into(),
            "-XX:MaxMetaspaceSize=160m".into(),
            "-Xss256k".into(),
            "-XX:+UseSerialGC".into(),
        ];
        if supports_compact_object_headers(&java_bin) {
            jvm_args.push("-XX:+UseCompactObjectHeaders".into());
        }
        if let Some(jsa_path) = find_appcds_archive(&app) {
            jvm_args.push(format!(
                "-XX:SharedArchiveFile={}",
                jsa_path.to_string_lossy()
            ));
        }
        jvm_args.extend([
            "-Dspring.aot.enabled=true".into(),
            "-Dspring.profiles.active=desktop".into(),
            "-jar".into(),
            jar_path.to_string_lossy().to_string(),
            "--spring.profiles.active=desktop".into(),
            format!("--server.port={http_port}"),
            format!("--spring.datasource.url={jdbc_url}"),
            "--spring.datasource.username=pharmaflow".into(),
            "--spring.datasource.password=".into(),
            format!("--pharmaflow.backup.local-dir={}", backups_dir.to_string_lossy()),
            format!("--PHARMAFLOW_LOG_FILE={}", backend_log.to_string_lossy()),
        ]);

        let spawn_res = Command::new(&java_bin)
            .args(&jvm_args)
            .stdout(Stdio::from(log_file_out))
            .stderr(Stdio::from(log_file_err))
            .spawn();

        let child = match spawn_res {
            Ok(c) => c,
            Err(e) => {
                let mut guard = handle.0.lock().unwrap();
                guard.status.state = "ERROR".to_string();
                guard.status.message = format!("Failed to start Java backend: {e}");
                let snap = guard.status.clone();
                drop(guard);
                emit_runtime_status(&app, &snap);
                return;
            }
        };

        let local_url = format!("http://127.0.0.1:{http_port}");
        let lan_ip = detect_lan_ip();
        let lan_url = format!("http://{lan_ip}:{http_port}");

        {
            let mut guard = handle.0.lock().unwrap();
            // Stop spawning if mode switched away during init
            if guard.config.mode != DesktopConnectionMode::Standalone || guard.is_quitting {
                let mut c = child;
                let _ = c.kill();
                let _ = c.wait();
                return;
            }
            guard.backend_child = Some(child);
            guard.managed_pg = Some((pg_bin_dir.join("pg_ctl"), pgdata.clone(), pg_port));
            guard.status.server_url = local_url.clone();
            guard.status.local_lan_url = Some(lan_url.clone());
            guard.status.backend_port = Some(http_port);
            guard.status.postgres_port = Some(pg_port);
            guard.status.java_binary = Some(java_bin.to_string_lossy().to_string());
            guard.status.postgres_binary = Some(pg_bin_dir.to_string_lossy().to_string());
            guard.status.state = "STARTING".to_string();
            guard.status.message = format!("Booting local Java 25 server on port {http_port}...");
            update_tray_label(&guard, &format!("NepalPharma — Booting (:{http_port})"));
            let snap = guard.status.clone();
            drop(guard);
            emit_runtime_status(&app, &snap);
        }

        // Poll local Spring Boot /api/v1/health until UP (max 30s)
        let start = Instant::now();
        let mut ready = false;
        while start.elapsed() < Duration::from_secs(30) {
            {
                let mut guard = handle.0.lock().unwrap();
                if guard.config.mode != DesktopConnectionMode::Standalone || guard.is_quitting {
                    return;
                }
                if let Some(ch) = guard.backend_child.as_mut() {
                    if let Ok(Some(exit_status)) = ch.try_wait() {
                        guard.status.state = "ERROR".to_string();
                        guard.status.message = format!("Backend exited prematurely ({exit_status}). Check logs: {}", backend_log.to_string_lossy());
                        update_tray_label(&guard, "NepalPharma — Backend Stopped");
                        let snap = guard.status.clone();
                        drop(guard);
                        emit_runtime_status(&app, &snap);
                        return;
                    }
                }
            }
            if check_http_health(&local_url).is_ok() {
                ready = true;
                break;
            }
            std::thread::sleep(Duration::from_millis(250));
        }

        let mut guard = handle.0.lock().unwrap();
        if ready && guard.config.mode == DesktopConnectionMode::Standalone && !guard.is_quitting {
            guard.status.state = "READY".to_string();
            guard.status.message = format!(
                "Standalone Server Ready · Local Postgres :{pg_port} · LAN URL {lan_url}"
            );
            update_tray_label(&guard, &format!("NepalPharma — Running (:{http_port})"));
        } else if !ready && guard.status.state != "ERROR" {
            guard.status.state = "ERROR".to_string();
            guard.status.message = format!("Backend startup timed out. Inspect {}", backend_log.to_string_lossy());
            update_tray_label(&guard, "NepalPharma — Startup Timeout");
        }
        let snap = guard.status.clone();
        drop(guard);
        emit_runtime_status(&app, &snap);
    });
}

#[tauri::command]
fn get_desktop_runtime_status(state: State<'_, SupervisorHandle>) -> DesktopRuntimeStatus {
    state.0.lock().unwrap().status.clone()
}

#[tauri::command]
fn set_connection_mode(
    app: AppHandle,
    state: State<'_, SupervisorHandle>,
    mode: DesktopConnectionMode,
    client_server_url: Option<String>,
) -> Result<DesktopRuntimeStatus, String> {
    let clean_url = client_server_url
        .map(|s| s.trim().trim_end_matches('/').to_string())
        .filter(|s| !s.is_empty());

    let snapshot = {
        let mut guard = state.0.lock().unwrap();
        stop_managed_services_locked(&mut guard);

        guard.config.mode = mode.clone();
        if let Some(url) = clean_url {
            guard.config.client_server_url = url;
        }
        save_config(&guard.app_data_dir.join("desktop-config.json"), &guard.config);

        match mode {
            DesktopConnectionMode::Client => {
                let target_url = guard.config.client_server_url.clone();
                guard.status.mode = DesktopConnectionMode::Client;
                guard.status.server_url = target_url.clone();
                guard.status.local_lan_url = None;
                guard.status.backend_port = None;
                guard.status.postgres_port = None;
                guard.status.state = "READY".to_string();
                guard.status.message = format!("LAN Client Terminal -> {target_url}");
                update_tray_label(&guard, &format!("NepalPharma — Client ({target_url})"));
            }
            DesktopConnectionMode::Standalone => {
                let fallback_url = format!("http://127.0.0.1:{}", guard.config.preferred_port);
                guard.status.mode = DesktopConnectionMode::Standalone;
                guard.status.server_url = fallback_url;
                guard.status.state = "STARTING".to_string();
                guard.status.message = "Starting bundled Java 25 server & PostgreSQL...".to_string();
                update_tray_label(&guard, "NepalPharma — Starting...");
            }
        }
        guard.status.clone()
    };

    emit_runtime_status(&app, &snapshot);

    if snapshot.mode == DesktopConnectionMode::Standalone {
        launch_standalone_async(app, state.inner().clone());
    }

    Ok(snapshot)
}

#[tauri::command]
fn test_server_health(server_url: String) -> Result<String, String> {
    check_http_health(&server_url)
}

#[tauri::command]
fn list_system_printers() -> Result<Vec<SystemPrinterInfo>, String> {
    let default_name = Command::new("/usr/bin/lpstat")
        .arg("-d")
        .output()
        .ok()
        .and_then(|o| {
            let txt = String::from_utf8_lossy(&o.stdout).to_string();
            txt.split(':').nth(1).map(|s| s.trim().to_string())
        })
        .filter(|s| !s.is_empty());

    let out = Command::new("/usr/bin/lpstat").arg("-p").output();
    let Ok(output) = out else {
        return Ok(Vec::new());
    };
    if !output.status.success() {
        return Ok(Vec::new());
    }

    let stdout = String::from_utf8_lossy(&output.stdout);
    let mut printers = Vec::new();
    for line in stdout.lines() {
        // Format: "printer EPSON_TM_T88V is idle.  enabled since ..."
        if let Some(rest) = line.strip_prefix("printer ") {
            if let Some((name, desc)) = rest.split_once(" is ") {
                let clean_name = name.trim().to_string();
                let is_default = default_name.as_deref() == Some(clean_name.as_str());
                let status = desc.split('.').next().unwrap_or("ready").trim().to_string();
                printers.push(SystemPrinterInfo {
                    name: clean_name,
                    is_default,
                    status,
                });
            }
        }
    }
    Ok(printers)
}

#[tauri::command]
fn set_default_printer(
    state: State<'_, SupervisorHandle>,
    printer_name: Option<String>,
) -> DesktopRuntimeStatus {
    let mut guard = state.0.lock().unwrap();
    guard.config.default_printer = printer_name
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty());
    save_config(&guard.app_data_dir.join("desktop-config.json"), &guard.config);
    guard.status.default_printer = guard.config.default_printer.clone();
    guard.status.clone()
}

fn format_escpos_payload(content: &str, paper_size: Option<&str>) -> Vec<u8> {
    let width = match paper_size.unwrap_or("80MM") {
        "58MM" => 32usize,
        _ => 48usize,
    };
    let mut buf: Vec<u8> = Vec::new();
    // ESC @ (Initialize printer)
    buf.extend_from_slice(b"\x1B\x40");
    // Align left by default
    buf.extend_from_slice(b"\x1B\x61\x00");

    for raw_line in content.lines() {
        let trimmed = raw_line.trim_end();
        if trimmed.chars().count() > width {
            let clipped: String = trimmed.chars().take(width).collect();
            buf.extend_from_slice(clipped.as_bytes());
        } else {
            buf.extend_from_slice(trimmed.as_bytes());
        }
        buf.push(b'\n');
    }
    // Feed 4 lines + GS V A 3 partial cut
    buf.extend_from_slice(b"\n\n\n\n\x1D\x56\x41\x03");
    buf
}

fn send_raw_bytes_to_lp(printer_name: Option<&str>, bytes: &[u8]) -> Result<(), String> {
    let mut cmd = Command::new("/usr/bin/lp");
    if let Some(p) = printer_name.filter(|s| !s.trim().is_empty()) {
        cmd.args(["-d", p]);
    }
    cmd.args(["-o", "raw"]);
    let mut child = cmd
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        .spawn()
        .map_err(|e| format!("Failed to launch lp: {e}"))?;

    if let Some(mut stdin) = child.stdin.take() {
        stdin
            .write_all(bytes)
            .map_err(|e| format!("Failed writing ESC/POS payload to lp: {e}"))?;
    }
    let out = child
        .wait_with_output()
        .map_err(|e| format!("Failed waiting for lp: {e}"))?;
    if !out.status.success() {
        return Err(format!(
            "Thermal print command failed: {}",
            String::from_utf8_lossy(&out.stderr).trim()
        ));
    }
    Ok(())
}

#[tauri::command]
fn print_raw_escpos(
    printer_name: Option<String>,
    content: String,
    paper_size: Option<String>,
) -> Result<bool, String> {
    let payload = format_escpos_payload(&content, paper_size.as_deref());
    send_raw_bytes_to_lp(printer_name.as_deref(), &payload)?;
    Ok(true)
}

fn html_receipt_to_plain_text(html: &str) -> String {
    let normalized = html
        .replace("</tr>", "\n")
        .replace("</div>", "\n")
        .replace("</p>", "\n")
        .replace("<br>", "\n")
        .replace("<br/>", "\n")
        .replace("<br />", "\n")
        .replace("</td>", "  ")
        .replace("</th>", "  ");

    let mut out = String::with_capacity(normalized.len());
    let mut in_tag = false;
    for ch in normalized.chars() {
        match ch {
            '<' => in_tag = true,
            '>' => in_tag = false,
            _ if !in_tag => out.push(ch),
            _ => {}
        }
    }
    out.lines()
        .map(|l| l.split_whitespace().collect::<Vec<_>>().join(" "))
        .filter(|l| !l.is_empty())
        .collect::<Vec<_>>()
        .join("\n")
}

fn validate_external_url(raw: &str) -> Result<String, String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return Err("External URL cannot be empty".to_string());
    }
    if trimmed.chars().any(|c| c.is_control()) {
        return Err("External URL contains invalid control characters".to_string());
    }
    let lower = trimmed.to_ascii_lowercase();
    if !(lower.starts_with("https://")
        || lower.starts_with("http://")
        || lower.starts_with("whatsapp://"))
    {
        return Err("Only http://, https://, or whatsapp:// URLs are permitted".to_string());
    }
    Ok(trimmed.to_string())
}

#[tauri::command]
fn open_external_url(url: String) -> Result<(), String> {
    let clean_url = validate_external_url(&url)?;
    #[cfg(target_os = "macos")]
    {
        Command::new("open")
            .arg(&clean_url)
            .spawn()
            .map_err(|e| format!("Failed opening external URL on macOS: {e}"))?;
        return Ok(());
    }
    #[cfg(target_os = "windows")]
    {
        Command::new("cmd")
            .args(["/C", "start", "", &clean_url])
            .spawn()
            .map_err(|e| format!("Failed opening external URL on Windows: {e}"))?;
        return Ok(());
    }
    #[cfg(all(not(target_os = "macos"), not(target_os = "windows")))]
    {
        Command::new("xdg-open")
            .arg(&clean_url)
            .spawn()
            .map_err(|e| format!("Failed opening external URL: {e}"))?;
        return Ok(());
    }
}

#[cfg(test)]
mod tests {
    use super::validate_external_url;

    #[test]
    fn validates_whatsapp_and_web_urls() {
        assert_eq!(
            validate_external_url(" https://wa.me/9779841552211?text=Hello ").unwrap(),
            "https://wa.me/9779841552211?text=Hello"
        );
        assert!(validate_external_url("whatsapp://send?phone=9779841552211").is_ok());
        assert!(validate_external_url("javascript:alert(1)").is_err());
        assert!(validate_external_url("file:///etc/passwd").is_err());
        assert!(validate_external_url("").is_err());
    }
}

#[tauri::command]
fn macos_print_receipt(
    state: State<'_, SupervisorHandle>,
    paper_size: String,
    document_title: String,
    html_content: String,
) -> Result<bool, String> {
    // Only capture silently when an explicit CUPS thermal printer is configured & requested (not A4)
    let configured_printer = state.0.lock().unwrap().config.default_printer.clone();
    if let Some(printer) = configured_printer.filter(|_| paper_size != "A4") {
        let plain = html_receipt_to_plain_text(&html_content);
        let text = if plain.is_empty() {
            document_title
        } else {
            plain
        };
        let payload = format_escpos_payload(&text, Some(&paper_size));
        send_raw_bytes_to_lp(Some(&printer), &payload)?;
        return Ok(true);
    }
    // Otherwise let WKWebView invoke macOS native print sheet with @page CSS rules
    Ok(false)
}

#[tauri::command]
fn macos_save_export_file(filename: String, bytes: Vec<u8>) -> Result<bool, String> {
    let home = std::env::var("HOME").map_err(|_| "HOME directory unavailable".to_string())?;
    let downloads = PathBuf::from(home).join("Downloads");
    fs::create_dir_all(&downloads).map_err(|e| format!("Cannot create Downloads folder: {e}"))?;

    let safe_name = Path::new(&filename)
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("pharmaflow-export.dat");
    let mut dest = downloads.join(safe_name);
    if dest.exists() {
        let stem = dest
            .file_stem()
            .and_then(|s| s.to_str())
            .unwrap_or("export")
            .to_string();
        let ext = dest
            .extension()
            .and_then(|e| e.to_str())
            .map(|e| format!(".{e}"))
            .unwrap_or_default();
        let ts = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        dest = downloads.join(format!("{stem}_{ts}{ext}"));
    }

    fs::write(&dest, bytes).map_err(|e| format!("Failed writing export file: {e}"))?;
    Ok(true)
}

fn focus_main_window(app: &AppHandle) {
    if let Some(win) = app.get_webview_window("main") {
        let _ = win.unminimize();
        let _ = win.show();
        let _ = win.set_focus();
    }
}

fn build_app_menu(app: &AppHandle) -> tauri::Result<Menu<tauri::Wry>> {
    // Deliberately omit PredefinedMenuItem::hide (Cmd+H) so POS Hold Bill (Cmd+H),
    // Search (Cmd+F), and Finalize & Print (Cmd+P) reach the POS keyboard handler.
    let is_admin = app.config().identifier.ends_with(".admin")
        || app.package_info().name == "NepalPharma Control";
    let brand_label = if is_admin { "NepalPharma Control" } else { "NepalPharma" };
    let about_label = format!("About {brand_label}");
    let quit_label = format!("Quit {brand_label}");
    let app_submenu = Submenu::with_items(
        app,
        brand_label,
        true,
        &[
            &PredefinedMenuItem::about(app, Some(&about_label), None)?,
            &PredefinedMenuItem::separator(app)?,
            &PredefinedMenuItem::quit(app, Some(&quit_label))?,
        ],
    )?;

    let edit_submenu = Submenu::with_items(
        app,
        "Edit",
        true,
        &[
            &PredefinedMenuItem::undo(app, None)?,
            &PredefinedMenuItem::redo(app, None)?,
            &PredefinedMenuItem::separator(app)?,
            &PredefinedMenuItem::cut(app, None)?,
            &PredefinedMenuItem::copy(app, None)?,
            &PredefinedMenuItem::paste(app, None)?,
            &PredefinedMenuItem::select_all(app, None)?,
        ],
    )?;

    let window_submenu = Submenu::with_items(
        app,
        "Window",
        true,
        &[
            &PredefinedMenuItem::minimize(app, None)?,
            &PredefinedMenuItem::fullscreen(app, None)?,
        ],
    )?;

    Menu::with_items(app, &[&app_submenu, &edit_submenu, &window_submenu])
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    let app = tauri::Builder::default()
        .plugin(tauri_plugin_store::Builder::new().build())
        .plugin(tauri_plugin_window_state::Builder::default().build())
        .setup(|app| {
            let is_admin_control = app.config().identifier.ends_with(".admin")
                || app.package_info().name == "NepalPharma Control";
            let app_data_dir = app
                .path()
                .app_data_dir()
                .unwrap_or_else(|_| PathBuf::from("./pharmaflow-data"));
            let _ = fs::create_dir_all(&app_data_dir);
            let mut config = load_config(&app_data_dir.join("desktop-config.json"));
            if is_admin_control {
                config.mode = DesktopConnectionMode::Client;
                if config.client_server_url.trim().is_empty()
                    || config.client_server_url == "http://192.168.1.10:8080"
                {
                    config.client_server_url = "http://127.0.0.1:8080".to_string();
                }
            }
            let initial_url = match config.mode {
                DesktopConnectionMode::Standalone => {
                    format!("http://127.0.0.1:{}", config.preferred_port)
                }
                DesktopConnectionMode::Client => config.client_server_url.clone(),
            };

            let status = DesktopRuntimeStatus {
                mode: config.mode.clone(),
                server_url: initial_url.clone(),
                local_lan_url: None,
                backend_port: None,
                postgres_port: None,
                state: match config.mode {
                    DesktopConnectionMode::Standalone => "STARTING".to_string(),
                    DesktopConnectionMode::Client => "READY".to_string(),
                },
                message: if is_admin_control {
                    format!("NepalPharma Control -> {initial_url}")
                } else {
                    match config.mode {
                        DesktopConnectionMode::Standalone => {
                            "Starting bundled Java 25 server & local PostgreSQL...".to_string()
                        }
                        DesktopConnectionMode::Client => {
                            format!("LAN Client Terminal -> {initial_url}")
                        }
                    }
                },
                java_binary: None,
                postgres_binary: None,
                default_printer: config.default_printer.clone(),
                app_data_dir: app_data_dir.to_string_lossy().to_string(),
                pg_data_dir: app_data_dir.join("pgdata").to_string_lossy().to_string(),
                log_file: app_data_dir
                    .join("logs/backend.log")
                    .to_string_lossy()
                    .to_string(),
            };

            // macOS native menu bar & Tray Icon
            let menu = build_app_menu(app.handle())?;
            app.set_menu(menu)?;

            let tray_status_label = if is_admin_control {
                "NepalPharma Control — Console".to_string()
            } else {
                match config.mode {
                    DesktopConnectionMode::Standalone => "NepalPharma — Starting...".to_string(),
                    DesktopConnectionMode::Client => format!("NepalPharma — Client ({initial_url})"),
                }
            };
            let status_item = MenuItem::with_id(app, "tray_status", tray_status_label, false, None::<&str>)?;
            let open_pos_item = MenuItem::with_id(
                app,
                "open_pos",
                if is_admin_control { "Open Control Window" } else { "Open POS Window" },
                true,
                None::<&str>,
            )?;
            let backup_now_item = MenuItem::with_id(app, "backup_now", "Trigger Backup Now", true, None::<&str>)?;
            let quit_label = if is_admin_control { "Quit NepalPharma Control" } else { "Quit NepalPharma" };
            let quit_item = MenuItem::with_id(app, "quit", quit_label, true, None::<&str>)?;

            let tray_menu = if is_admin_control {
                Menu::with_items(
                    app,
                    &[
                        &status_item,
                        &PredefinedMenuItem::separator(app)?,
                        &open_pos_item,
                        &PredefinedMenuItem::separator(app)?,
                        &quit_item,
                    ],
                )?
            } else {
                Menu::with_items(
                    app,
                    &[
                        &status_item,
                        &PredefinedMenuItem::separator(app)?,
                        &open_pos_item,
                        &backup_now_item,
                        &PredefinedMenuItem::separator(app)?,
                        &quit_item,
                    ],
                )?
            };

            let mut tray_builder = TrayIconBuilder::with_id("pharmaflow-tray")
                .menu(&tray_menu)
                .tooltip(if is_admin_control { "NepalPharma Control" } else { "NepalPharma Desktop" })
                .show_menu_on_left_click(true)
                .on_menu_event(|app, event| match event.id.as_ref() {
                    "open_pos" => {
                        focus_main_window(app);
                        let _ = app.emit("pharmaflow://navigate-pos", ());
                    }
                    "backup_now" => {
                        focus_main_window(app);
                        let _ = app.emit("pharmaflow://trigger-backup", ());
                    }
                    "quit" => {
                        if let Some(sup) = app.try_state::<SupervisorHandle>() {
                            let mut guard = sup.0.lock().unwrap();
                            guard.is_quitting = true;
                            stop_managed_services_locked(&mut guard);
                        }
                        app.exit(0);
                    }
                    _ => {}
                })
                .on_tray_icon_event(|tray, event| {
                    if let TrayIconEvent::Click {
                        button: MouseButton::Left,
                        button_state: MouseButtonState::Up,
                        ..
                    } = event
                    {
                        focus_main_window(tray.app_handle());
                    }
                });

            if let Some(icon) = app.default_window_icon().cloned() {
                tray_builder = tray_builder.icon(icon);
            }
            let _tray = tray_builder.build(app)?;

            let supervisor = SupervisorHandle(Arc::new(Mutex::new(ManagedServices {
                config: config.clone(),
                status,
                backend_child: None,
                managed_pg: None,
                app_data_dir,
                tray_status_item: Some(status_item),
                is_quitting: false,
            })));
            app.manage(supervisor.clone());

            if config.mode == DesktopConnectionMode::Standalone {
                launch_standalone_async(app.handle().clone(), supervisor);
            }

            Ok(())
        })
        .on_window_event(|window, event| {
            if let WindowEvent::CloseRequested { api, .. } = event {
                // Keep tray/server active when closing window on macOS; reopen via Dock or Tray
                #[cfg(target_os = "macos")]
                {
                    let _ = window.hide();
                    api.prevent_close();
                }
            }
        })
        .invoke_handler(tauri::generate_handler![
            get_desktop_runtime_status,
            set_connection_mode,
            test_server_health,
            list_system_printers,
            set_default_printer,
            print_raw_escpos,
            macos_print_receipt,
            macos_save_export_file,
            open_external_url
        ])
        .build(tauri::generate_context!())
        .expect("Failed to build NepalPharma Tauri application");

    app.run(|app_handle, event| match event {
        #[cfg(target_os = "macos")]
        RunEvent::Reopen { has_visible_windows, .. } => {
            if !has_visible_windows {
                focus_main_window(app_handle);
            }
        }
        RunEvent::Exit => {
            if let Some(sup) = app_handle.try_state::<SupervisorHandle>() {
                let mut guard = sup.0.lock().unwrap();
                guard.is_quitting = true;
                stop_managed_services_locked(&mut guard);
            }
        }
        _ => {}
    });
}
