import re, subprocess, sys, xml.etree.ElementTree as ET
want = sys.argv[1]
long = len(sys.argv) > 2 and sys.argv[2] == 'long'
subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/u.xml"], capture_output=True)
subprocess.run(["adb", "pull", "/sdcard/u.xml", "/tmp/u.xml"], capture_output=True)
for n in ET.parse("/tmp/u.xml").iter("node"):
    if want.lower() in (n.get("text", "") + " " + n.get("content-desc", "")).lower():
        a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
        x, y = str((a + c) // 2), str((b + d) // 2)
        subprocess.run(["adb", "shell", "input", "swipe", x, y, x, y, "900"] if long else ["adb", "shell", "input", "tap", x, y])
        print("tap", want); sys.exit(0)
print("NOT FOUND", want); sys.exit(1)
