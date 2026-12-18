"""One public course goes from an offline browser to an isolated Android emulator and back.
Set SHIWEN_TEST_EMULATOR=emulator-5584 for the cross-platform step. No personal data.
"""

import base64
import os
import re
import subprocess
from urllib.parse import urlparse

from playwright.sync_api import expect
from web_harness import checkpoint, scenario

password = "两个设备·Study42"
device = os.environ.get("SHIWEN_TEST_EMULATOR", "")


def android(data):
    assert re.fullmatch(r"emulator-\d{4,5}", device)
    assert len(data) < 4000
    case = (
        "cn.shiwen.study.CampusFlows#handoffResumesAWebDraftAndReturnsTwoVerifiedRows"
    )
    run = subprocess.run(
        [
            "adb",
            "-s",
            device,
            "shell",
            "am",
            "instrument",
            "-w",
            "-r",
            "-e",
            "class",
            case,
            "-e",
            "courseFixture",
            base64.b64encode(data).decode("ascii"),
            "cn.shiwen.study.debug.test/androidx.test.runner.AndroidJUnitRunner",
        ],
        capture_output=True,
        check=True,
        timeout=180,
    )
    log = run.stdout.decode("utf-8", errors="replace")
    assert "OK (1 test)" in log and "INSTRUMENTATION_STATUS_CODE: -" not in log, (
        "\n".join(
            l[:200] for l in log.splitlines() if "stack=" in l or "CampusFlows.kt:" in l
        )[:800]
    )
    found = re.search(r"courseReply=([A-Za-z0-9+/=]+)", log)
    assert found
    return base64.b64decode(found[1], validate=True)


with scenario("exchange") as app:
    sent = []

    def start():
        context = app.browser.new_context(
            viewport={"width": 390, "height": 844},
            has_touch=True,
            is_mobile=True,
            accept_downloads=True,
        )
        app.page = page = app.newtab(context)
        page.on("request", lambda r: sent.append(r.url) if r.method == "POST" else None)
        app.goto("course/linear")
        page.evaluate("navigator.serviceWorker.ready.then(r=>r.scope)")
        page.reload(wait_until="networkidle")
        context.set_offline(True)
        return page

    def open_modal():
        app.goto("course/linear")
        app.page.locator("button").filter(has_text="换设备接着学").first.click()
        app.see("带走本课")

    p = start()
    app.hit("从头学")
    app.field("本节笔记").fill("网页记号 701")
    app.see("笔记已存到本机")
    app.hit("直接练习")
    app.hit("开始独立练习")
    p.locator(".answer-options button").first.tap()
    app.field("我的判断依据").fill("合成依据")
    app.hit("提交答案")
    app.see("答卷回顾")
    app.goto("learn/lin1")
    app.hit("再做一题")
    p.locator(".answer-options button").nth(1).tap()
    app.hit("给我一步提示")
    app.see("已使用提示")
    app.hit("稍后继续")
    open_modal()
    app.see("和未交的单题练习")
    notes = p.get_by_label("附上笔记、自写理由和异议说明")
    expect(notes).not_to_be_checked()
    notes.check()
    app.field("文件口令").fill(password)
    app.field("再输一次口令").fill("密码不匹配123")
    expect(app.btn("下载加密文件")).to_be_disabled()
    app.field("再输一次口令").fill(password)
    with p.expect_download() as target:
        app.hit("下载加密文件")
    payload = target.value.path().read_bytes()
    assert payload.startswith(b"SHICRS01") and "网页记号".encode() not in payload
    checkpoint(
        "course export, notes opt-in, mismatched passwords block download and no source in clear text"
    )
    if device:
        # Only locally built test assets may feed the device test.
        assert urlparse(app.base).hostname in ("127.0.0.1", "localhost")
        payload = android(payload)
        checkpoint(
            "web file loaded by Android, previous help retained, pending answer submitted through Compose and re-exported"
        )
    p.context.close()
    p = start()

    def import_file(data, secret=password):
        open_modal()
        app.hit("从文件接续")
        p.locator("dialog input[type=file]").set_input_files(
            {
                "name": "exchange.swc",
                "mimeType": "application/octet-stream",
                "buffer": data,
            }
        )
        app.field("文件口令").fill(secret)
        app.hit("解密并预览")

    for data, secret in [
        (payload, "不正确的测试密码"),
        (payload[:-1] + bytes([payload[-1] ^ 1]), password),
    ]:
        import_file(data, secret)
        app.see("口令不符或文件损坏")
        expect(app.btn("确认合并")).to_have_count(0)
        app.hit("取消")
        app.see("已练 0 / 7 节")
    import_file(payload)
    app.see("将新增 1 节、" + ("2" if device else "1") + " 条作答")
    app.shot("course-preview")
    app.hit("确认合并")
    app.see("已练 1 / 7 节")
    import_file(payload)
    app.see("将新增 0 节、0 条作答")
    app.hit("确认合并")
    app.see("已合并")
    app.goto("learn/lin1")
    expected = "网页记号 701" + (" · 安卓已续写" if device else "")
    expect(app.field("本节笔记")).to_have_value(expected)
    if device:
        expect(p.get_by_text("继续未交练习", exact=False)).to_have_count(0)
    else:
        p.locator(".pendingone").click()
        app.see("已使用提示")
    assert not sent
    checkpoint(
        "offline import rejected wrong password and tampering, preview before commit, duplicate merge adds zero, exact note restored, zero POST"
    )
    p.context.close()
