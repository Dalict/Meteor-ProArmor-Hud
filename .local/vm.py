#!/usr/bin/env python3
"""Meteor Pro Armor HUD version manager.

A small Tkinter GUI that keeps the addon's version metadata in sync and
builds the jar with Meteor's naming convention:

    meteor-pro-armor-hud-<mod version>-fabric-<minecraft version>.jar

Only the Python standard library is required.
"""

from __future__ import annotations

import hashlib
import json
import os
import queue
import re
import shutil
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path
from tkinter import filedialog, messagebox, ttk
import tkinter as tk

APP_TITLE = "Meteor Pro Armor HUD 版本管理器"
ARCHIVE_BASE = "meteor-pro-armor-hud"
DIST_DIR = "dist"
METEOR_GROUP_URL = "https://maven.meteordev.org/snapshots/meteordevelopment/meteor-client"
METEOR_METADATA_URL = f"{METEOR_GROUP_URL}/maven-metadata.xml"
USER_AGENT = "Meteor-Pro-Armor-HUD-MC-Version-Manager/1.0"

MOD_RE = re.compile(r"^[0-9A-Za-z][0-9A-Za-z._+-]*$")
MC_RE = re.compile(r"^\d+\.\d+(?:\.\d+)?(?:-(?:pre|rc)[.-]\d+)?$")


@dataclass(frozen=True)
class Config:
    project: Path
    mod_version: str
    minecraft: str
    proxy: str


# ---------------------------------------------------------------------------
# Version helpers
# ---------------------------------------------------------------------------

def normalize_proxy(proxy: str) -> str:
    proxy = (proxy or "").strip()
    if not proxy:
        return ""
    if "://" not in proxy:
        proxy = "http://" + proxy
    return proxy


def to_minecraft_compat(version: str) -> str:
    """Mirror Meteor's build.gradle.kts toMinecraftCompat()."""
    match = re.fullmatch(r"(\d{2})\.([1-9]\d*)(?:\.(\d+))?", version)
    if match:
        return f"~{match.group(1)}.{match.group(2)}"

    match = re.fullmatch(r"(\d{2})\.([1-9]\d*)-pre[-.](\d+)", version)
    if match:
        return version.replace("-pre-", "-pre.")

    match = re.fullmatch(r"(\d{2})\.([1-9]\d*)-rc[-.](\d+)", version)
    if match:
        return version.replace("-rc-", "-rc.")

    return version


def meteor_compat(minecraft: str) -> str:
    return f">={minecraft}-0"


def artifact_name(mod_version: str, minecraft: str) -> str:
    return f"{ARCHIVE_BASE}-{mod_version}-fabric-{minecraft}.jar"


def _archive_target(dist_dir: Path, source: Path) -> Path:
    """Copy source into dist_dir without ever overwriting a different build."""
    dist_dir.mkdir(parents=True, exist_ok=True)
    target = dist_dir / source.name

    digest = hashlib.sha256(source.read_bytes()).hexdigest()
    if target.is_file():
        if hashlib.sha256(target.read_bytes()).hexdigest() == digest:
            return target

        stamp = time.strftime("%Y%m%d-%H%M%S")
        target = dist_dir / f"{source.stem}-{stamp}{source.suffix}"
        index = 2
        while target.exists():
            target = dist_dir / f"{source.stem}-{stamp}-{index}{source.suffix}"
            index += 1

    shutil.copy2(source, target)
    return target


def archive_artifact(project: Path, jar: Path) -> Path:
    """Keep every built jar; never replace an older artifact."""
    return _archive_target(project / DIST_DIR, jar)


def archive_tool(project: Path) -> Path | None:
    """Keep a copy of the version manager alongside the built artifacts."""
    tool = Path(__file__).resolve()
    if not tool.is_file():
        return None
    return _archive_target(project / DIST_DIR / "tools", tool)


def version_sort_key(version: str) -> tuple[int, int, int]:
    base = version.split("-", 1)[0]
    parts = [int(part) for part in re.findall(r"\d+", base)]
    while len(parts) < 3:
        parts.append(0)
    return tuple(parts[:3])  # type: ignore[return-value]


# ---------------------------------------------------------------------------
# Project / network helpers
# ---------------------------------------------------------------------------

def find_project_root() -> Path:
    here = Path(__file__).resolve().parent
    for candidate in (here.parent, here, Path.cwd()):
        if (candidate / "gradle.properties").is_file() and (candidate / "build.gradle.kts").is_file():
            return candidate
    return here.parent


