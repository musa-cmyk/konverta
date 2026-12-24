#!/usr/bin/env python3
"""Konverta in an Android emulator: opening animation, "Bagikan aplikasi", bell/update, camera and scan.
Usage: hp.py <signed-apk> <out-dir>. The APK must be older than the latest release, so the bell has something to show."""
import os, re, subprocess, sys, time

APK, OUT = sys.argv[1], sys.argv[2]
PKG = "com.musacmyk.konverta"
os.makedirs(OUT, exist_ok=True)
fails = []

def sh(*a, timeout=180):
    return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=timeout, errors="replace").stdout
def shell(c): return sh("shell", c)
def shot(n):
    with open(f"{OUT}/{n}.png", "wb") as f: subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f)
def ui():
    shell("uiautomator dump /sdcard/u.xml"); return sh("exec-out", "cat", "/sdcard/u.xml")
def find(text):
    m = re.search(r'(?:text|content-desc)="[^"]*' + re.escape(text) + r'[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', ui())
    return m and ((int(m[1]) + int(m[3])) // 2, (int(m[2]) + int(m[4])) // 2)
def wait(text, sec=30):
    end = time.time() + sec
    while time.time() < end:
        p = find(text)
        if p: return p
        time.sleep(1)
def tap(text, sec=30):
    p = wait(text, sec)
    if p: shell(f"input tap {p[0]} {p[1]}")
    return bool(p)
def check(name, ok, extra=""):
    print(("LULUS " if ok else "GAGAL ") + name, extra, flush=True)
    if not ok: fails.append(name)
def top(): return shell("dumpsys activity activities | grep -m1 -E 'topResumedActivity|ResumedActivity'").strip()
def chooser(): return any(x in top().lower() for x in ("chooser", "intentresolver"))
def start(sec=10): shell(f"am start -n {PKG}/.MainActivity -a android.intent.action.MAIN"); time.sleep(sec)
def stop(): shell(f"am force-stop {PKG}"); time.sleep(2)

sh("root"); time.sleep(5); sh("wait-for-device")
shell("settings put global hide_error_dialogs 1"); time.sleep(20); shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
sh("uninstall", PKG); print(sh("install", APK, timeout=400))
version = re.search(r"versionName=(\S+)", shell(f"dumpsys package {PKG}") or "versionName=?")[1]
print("versi", version)

# 1. Opening animation, filmed (the test machine turns animations off)
start(12); stop(); shell("settings put global animator_duration_scale 1")
rec = subprocess.Popen(["adb", "shell", "screenrecord --time-limit 20 --size 540x1200 /sdcard/buka.mp4"]); time.sleep(1.5)
start(0); rec.wait(); sh("pull", "/sdcard/buka.mp4", f"{OUT}/buka.mp4")
check("menu tampil setelah animasi pembuka", bool(wait("Pilih file", 15)))
shell("settings put global animator_duration_scale 0"); stop()

# 2. Bagikan aplikasi
start()
check("ikon bagikan di layar utama", tap("Bagikan aplikasi")); check("dua pilihan", bool(wait("Kirim aplikasinya", 15)) and bool(find("Kirim link unduhan")))
check("versi dan keterangan data tampil", bool(find(f"versi {version}")) and bool(find("tidak ikut terkirim"))); shot("1-bagikan")
tap("Kirim aplikasinya")
for _ in range(30):
    if chooser(): break
    time.sleep(1)
time.sleep(3); shot("2-kirim-apk")
own = shell(f"sha256sum $(pm path {PKG} | sed 's/package://')").split()
sent = shell(f"sha256sum /data/data/{PKG}/cache/bagikan/*.apk").split()
check("APK yang dikirim sama persis dengan yang terpasang", bool(own and sent) and own[0] == sent[0], " ".join(sent[-1:]))
check("nama berkas", bool(sent) and sent[-1].endswith(f"/Konverta-{version}.apk"))
check("menu berbagi terbuka (APK)", chooser(), top()[-90:])
shell("input keyevent BACK"); time.sleep(3)
tap("Bagikan aplikasi"); tap("Kirim link unduhan"); time.sleep(8); shot("3-kirim-link")
check("menu berbagi terbuka (link)", chooser(), top()[-90:])
shell("input keyevent BACK"); time.sleep(3); stop()

# 3. The copy survives a restart today and is gone after a day
start(); check("salinan masih ada di hari yang sama", ".apk" in shell(f"ls /data/data/{PKG}/cache/bagikan")); stop()
shell(f"touch -d '2020-01-01 00:00:00' /data/data/{PKG}/cache/bagikan/*.apk")
start(); check("salinan dihapus setelah sehari", ".apk" not in shell(f"ls /data/data/{PKG}/cache/bagikan 2>&1").replace("No such", ""))

# 4. Not enough room: a clear message, no crash
free = int(shell("df /data | tail -1").split()[3]); shell(f"fallocate -l {(free - 25000) * 1024} /data/local/tmp/penuh")
tap("Bagikan aplikasi"); tap("Kirim aplikasinya"); check("pesan penyimpanan penuh", bool(wait("Penyimpanan HP penuh", 20)) and not chooser()); shot("4-penuh")
shell("rm -f /data/local/tmp/penuh"); stop()

# 5. Bell: the update to the latest release is offered
# (GitHub allows only a few anonymous requests per hour from one address, and test machines share theirs.)
def github():
    r = subprocess.run(["curl", "-s", "-i", "https://api.github.com/repos/musa-cmyk/konverta/releases/latest"], capture_output=True, text=True).stdout
    return r.split("\n")[0].strip(), (re.search(r"x-ratelimit-remaining: (\d+)", r, re.I) or [0, "?"])[1]
start(); tap("Notifikasi"); wait("Periksa sekarang")
for i in range(8):
    if find("Update tersedia"): break
    print("GitHub dari mesin uji:", *github(), flush=True)
    tap("Periksa sekarang"); time.sleep(8 if i < 3 else 45)
check("Update tersedia di lonceng", bool(find("Update tersedia")) and bool(find("Unduh APK"))); shot("5-lonceng")
tap("Unduh APK"); time.sleep(6)
asked = re.findall(r"releases/download/\S+", shell("logcat -d | grep -i releases/download") + shell("dumpsys activity intents; dumpsys activity activities"))
print("alamat unduhan update:", asked[:2]); stop()

# 6. Camera and scan with the emulator's camera
shell(f"pm grant {PKG} android.permission.CAMERA"); start()
tap("Scan kamera"); time.sleep(12); shot("6-kamera")
check("kamera terbuka", bool(find("Potret")) and not find("tidak bisa dibuka"))
if not find("Lanjut"): tap("Potret")
check("foto tersimpan", bool(wait("Lanjut", 25))); tap("Lanjut")
check("layar Atur scan terbuka", bool(wait("Atur scan", 40))); time.sleep(8); shot("7-atur-scan")
if find("Selesai"): tap("Selesai"); time.sleep(5)
tap("Simpan PDF"); check("PDF scan tersimpan", bool(wait("(scan).pdf", 90))); shot("8-hasil")
check("berkas PDF ada", ".pdf" in shell("ls /sdcard/Download/Konverta"))

crash = shell(f"logcat -d -b crash | grep -A25 {PKG} | head -60")
check("tidak ada crash", not crash.strip(), crash)
print("HASIL:", "semua lulus" if not fails else f"{len(fails)} gagal: {fails}")
sys.exit(1 if fails else 0)
