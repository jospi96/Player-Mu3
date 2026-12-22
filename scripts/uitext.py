import subprocess, sys, xml.etree.ElementTree as ET
subprocess.run(["adb", "shell", "uiautomator", "dump", "--compressed", "/sdcard/u.xml"], capture_output=True)
subprocess.run(["adb", "pull", "/sdcard/u.xml", "/tmp/u.xml"], capture_output=True)
print(" | ".join(t for n in ET.parse("/tmp/u.xml").iter("node") for t in (n.get("text"), n.get("content-desc")) if t))
