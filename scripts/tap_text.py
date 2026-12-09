#!/usr/bin/env python3
"""Taps the first on-screen element whose text/content-desc matches (uses uiautomator, works on release builds)."""
import re, subprocess, sys, time

def dump():
    subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui.xml"], capture_output=True)
    return subprocess.run(["adb", "shell", "cat", "/sdcard/ui.xml"], capture_output=True, text=True).stdout

def tap(label, timeout=20):
    end = time.time() + timeout
    while time.time() < end:
        xml = dump()
        for m in re.finditer(r'<node [^>]*>', xml):
            node = m.group(0)
            if f'text="{label}"' in node or f'content-desc="{label}"' in node:
                b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
                x1, y1, x2, y2 = map(int, b.groups())
                subprocess.run(["adb", "shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2)])
                print(f"tapped '{label}'"); return True
        time.sleep(1.5)
    print(f"NOT FOUND: '{label}'"); return False

if __name__ == "__main__":
    sys.exit(0 if tap(sys.argv[1]) else 1)
