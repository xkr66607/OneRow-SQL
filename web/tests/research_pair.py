"""A disposable Android author and Web reviewer. Only use a blank isolated test emulator."""
import base64
import os
from pathlib import Path
from queue import Empty, Queue
import re
import subprocess
from threading import Thread
from urllib.parse import urlsplit

from playwright.sync_api import expect
from studio_service import StudioUser, studio
from web_harness import checkpoint, scenario


device = os.environ.get("SHIWEN_TEST_EMULATOR", "")
assert re.fullmatch(r"emulator-\d{4,5}", device), "Choose a blank test emulator"
adb = ["adb", "-s", device]
assert subprocess.check_output(adb + ["shell", "getprop", "ro.kernel.qemu"]).strip() == b"1"


def run_native(origin, join):
    mode = os.environ.get("SHIWEN_REVIEW_LIBRARY", "no")
    assert mode in ("yes", "no", "pause")
    port = str(urlsplit(origin).port)
    sock = "tcp:" + port
    assert re.fullmatch(r"[a-zA-Z0-9_-]+", join)
    assert sock not in subprocess.check_output(adb + ["reverse", "--list"], text=True)
    subprocess.run(adb + ["reverse", "--no-rebind", sock, sock], check=True)
    failures, events = [], Queue()
    session = subprocess.Popen(
        adb + [
            "shell", "am", "instrument", "-w", "-r",
            "-e", "class", "cn.shiwen.study.ResearchFlows",
            "-e", "reviewPort", port, "-e", "reviewJoin", join,
            "-e", "reviewLibrary", mode,
            "cn.shiwen.study.debug.test/androidx.test.runner.AndroidJUnitRunner",
        ],
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding="utf8", errors="replace",
    )

    def capture():
        current, payload, ok = "", [], False
        try:
            for line in session.stdout:
                if "researchStep=" in line:
                    step = line.strip().split("researchStep=", 1)[1]
                    if step.startswith("START "):
                        current = step.split(" ")[1]
                        assert current in ("android", "remaining")
                        payload = []
                    elif step.startswith("BYTES "):
                        payload.append(step[6:])
                    elif step == "END":
                        binary = base64.b64decode("".join(payload), validate=True)
                        assert binary.startswith(b"PK") and 4096 < len(binary) <= 6 * 1024 * 1024
                        with (Path(app.out) / (current + ".pptx")).open("xb") as handle:
                            handle.write(binary)
                        events.put("SAVED " + current)
                    else:
                        events.put(step)
                elif "stack=" in line or "ResearchFlows.kt:" in line or "Caused by:" in line:
                    failures.append(line[:300].replace(join, "[test]").strip())
                elif line.startswith("OK (1 test)"):
                    ok = True
        finally:
            events.put("PASS" if ok else "FAILED")

    def step(expected):
        try:
            value = events.get(timeout=65)
        except Empty:
            raise AssertionError("Timed out at " + expected + " " + str(failures[:4])) from None
        if not value.startswith(expected):
            raise AssertionError("Unexpected Android state at " + expected + " " + str(failures[:6]))
        return value[len(expected):]

    worker = Thread(target=capture)
    worker.start()
    try:
        step("SAVED android")
        key = step("INVITE ")
        field("共读邀请码").fill(key)
        hit("先看邀请范围")
        see("仅批注此段")
        assert "两份报道同源" not in guest.locator("body").inner_text()
        hit("核对无误，申请加入")
        see("等待对方核对")
        item = guest.locator(".studio-entry").filter(has_text="单段评议")
        expect(item).to_be_visible(timeout=24000)
        item.click()
        see("两份报道同源。 另有走访")
        for hidden in ("阅读室", "原样文本", "采访原件", "只留本人", "K53", "学生甲"):
            assert hidden not in guest.locator("body").inner_text()
        expect(app.btn("分工")).to_have_count(0)
        expect(app.btn("共同稿")).to_have_count(0)
        field("我的批注").fill("采访发生在同一周吗？")
        hit("提交批注")
        step("COMMENT")
        checkpoint("Android published one approved paragraph; real disposable Web account commented after approval")
        step("CLOSED")
        if app.btn("刷新房间").count():
            hit("刷新房间")
        see("无权访问")
        assert "两份报道同源" not in guest.locator("body").inner_text()
        step("SAVED remaining")
        step("PASS")
        checkpoint("Android revoked original, old Web link inaccessible, original PPT blocked and unrelated paragraph exported")
    finally:
        try:
            session.wait(timeout=50)
        except subprocess.TimeoutExpired:
            session.terminate()
            session.wait(timeout=10)
        worker.join(timeout=5)
        subprocess.run(adb + ["reverse", "--remove", sock], check=True)


with scenario("research-pair") as app, studio(app.base) as (endpoint, regcode):
    app.redact = True
    guest = StudioUser(app, endpoint, regcode).client("paperreader", "校外评议", "电脑")
    field, hit, see = app.field, app.hit, app.see
    run_native(endpoint, regcode)
    guest.context.close()
