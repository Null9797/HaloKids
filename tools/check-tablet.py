#!/usr/bin/env python3
"""Opt-in, local, read-only companion for HaloKids' desktop diagnostics."""
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys

PACKAGE = "studio.halohome.halokids"
HOME = ("-a", "android.intent.action.MAIN", "-c", "android.intent.category.HOME")


def find_adb():
    exe = "adb.exe" if os.name == "nt" else "adb"
    for key in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        if os.environ.get(key):
            candidate = Path(os.environ[key]) / "platform-tools" / exe
            if candidate.is_file():
                return str(candidate)
    return shutil.which(exe)


def invoke(adb, *args):
    result = subprocess.run([adb, *args], capture_output=True, timeout=12, check=False)
    return result.stdout.decode("utf-8", "replace").strip() if result.returncode == 0 else ""


def safe_label(text):
    return "".join(c for c in text[:100] if c.isprintable()) or "无法读取"


def home_status(text, candidates=False):
    names = re.findall(r"(?m)^\s*([A-Za-z0-9_.$]+)/[A-Za-z0-9_.$]+\s*$", text)
    if not names:
        return "无法确定"
    if candidates:
        return "含 HaloKids" if PACKAGE in names else "未找到 HaloKids"
    return "HaloKids" if names == [PACKAGE] else "其他桌面或选择器"


def operation_status(text, op):
    match = re.search(r"\b" + op + r":\s*([a-z_]+)", text)
    return {
        "allow": "允许",
        "ignore": "不允许",
        "deny": "不允许",
        "foreground": "仅前台",
    }.get(match.group(1) if match else "", "请在平板上核实")


def main():
    print("HaloKids 桌面检查。普通安装不需要此工具。")
    print("仅检查一台已授权设备的型号、Android 版本、桌面候选与解析、HaloKids 的三项权限。")
    print("不改设置，不安装软件，不保存报告，不上传。调试授权本身具有更广的权限。")
    if input("确认仅连接自己的测试设备并同意读取以上信息？输入 YES 继续  ").strip() != "YES":
        print("已取消")
        return 0
    adb = find_adb()
    if not adb:
        print("未找到 Android SDK Platform-Tools，可改用应用内的本机检查。")
        return 1
    devices = [line.split() for line in invoke(adb, "devices").splitlines()[1:] if line.strip()]
    if len(devices) != 1 or len(devices[0]) != 2 or devices[0][1] != "device":
        print("请只连接一台已授权的设备。此次未读取平板状态。")
        return 1
    serial = devices[0][0]

    def read(*args):
        return invoke(adb, "-s", serial, "shell", *args)

    print("设备型号", safe_label(read("getprop", "ro.product.model")))
    print("Android 版本", safe_label(read("getprop", "ro.build.version.release")))
    print("桌面候选", home_status(read("cmd", "package", "query-activities", "--brief", *HOME), True))
    print("Home 解析", home_status(read("cmd", "package", "resolve-activity", "--brief", *HOME)))
    for label, op in (("上层显示", "SYSTEM_ALERT_WINDOW"), ("使用情况", "GET_USAGE_STATS"),
                      ("通知", "POST_NOTIFICATION")):
        status = operation_status(read("cmd", "appops", "get", PACKAGE, op), op)
        print(label, status)
    print("请在 HaloKids 内核对无障碍服务连接，再实际按 Home 并检查重启解锁后的行为。")
    print("检查完成后请断开连接并关闭调试。")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, subprocess.TimeoutExpired, KeyboardInterrupt, EOFError):
        sys.exit("已停止检查。可随时使用应用内的本机检查。")
