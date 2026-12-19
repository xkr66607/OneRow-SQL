"""One isolated emulator only. Cold offline cloze and a process restart across local dates.

Boot a disposable AVD named ShiwenFresh4 in airplane mode with Wi-Fi off.
This installs the specified APK only when absent and leaves the synthetic cards
in place. Nothing is cleared. An AVD timezone change simulates the second day.
"""

import argparse
import datetime as dt
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--serial", required=True)
parser.add_argument("--apk", required=True, type=Path)
parser.add_argument("--debug", action="store_true")
opts = parser.parse_args()
if not __debug__ or not re.fullmatch("emulator-[0-9]+", opts.serial):
    raise SystemExit("Use normal Python and a dedicated emulator")
app = "cn.shiwen.study" + (".debug" if opts.debug else "")
apk = opts.apk.resolve(strict=True)
if apk.suffix != ".apk" or not apk.is_file():
    raise SystemExit("Expected an APK")


def dev(*args):
    return (
        subprocess.check_output(["adb", "-s", opts.serial, *args], timeout=60)
        .decode("utf8", "replace")
        .replace("\r", "")
        .strip()
    )


def sh(*args):
    return dev("shell", *args)


assert dev("emu", "avd", "name").splitlines()[0] == "ShiwenFresh4"
assert sh("getprop", "ro.kernel.qemu") == "1"
assert sh("settings", "get", "global", "airplane_mode_on") == "1"


def screen():
    for _ in range(4):
        try:
            xml = dev("exec-out", "uiautomator", "dump", "/dev/tty")
            xml = xml[xml.index("<?xml") : xml.index("</hierarchy>") + 12]
            rows = []
            for v in ET.fromstring(xml).iter("node"):
                a = v.attrib
                if a["package"] != app:
                    continue
                b = list(map(int, re.findall(r"-?\d+", a["bounds"])))
                title = a["text"] or a["content-desc"]
                if title or a["class"].endswith("EditText"):
                    rows.append(
                        (
                            "input" if a["class"].endswith("EditText") else "text",
                            title,
                            b,
                        )
                    )
            if rows:
                return rows
        except (ValueError, ET.ParseError):
            pass
        time.sleep(0.43)
    raise ValueError("App view unavailable")


def get(name, seek=False):
    for i in range(6 if seek else 1):
        for _, label, b in screen():
            if label == name and b[3] - b[1] >= 40:
                return b
        if seek and i < 5:
            if i == 2:
                up()
            else:
                down()
    raise AssertionError("Action unavailable: " + name)


def tap(name):
    x, y, w, z = get(name, True)
    sh("input", "tap", str((x + w) // 2), str((y + z) // 2))
    time.sleep(0.63)


def down():
    sh("input", "swipe", "850", "1740", "850", "650", "525")
    time.sleep(0.58)


def up():
    sh("input", "swipe", "710", "740", "710", "1860", "510")
    time.sleep(0.58)


def fill(n, value):
    assert re.fullmatch(r"[a-zA-Z0-9. ]+", value)
    rows = [a for a in screen() if a[0] == "input"]
    t, l, (x, y, w, z) = rows[n]
    sh("input", "tap", str((x + w) // 2), str((y + z) // 2))
    time.sleep(0.38)
    sh("input", "text", value.replace(" ", "%s"))
    time.sleep(0.4)
    if "mInputShown=true" in sh("dumpsys", "input_method"):
        sh("input", "keyevent", "KEYCODE_BACK")
    time.sleep(0.5)


def visible(s):
    assert any(s in l for _, l, _ in screen()), s


def offline():
    assert sh("settings", "get", "global", "airplane_mode_on") == "1"
    assert sh("settings", "get", "global", "wifi_on") == "0"
    assert "Active default network: none" in sh("dumpsys", "connectivity")
    assert "granted=true" not in "".join(
        l
        for l in sh("dumpsys", "package", app).splitlines()
        if "android.permission.RECORD_AUDIO:" in l or "android.permission.CAMERA:" in l
    )


def hidden():
    values = screen()
    assert any("lamp" in s for _, s, _ in values), "The prompt must be visible"
    assert not any("mW" in s or "MW" in s for _, s, _ in values), (
        "Answer leaked into question"
    )


def change_zone(zone):
    sh("cmd", "alarm", "set-timezone", zone)
    time.sleep(1)
    assert sh("getprop", "persist.sys.timezone") == zone
    return dt.date.fromisoformat(sh("date", "+%F"))


def launch():
    offline()
    sh("input", "keyevent", "KEYCODE_WAKEUP")
    sh("wm", "dismiss-keyguard")
    ret = sh("am", "start", "-W", "-n", app + "/cn.shiwen.study.MainActivity")
    assert "Status: ok" in ret
    time.sleep(1.1)
    print(
        "launch",
        next((v for v in ret.splitlines() if "TotalTime" in v), "time unavailable"),
        flush=True,
    )


def run():
    assert "package:" + app not in sh("pm", "list", "packages", app).splitlines()
    other = sh("pm", "list", "packages", "-3").splitlines()
    assert all(
        s
        in (
            "package:cn.shiwen.study.debug",
            "package:cn.shiwen.study",
            "package:cn.shiwen.study.debug.test",
        )
        for s in other
    )
    first = change_zone("Pacific/Honolulu")
    assert "Success" in dev("install", "-t", str(apk))
    launch()
    tap("拍照提问")
    tap("文字挖空")
    fill(0, "Optics")
    fill(1, "One lamp uses 43 mW. Another lamp uses 12 W.")
    fill(2, "mW")
    tap("保存并继续学习")
    tap("先自己试试")
    hidden()
    fill(0, "MW")
    tap("提交作答")
    visible("结果有误")
    tap("遮住原词再写一次")
    hidden()
    fill(0, "mW")
    tap("核对订正")
    visible("本次订正相符")
    visible("结果有误")
    tap("加入明天")
    visible("手动安排")
    print(
        "PASS first offline launch, two facts, case matters, rewrite does not erase the mistake",
        flush=True,
    )
    sh("am", "force-stop", app)
    tomorrow = change_zone("Pacific/Kiritimati")
    assert tomorrow - first == dt.timedelta(days=1)
    launch()
    tap("复习")
    visible("1 个问题")
    tap("开始今天的复习")
    hidden()
    fill(0, "mW")
    tap("提交作答")
    visible("结果正确")
    visible("对照上次错误")
    visible("上次写成　MW")
    visible("本次作答　mW")
    offline()
    print(
        "PASS",
        first,
        tomorrow,
        "one due question after restart, previous error shown only after hand-in",
        flush=True,
    )
    print(
        "PASS dates simulated by AVD timezone, no access to microphone or camera granted",
        flush=True,
    )


offline()
old_zone = sh("getprop", "persist.sys.timezone")
auto = sh("settings", "get", "global", "auto_time_zone")
assert re.fullmatch("[A-Za-z0-9_+/-]+", old_zone) and auto in ("1", "0", "null")
try:
    sh("settings", "put", "global", "auto_time_zone", "0")
    run()
finally:
    change_zone(old_zone)
    if auto == "null":
        sh("settings", "delete", "global", "auto_time_zone")
    else:
        sh("settings", "put", "global", "auto_time_zone", auto)
