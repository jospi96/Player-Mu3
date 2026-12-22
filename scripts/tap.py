import re, subprocess, sys, time, xml.etree.ElementTree as ET
want = sys.argv[1]
long = len(sys.argv) > 2 and sys.argv[2] == 'long'

def dump():
    r = subprocess.run(["adb", "shell", "uiautomator", "dump", "--compressed", "/sdcard/u.xml"], capture_output=True, text=True)
    subprocess.run(["adb", "pull", "/sdcard/u.xml", "/tmp/u.xml"], capture_output=True)
    return r.stdout + r.stderr

for attempt in range(4):
    out = dump()
    try:
        nodes = list(ET.parse("/tmp/u.xml").iter("node"))
    except Exception as ex:
        print("parse error", ex, out); time.sleep(2); continue
    for n in nodes:
        if want.lower() in (n.get("text", "") + " " + n.get("content-desc", "")).lower():
            a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
            x, y = str((a + c) // 2), str((b + d) // 2)
            subprocess.run(["adb", "shell", "input", "swipe", x, y, x, y, "900"] if long else ["adb", "shell", "input", "tap", x, y])
            print("tap", want, x, y); sys.exit(0)
    print("attempt", attempt, "dump:", out.strip(), "texts:", [n.get("text") or n.get("content-desc") for n in nodes if n.get("text") or n.get("content-desc")][:25])
    time.sleep(2)
print("NOT FOUND", want); sys.exit(1)
