"""Prepare synthetic media using tools/test-video.ps1 first."""

import os
from pathlib import Path
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

fixtures = Path(os.environ.get("SHIWEN_MEDIA", "work/clip-fixture"))
import tempfile, wave

with tempfile.TemporaryDirectory(prefix="test-speech-", dir=fixtures) as work:
    source = Path(work) / "voice.wav"
    with wave.open(str(source), "wb") as stream:
        stream.setparams((1, 2, 16000, 0, "NONE", ""))
        stream.writeframes((fixtures / "discuss.pcm").read_bytes())
    with scenario("ink_voice", audio=source) as app:
        ctx = app.browser.new_context(
            viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True
        )
        app.page = p = app.newtab(ctx)
        import time

        def until(condition, timeout=16000):
            end = time.monotonic() + timeout / 1000
            while time.monotonic() < end:
                if p.evaluate(condition):
                    return
                p.wait_for_timeout(85)
            raise AssertionError(condition)

        net = []
        p.on(
            "request",
            lambda r: net.append(r.url) if r.method not in ("GET", "HEAD") else None,
        )
        hit, field, see, goto = app.hit, app.field, app.see, app.goto
        goto("settings")
        until("navigator.serviceWorker.controller!==null", timeout=20000)
        hit("准备离线包")
        expect(p.get_by_text("当前版本的页面", exact=False)).to_be_visible(
            timeout=70000
        )
        ctx.set_offline(True)
        ctx.grant_permissions(
            ["microphone"], origin=app.base.rstrip("/").split("/OneRow-SQL")[0]
        )
        goto("capture")
        hit("多页推导草稿")
        field("草稿名称").fill("数据与单位")
        hit("打开空白纸")
        hit("第1行")
        question = field("指着这里想问什么")
        question.fill("现在的提问")
        start = "对着这里说 · 本机 20 秒"
        hit(start)
        see("停止并识别")
        p.wait_for_timeout(8200)
        hit("停止并识别")
        draft = field("校对语音提问")
        expect(draft).to_be_visible(timeout=65000)
        print("local draft",draft.input_value())
        assert "图书馆" in draft.input_value().replace(" ","")
        expect(question).to_have_value("现在的提问")
        draft.fill("图书馆新增人数的分母是哪一个？")
        hit("用这句话替换提问")
        expect(question).to_have_value("图书馆新增人数的分母是哪一个？")
        hit("第2行")
        expect(question).to_have_value("")
        hit(start)
        see("停止并识别")
        hit("暂停")
        expect(app.btn("停止并识别")).to_have_count(0)
        hit("继续书写")
        expect(draft).to_have_count(0)
        expect(question).to_have_value("")
        p.reload(wait_until="networkidle")
        hit("标记 1 · 疑问")
        expect(question).to_have_value("图书馆新增人数的分母是哪一个？")
        assert not net,net
        checkpoint("offline speech at selected handwritten line requires acceptance, switch isolates prompts and pause discards voice")
