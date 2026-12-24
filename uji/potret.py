#!/usr/bin/env python3
"""Phone pictures for the README, taken from the released app in an emulator. Usage: potret.py <apk> <sample-dir> <out-dir>
Only our own sample files (uji/contoh) are on the device."""
import glob, os, re, subprocess, sys, time

APK, CONTOH, OUT = sys.argv[1:4]
PKG = "com.musacmyk.konverta"
os.makedirs(OUT, exist_ok=True)

def sh(*a, timeout=400): return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=timeout, errors="replace").stdout
def shell(c): return sh("shell", c)
def shot(n):
    with open(f"{OUT}/{n}.png", "wb") as f: subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f)
    print("potret", n, flush=True)
def ui(): shell("uiautomator dump /sdcard/u.xml"); return sh("exec-out", "cat", "/sdcard/u.xml")
def find(t):
    m = re.search(r'(?:text|content-desc)="' + t + r'"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', ui())
    return m and ((int(m[1]) + int(m[3])) // 2, (int(m[2]) + int(m[4])) // 2)
def wait(t, sec=60):
    end = time.time() + sec
    while time.time() < end:
        p = find(t)
        if p: return p
        time.sleep(1)
    shot("gagal"); print(re.findall(r'(?:text|content-desc)="([^"]+)"', ui())); sys.exit(f"tidak ditemukan: {t}")
def tap(t, sec=60): p = wait(t, sec); shell(f"input tap {p[0]} {p[1]}"); time.sleep(2)
def pick(name):
    """Through Android's own file picker, as a user would."""
    tap("Pilih file"); time.sleep(3)
    if not find(re.escape(name)): tap("Show roots", 10); tap("Downloads", 10)
    tap(re.escape(name)); wait("Kosongkan"); time.sleep(3)
def start(): shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS"); shell(f"am force-stop {PKG}"); shell(f"am start -n {PKG}/.MainActivity"); wait("Pilih file"); time.sleep(3)
def clean_bar():
    shell("settings put global sysui_demo_allowed 1")
    for c in ("enter", "clock -e hhmm 0900", "battery -e level 100 -e plugged false", "network -e wifi show -e level 4 -e fully true",
              "network -e mobile hide", "notifications -e visible false"): shell(f"am broadcast -a com.android.systemui.demo -e command {c}")

sh("root"); time.sleep(5); sh("wait-for-device")
shell("settings put global hide_error_dialogs 1"); time.sleep(25)
# The emulator's own home screen sometimes hangs and puts a dialog over everything
shell("am force-stop com.google.android.apps.nexuslauncher"); shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
print(sh("install", APK))
for f in glob.glob(f"{CONTOH}/*"):
    if f.endswith((".jpg", ".mp4")): sh("push", f, "/sdcard/Download/")
shell("content call --uri content://media --method scan_volume --arg external_primary"); time.sleep(4); clean_bar()

# The welcome message is read, so the bell shows no number
start(); tap("Notifikasi[^\"]*"); time.sleep(3); shell("input keyevent BACK"); time.sleep(2)
shot("1-buka")
pick("Foto lembar kebun.jpg"); shot("2-donat")

# Scan: the donut has no text nodes, so tap the slice by the picture it draws (found from the first run)
x, y = (int(v) for v in os.environ.get("IRISAN_SCAN", "0,0").split(","))
if x:
    shell(f"input tap {x} {y}"); wait("Simpan PDF"); time.sleep(12); shot("3-atur-scan")
    tap("Atur sudut"); time.sleep(2); shot("3b-sudut"); tap("Selesai"); time.sleep(6)
    tap("Simpan PDF"); wait(r"[^\"]*\(scan\)\.pdf", 120); time.sleep(3); tap("Kosongkan"); time.sleep(2); shot("4-hasil")
    sh("pull", "/sdcard/Download/Konverta", f"{OUT}/")

start(); pick("Video kebun sekolah.mp4"); shot("5-video")
p = find("Potong dulu"); shell(f"input tap 915 {p[1] + 18}"); time.sleep(3); shot("5b-potong")
start(); tap("Bagikan aplikasi"); time.sleep(2); shot("6-bagikan")
shell("cmd uimode night yes"); time.sleep(3); clean_bar(); start(); pick("Video kebun sekolah.mp4"); shot("7-gelap")
print(re.findall(r'(?:text|content-desc)="([^"]+)"', ui()))
