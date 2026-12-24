#!/usr/bin/env python3
"""Windows pictures for the README: starts the released Konverta.exe and photographs its real window.
Usage: potret_windows.py <Konverta.exe> <sample-dir> <out-dir>"""
import ctypes, ctypes.wintypes as w, os, pathlib, subprocess, sys, time, winreg
import pyautogui, pyperclip
from PIL import ImageGrab

EXE, CONTOH, OUT = sys.argv[1], pathlib.Path(sys.argv[2]).resolve(), pathlib.Path(sys.argv[3])
OUT.mkdir(exist_ok=True)
ctypes.windll.shcore.SetProcessDpiAwareness(2)
u = ctypes.windll.user32

def biggest_screen():
    """The test machine starts at 1024 x 768, too low for the whole window."""
    import win32api, win32con
    modes, i = set(), 0
    while True:
        try: m = win32api.EnumDisplaySettings(None, i)
        except Exception: break
        modes.add((m.PelsHeight, m.PelsWidth)); i += 1
    print("layar tersedia", sorted(modes), flush=True)
    for h, wd in sorted((m for m in modes if m[1] >= m[0]), reverse=True):
        m = win32api.EnumDisplaySettings(None, win32con.ENUM_CURRENT_SETTINGS)
        m.PelsWidth, m.PelsHeight, m.Fields = wd, h, win32con.DM_PELSWIDTH | win32con.DM_PELSHEIGHT
        r = win32api.ChangeDisplaySettings(m, 0); time.sleep(3)
        print("layar dicoba", wd, h, r, pyautogui.size(), flush=True)
        if r == 0: return
biggest_screen()
SW, SH = pyautogui.size()
SCALE = max(1.0, int((SH - 60) / 900 * 4) / 4)
print("layar", SW, SH, "skala", SCALE, flush=True)
os.environ["JAVA_TOOL_OPTIONS"] = f"-Dsun.java2d.uiScale={SCALE}"

def window():
    found = []
    @ctypes.WINFUNCTYPE(ctypes.c_bool, w.HWND, w.LPARAM)
    def each(h, _):
        t = ctypes.create_unicode_buffer(200); u.GetWindowTextW(h, t, 200)
        if u.IsWindowVisible(h) and t.value == "Konverta": found.append(h)
        return True
    u.EnumWindows(each, 0)
    return found[0] if found else None
def rect(h):
    r = w.RECT(); ctypes.windll.dwmapi.DwmGetWindowAttribute(h, 9, ctypes.byref(r), ctypes.sizeof(r)); return r.left, r.top, r.right, r.bottom
def shot(n): pyautogui.moveTo(SW - 2, SH - 200); time.sleep(.6); ImageGrab.grab(rect(window())).save(OUT / f"{n}.png"); print("potret", n, rect(window()), flush=True)
def click(x, y):
    """In the app's own units, from the window's top-left corner."""
    l, t, *_ = rect(window()); pyautogui.click(l + x * SCALE, t + 31 + (y - 31) * SCALE)  # the title bar itself is not scaled
    time.sleep(1.5)
def dark(on):
    with winreg.CreateKey(winreg.HKEY_CURRENT_USER, r"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize") as k:
        for n in ("AppsUseLightTheme", "SystemUsesLightTheme"): winreg.SetValueEx(k, n, 0, winreg.REG_DWORD, 0 if on else 1)
def start():
    subprocess.run(["taskkill", "/im", "Konverta.exe", "/f"], capture_output=True); time.sleep(2)
    subprocess.Popen([EXE], cwd=pathlib.Path(EXE).parent)
    for _ in range(60):
        if window(): break
        time.sleep(1)
    time.sleep(9); h = window(); u.SetWindowPos(h, 0, 20, 5, 0, 0, 1); u.SetForegroundWindow(h); time.sleep(1)
def pick(name):
    click(*PILIH); time.sleep(3); pyperclip.copy(str(CONTOH / name)); pyautogui.hotkey("ctrl", "v"); time.sleep(1); pyautogui.press("enter"); time.sleep(5)

PILIH = tuple(int(v) for v in os.environ.get("PILIH", "0,0").split(","))
SCAN = tuple(int(v) for v in os.environ.get("IRISAN_SCAN_WIN", "0,0").split(","))
dark(False); start()
click(485, 96); time.sleep(2); click(270, 60); time.sleep(2)  # welcome message read, so the bell shows no number
shot("w-buka")
if PILIH[0]:
    pick("Video kebun sekolah.mp4"); shot("w-terang")
    start(); pick("Foto lembar kebun.jpg"); shot("w-foto")
    if SCAN[0]: click(*SCAN); time.sleep(14); shot("w-atur-scan")
    dark(True); start(); pick("Video kebun sekolah.mp4"); shot("w-gelap")
    if SCAN[0]: start(); pick("Foto lembar kebun.jpg"); click(*SCAN); time.sleep(14); shot("w-atur-scan-gelap")
ImageGrab.grab().save(OUT / "w-layar.png")
