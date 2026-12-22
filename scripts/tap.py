import re, subprocess, sys, xml.etree.ElementTree as ET
want = sys.argv[1]
subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/u.xml"], capture_output=True)
subprocess.run(["adb", "pull", "/sdcard/u.xml", "/tmp/u.xml"], capture_output=True)
for n in ET.parse("/tmp/u.xml").iter("node"):
    if want.lower() in (n.get("text", "") + " " + n.get("content-desc", "")).lower():
        a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
        subprocess.run(["adb", "shell", "input", "tap", str((a + c) // 2), str((b + d) // 2)])
        print("tap", want); sys.exit(0)
print("NOT FOUND", want); sys.exit(1)