def detect_system_proxy() -> str:
    if os.name == "nt":
        try:
            import winreg

            with winreg.OpenKey(
                winreg.HKEY_CURRENT_USER,
                r"Software\Microsoft\Windows\CurrentVersion\Internet Settings",
            ) as key:
                enabled, _ = winreg.QueryValueEx(key, "ProxyEnable")
                if enabled:
                    server, _ = winreg.QueryValueEx(key, "ProxyServer")
                    if server:
                        for part in str(server).split(";"):
                            if "=" in part:
                                scheme, value = part.split("=", 1)
                                if scheme.lower() in ("https", "http"):
                                    return normalize_proxy(value)
                        return normalize_proxy(str(server))
        except OSError:
            pass

    for name in ("HTTPS_PROXY", "https_proxy", "HTTP_PROXY", "http_proxy"):
        value = os.environ.get(name)
        if value:
            return normalize_proxy(value)
    return ""


def http_get(url: str, proxy: str, timeout: int = 25) -> bytes:
    proxy = normalize_proxy(proxy)
    handlers = [urllib.request.ProxyHandler({"http": proxy, "https": proxy} if proxy else {})]
    opener = urllib.request.build_opener(*handlers)
    request = urllib.request.Request(
        url,
        headers={"User-Agent": USER_AGENT, "Accept": "*/*"},
    )
    with opener.open(request, timeout=timeout) as response:
        return response.read()


def latest_meteor_version(proxy: str) -> str:
    root = ET.fromstring(http_get(METEOR_METADATA_URL, proxy))
    versions = [
        (node.text or "").strip()
        for node in root.findall("./versioning/versions/version")
        if (node.text or "").strip().endswith("-SNAPSHOT")
    ]
    if not versions:
        raise RuntimeError("Meteor Maven 元数据中没有找到 -SNAPSHOT 版本。")
    versions.sort(key=version_sort_key)
    return versions[-1]


def latest_meteor_minecraft(proxy: str) -> str:
    return latest_meteor_version(proxy)[: -len("-SNAPSHOT")]


def meteor_available(minecraft: str, proxy: str) -> bool:
    version = f"{minecraft}-SNAPSHOT"
    url = f"{METEOR_GROUP_URL}/{urllib.parse.quote(version)}/maven-metadata.xml"
    try:
        http_get(url, proxy)
        return True
    except urllib.error.HTTPError as error:
        if error.code == 404:
            return False
        raise


# ---------------------------------------------------------------------------
# File rewriting
# ---------------------------------------------------------------------------

def read_properties(path: Path) -> dict[str, str]:
    values: dict[str, str] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#") or "=" not in stripped:
            continue
        key, value = stripped.split("=", 1)
        values[key.strip()] = value.strip()
    return values


def update_properties_text(
    text: str,
    values: dict[str, str],
    remove_keys: set[str] | None = None,
) -> str:
    remove_keys = remove_keys or set()
    lines = text.splitlines()
    seen: set[str] = set()
    output: list[str] = []

    for line in lines:
        stripped = line.strip()
        if stripped and not stripped.startswith("#") and "=" in stripped:
            key = stripped.split("=", 1)[0].strip()
            if key in remove_keys:
                continue
            if key in values:
                output.append(f"{key}={values[key]}")
                seen.add(key)
                continue
        output.append(line)

    missing = [key for key in values if key not in seen]
    if missing:
        if output and output[-1].strip():
            output.append("")
        output.extend(f"{key}={values[key]}" for key in missing)

    return "\n".join(output).rstrip() + "\n"


def ensure_fabric_placeholders(text: str) -> str:
    replacements = (
        (r'"minecraft"\s*:\s*"[^"]*"', '"minecraft": "${minecraft_compat}"'),
        (r'"meteor-client"\s*:\s*"[^"]*"', '"meteor-client": "${meteor_compat}"'),
    )
    for pattern, replacement in replacements:
        text = re.sub(pattern, replacement, text, count=1)
    return text


def template_warnings(project: Path) -> list[str]:
    warnings: list[str] = []
    build_script = project / "build.gradle.kts"
    fabric = project / "src" / "main" / "resources" / "fabric.mod.json"
    build_text = build_script.read_text(encoding="utf-8") if build_script.is_file() else ""
    fabric_text = fabric.read_text(encoding="utf-8") if fabric.is_file() else ""

    for marker in ("archiveClassifier.set", '"meteor_compat"', '"minecraft_compat"'):
        if marker not in build_text:
            warnings.append(f"build.gradle.kts 缺少 {marker}，自动适配可能不完整。")
    if "${meteor_compat}" not in fabric_text or "${minecraft_compat}" not in fabric_text:
        warnings.append("fabric.mod.json 将改写为占位符版本，请检查生成结果。")
    return warnings


def apply_config(config: Config) -> list[str]:
    project = config.project
    changed: list[str] = []

    props_path = project / "gradle.properties"
    props_values = {
        "mod_version": config.mod_version,
        "minecraft_version": config.minecraft,
        "archives_base_name": ARCHIVE_BASE,
    }
    old_props = props_path.read_text(encoding="utf-8")
    new_props = update_properties_text(
        old_props,
        props_values,
        remove_keys={"meteor_version", "meteor_build"},
    )
    if new_props != old_props:
        props_path.write_text(new_props, encoding="utf-8", newline="\n")
        changed.append("gradle.properties")

    fabric_path = project / "src" / "main" / "resources" / "fabric.mod.json"
    old_fabric = fabric_path.read_text(encoding="utf-8")
    new_fabric = ensure_fabric_placeholders(old_fabric)
    if new_fabric != old_fabric:
        json.loads(new_fabric)  # fail early if the rewrite broke the JSON
        fabric_path.write_text(new_fabric, encoding="utf-8", newline="\n")
        changed.append("fabric.mod.json")

    return changed


def run_build(config: Config, log) -> Path:
    project = config.project
    gradlew = project / ("gradlew.bat" if os.name == "nt" else "gradlew")
    if not gradlew.is_file():
        raise RuntimeError(f"找不到 Gradle wrapper：{gradlew}")

    env = os.environ.copy()
    proxy = normalize_proxy(config.proxy)
    if proxy:
        env["HTTP_PROXY"] = proxy
        env["HTTPS_PROXY"] = proxy
        env["http_proxy"] = proxy
        env["https_proxy"] = proxy

    if os.name == "nt":
        command = [str(gradlew), "build", "--console=plain"]
        creationflags = subprocess.CREATE_NO_WINDOW
    else:
        command = [str(gradlew), "build", "--console=plain"]
        creationflags = 0

    log("$ " + " ".join(command))
    process = subprocess.Popen(
        command,
        cwd=str(project),
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        encoding="utf-8",
        errors="replace",
        bufsize=1,
        env=env,
        creationflags=creationflags,
    )
    assert process.stdout is not None
    for line in process.stdout:
        log(line.rstrip())
    code = process.wait()
    if code != 0:
        raise RuntimeError(f"Gradle 构建失败，退出码 {code}。")

    expected = project / "build" / "libs" / artifact_name(config.mod_version, config.minecraft)
    if not expected.is_file():
        candidates = sorted(
            (project / "build" / "libs").glob(f"{ARCHIVE_BASE}-*.jar"),
            key=lambda path: path.stat().st_mtime,
            reverse=True,
        )
        if not candidates:
            raise RuntimeError("构建成功，但没有在 build/libs 中找到 jar。")
        expected = candidates[0]

    size = expected.stat().st_size
    digest = hashlib.sha256(expected.read_bytes()).hexdigest()
    log(f"构建成功：{expected}", "success")
    log(f"大小：{size:,} bytes")
    log(f"SHA-256：{digest}", "success")

    try:
        archived = archive_artifact(project, expected)
        log(f"已归档：{archived}", "success")
        tool_copy = archive_tool(project)
        if tool_copy is not None:
            log(f"工具副本：{tool_copy}", "success")
        return archived
    except OSError as error:
        log(f"归档失败（构建仍然成功）：{error}", "error")
        return expected


# ---------------------------------------------------------------------------
# GUI
# ---------------------------------------------------------------------------

class VersionManagerApp(tk.Tk):
    def __init__(self) -> None:
        super().__init__()
        self.title(APP_TITLE)
        self.minsize(900, 640)
        self._center(980, 720)

        self.busy = False
        self.ui_queue: queue.Queue = queue.Queue()
        self.action_buttons: list[ttk.Button] = []

        self.project_var = tk.StringVar(value=str(find_project_root()))
        self.mod_var = tk.StringVar()
        self.minecraft_var = tk.StringVar()
        self.proxy_var = tk.StringVar(value=detect_system_proxy())
        self.preview_var = tk.StringVar()
        self.meteor_dep_var = tk.StringVar()
        self.status_var = tk.StringVar(value="就绪")

        self._build_ui()
        self._bind_preview()
        self._load_project(Path(self.project_var.get()))
        self.after(70, self._poll_queue)
        self._append_log_now("Meteor Pro Armor HUD 版本管理器（MC-only）已启动。", "info")
        self._append_log_now(f"项目目录：{self.project_var.get()}")
        self._append_log_now("填写模组版本和 MC 版本后点“应用并构建”。")

    # UI ------------------------------------------------------------------

    def _center(self, width: int, height: int) -> None:
        self.update_idletasks()
        x = max(0, (self.winfo_screenwidth() - width) // 2)
        y = max(0, (self.winfo_screenheight() - height) // 2)
        self.geometry(f"{width}x{height}+{x}+{y}")

    def _build_ui(self) -> None:
        try:
            style = ttk.Style(self)
            if os.name == "nt" and "vista" in style.theme_names():
                style.theme_use("vista")
        except tk.TclError:
            pass

        self.option_add("*Font", ("Microsoft YaHei UI", 9))
        outer = ttk.Frame(self, padding=12)
        outer.pack(fill="both", expand=True)

        project_frame = ttk.LabelFrame(outer, text="项目", padding=8)
        project_frame.pack(fill="x")
        ttk.Label(project_frame, text="项目目录").grid(row=0, column=0, sticky="w")
        ttk.Entry(project_frame, textvariable=self.project_var).grid(
            row=0, column=1, sticky="ew", padx=(8, 6)
        )
        project_frame.columnconfigure(1, weight=1)
        ttk.Button(project_frame, text="浏览…", command=self._browse_project).grid(
            row=0, column=2, padx=(0, 4)
        )
        ttk.Button(project_frame, text="读取", command=self._reload_project).grid(row=0, column=3)

        version_frame = ttk.LabelFrame(outer, text="版本信息", padding=8)
        version_frame.pack(fill="x", pady=(10, 0))
        for column in (1, 3):
            version_frame.columnconfigure(column, weight=1)

        fields = (
            ("模组版本", self.mod_var, 0, 0),
            ("Minecraft", self.minecraft_var, 0, 2),
            ("HTTP 代理（可选）", self.proxy_var, 1, 0),
        )
        for label, variable, row, column in fields:
            ttk.Label(version_frame, text=label).grid(
                row=row, column=column, sticky="w", pady=3
            )
            ttk.Entry(version_frame, textvariable=variable).grid(
                row=row, column=column + 1, sticky="ew", padx=(8, 14), pady=3
            )

        ttk.Label(version_frame, textvariable=self.meteor_dep_var, foreground="#555555").grid(
            row=2, column=0, columnspan=4, sticky="w", pady=(6, 0)
        )
        ttk.Label(version_frame, textvariable=self.preview_var, foreground="#1565c0").grid(
            row=3, column=0, columnspan=4, sticky="w", pady=(2, 0)
        )

        actions = ttk.LabelFrame(outer, text="操作", padding=8)
        actions.pack(fill="x", pady=(10, 0))

        buttons = (
            ("获取最新适配版本", self._fetch_latest),
            ("按 MC 查询适配", self._fetch_for_mc),
            ("应用配置", self._apply_clicked),
            ("应用并构建", self._build_clicked),
            ("打开项目目录", self._open_project),
            ("打开输出目录", self._open_output),
            ("打开归档目录", self._open_archive),
        )
        for index, (text, command) in enumerate(buttons):
            button = ttk.Button(actions, text=text, command=command)
            button.grid(row=0, column=index, sticky="ew", padx=(0, 6))
            actions.columnconfigure(index, weight=1)
            self.action_buttons.append(button)

        status_frame = ttk.Frame(outer)
        status_frame.pack(fill="x", pady=(10, 4))
        ttk.Label(status_frame, text="状态：").pack(side="left")
        ttk.Label(status_frame, textvariable=self.status_var, foreground="#2e7d32").pack(
            side="left"
        )

        log_frame = ttk.LabelFrame(outer, text="日志", padding=4)
        log_frame.pack(fill="both", expand=True)
        scrollbar = ttk.Scrollbar(log_frame, orient="vertical")
        scrollbar.pack(side="right", fill="y")
        self.log_text = tk.Text(
            log_frame,
            height=14,
            wrap="none",
            state="disabled",
            font=("Consolas", 9),
            yscrollcommand=scrollbar.set,
        )
        self.log_text.pack(side="left", fill="both", expand=True)
        scrollbar.configure(command=self.log_text.yview)
        self.log_text.tag_configure("info", foreground="#1565c0")
        self.log_text.tag_configure("success", foreground="#2e7d32")
        self.log_text.tag_configure("error", foreground="#c62828")

    def _bind_preview(self) -> None:
        for variable in (self.mod_var, self.minecraft_var):
            variable.trace_add("write", self._update_preview)

    def _update_preview(self, *_: object) -> None:
        mod_version = self.mod_var.get().strip() or "?"
        minecraft = self.minecraft_var.get().strip() or "?"
        self.preview_var.set(f"产物：{artifact_name(mod_version, minecraft)}")
        dependency = f"{minecraft}-SNAPSHOT"
        self.meteor_dep_var.set(
            f"Meteor 依赖：{dependency}    运行要求：{meteor_compat(minecraft)}"
        )

    # Queue / logging -----------------------------------------------------

    def _post(self, callback) -> None:
        self.ui_queue.put(callback)

    def _poll_queue(self) -> None:
        try:
            while True:
                callback = self.ui_queue.get_nowait()
                callback()
        except queue.Empty:
            pass
        self.after(70, self._poll_queue)

    def _append_log_now(self, message: str, tag: str | None = None) -> None:
        self.log_text.configure(state="normal")
        self.log_text.insert("end", message + "\n", tag or ())
        self.log_text.see("end")
        self.log_text.configure(state="disabled")

    def _log(self, message: str, tag: str | None = None) -> None:
        self._post(lambda: self._append_log_now(message, tag))

    def _set_status(self, message: str) -> None:
        self._post(lambda: self.status_var.set(message))

    def _set_var(self, variable: tk.StringVar, value: str) -> None:
        self._post(lambda: variable.set(value))

    def _set_busy(self, busy: bool) -> None:
        self.busy = busy
        state = "disabled" if busy else "normal"
        for button in self.action_buttons:
            button.configure(state=state)
        self.status_var.set("处理中…" if busy else "就绪")

    def _finish_busy(self) -> None:
        self._set_busy(False)

    def _run_async(self, title: str, function, *args) -> None:
        if self.busy:
            return
        self._set_busy(True)
        self._log(f"=== {title} ===", "info")

        def worker() -> None:
            try:
                function(*args)
            except Exception as error:  # noqa: BLE001 - show any failure in the GUI
                self._log(f"失败：{error}", "error")
                self._post(lambda message=str(error): messagebox.showerror(APP_TITLE, message))
            finally:
                self._post(self._finish_busy)

        threading.Thread(target=worker, daemon=True).start()

    # Project loading -----------------------------------------------------

    def _browse_project(self) -> None:
        path = filedialog.askdirectory(initialdir=self.project_var.get() or str(Path.cwd()))
        if path:
            self.project_var.set(path)
            self._reload_project()

    def _reload_project(self) -> None:
        try:
            self._load_project(Path(self.project_var.get()))
        except Exception as error:  # noqa: BLE001
            messagebox.showerror(APP_TITLE, str(error))

    def _load_project(self, project: Path) -> None:
        project = project.expanduser().resolve()
        properties_path = project / "gradle.properties"
        fabric_path = project / "src" / "main" / "resources" / "fabric.mod.json"
        if not properties_path.is_file() or not fabric_path.is_file():
            raise ValueError(f"不是有效的 addon 项目目录：{project}")

        properties = read_properties(properties_path)
        self.project_var.set(str(project))
        self.mod_var.set(properties.get("mod_version", "1.0.0"))
        self.minecraft_var.set(properties.get("minecraft_version", "26.3"))
        self._update_preview()

    # Validation ----------------------------------------------------------

    def _collect_config(self) -> Config:
        project = Path(self.project_var.get().strip()).expanduser().resolve()
        if not (project / "gradle.properties").is_file():
            raise ValueError("项目目录下找不到 gradle.properties。")
        if not (project / "src" / "main" / "resources" / "fabric.mod.json").is_file():
            raise ValueError("项目目录下找不到 fabric.mod.json。")

        mod_version = self.mod_var.get().strip()
        minecraft = self.minecraft_var.get().strip()
        proxy = self.proxy_var.get().strip()

        if not MOD_RE.fullmatch(mod_version):
            raise ValueError("模组版本格式不正确，例如 1.1.0。")
        if not MC_RE.fullmatch(minecraft):
            raise ValueError("Minecraft 版本格式不正确，例如 26.3。")

        return Config(
            project=project,
            mod_version=mod_version,
            minecraft=minecraft,
            proxy=proxy,
        )

    # Actions -------------------------------------------------------------

    def _fetch_latest(self) -> None:
        proxy = self.proxy_var.get().strip()
        self._run_async("查询最新适配版本", self._fetch_latest_action, proxy)

    def _fetch_latest_action(self, proxy: str) -> None:
        self._set_status("正在查询 Meteor 最新 MC 版本…")
        minecraft = latest_meteor_minecraft(proxy)
        self._set_var(self.minecraft_var, minecraft)
        self._log(f"最新适配 Minecraft：{minecraft}", "success")
        self._set_status("版本查询完成")

    def _fetch_for_mc(self) -> None:
        minecraft = self.minecraft_var.get().strip()
        if not MC_RE.fullmatch(minecraft):
            messagebox.showerror(APP_TITLE, "请先填写正确的 Minecraft 版本，例如 26.3。")
            return
        proxy = self.proxy_var.get().strip()
        self._run_async("查询指定 MC 适配", self._fetch_for_mc_action, minecraft, proxy)

    def _fetch_for_mc_action(self, minecraft: str, proxy: str) -> None:
        self._set_status(f"正在查询 Minecraft {minecraft}…")
        if meteor_available(minecraft, proxy):
            self._log(f"Meteor Maven 已提供 {minecraft}-SNAPSHOT。", "success")
        else:
            self._log(
                f"Meteor Maven 没有 {minecraft}-SNAPSHOT（可能尚未适配该 MC 版本）。",
                "error",
            )
        self._set_status("版本查询完成")

    def _apply_clicked(self) -> None:
        try:
            config = self._collect_config()
        except Exception as error:  # noqa: BLE001
            messagebox.showerror(APP_TITLE, str(error))
            return
        self._run_async("应用配置", self._apply_action, config)

    def _apply_action(self, config: Config) -> None:
        self._set_status("正在写入版本配置…")
        for warning in template_warnings(config.project):
            self._log(f"警告：{warning}", "error")
        changed = apply_config(config)
        if changed:
            self._log(f"已更新：{', '.join(changed)}", "success")
        else:
            self._log("配置没有变化。", "info")
        self._log(f"产物命名：{artifact_name(config.mod_version, config.minecraft)}", "success")
        self._set_status("配置已应用")

    def _build_clicked(self) -> None:
        try:
            config = self._collect_config()
        except Exception as error:  # noqa: BLE001
            messagebox.showerror(APP_TITLE, str(error))
            return
        self._run_async("应用并构建", self._apply_and_build_action, config)

    def _apply_and_build_action(self, config: Config) -> None:
        self._set_status("正在应用配置…")
        for warning in template_warnings(config.project):
            self._log(f"警告：{warning}", "error")
        changed = apply_config(config)
        self._log(
            f"已更新：{', '.join(changed)}" if changed else "配置没有变化。",
            "success" if changed else "info",
        )

        self._set_status("正在构建，请稍候…")
        jar = run_build(config, self._log)
        self._log(f"输出文件：{jar}", "success")
        self._set_status(f"构建完成：{jar.name}")

    def _open_project(self) -> None:
        self._open_path(Path(self.project_var.get()))

    def _open_output(self) -> None:
        output = Path(self.project_var.get()) / "build" / "libs"
        output.mkdir(parents=True, exist_ok=True)
        self._open_path(output)

    def _open_archive(self) -> None:
        archive = Path(self.project_var.get()) / DIST_DIR
        archive.mkdir(parents=True, exist_ok=True)
        self._open_path(archive)

    def _open_path(self, path: Path) -> None:
        try:
            if os.name == "nt":
                os.startfile(str(path))  # type: ignore[attr-defined]
            elif sys.platform == "darwin":
                subprocess.Popen(["open", str(path)])
            else:
                subprocess.Popen(["xdg-open", str(path)])
        except Exception as error:  # noqa: BLE001
            messagebox.showerror(APP_TITLE, f"无法打开目录：{error}")


def main() -> None:
    try:
        from ctypes import windll

        windll.shcore.SetProcessDpiAwareness(1)
    except Exception:  # noqa: BLE001 - optional DPI improvement
        pass

    app = VersionManagerApp()
    app.mainloop()


if __name__ == "__main__":
    main()
