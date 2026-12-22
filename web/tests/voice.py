"""Prepare synthetic media using tools/test-video.ps1 first."""

import os
from pathlib import Path
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

fixtures = Path(os.environ.get("SHIWEN_MEDIA", "work/clip-fixture"))
A, B, subs = [fixtures / name for name in ["morning.mp4", "evening.mp4", "room.srt"]]
assert all(x.is_file() for x in (A, B, subs))
import tempfile, wave

with tempfile.TemporaryDirectory(prefix="test-speech-", dir=fixtures) as work:
    source = Path(work) / "voice.wav"
    with wave.open(str(source), "wb") as stream:
        stream.setparams((1, 2, 16000, 0, "NONE", ""))
        stream.writeframes((fixtures / "discuss.pcm").read_bytes())
    with scenario("voice", audio=source) as app:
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
        goto("record")
        p.get_by_label("我已取得本次录音许可").check()
        hit("开始录课")
        see("刚刚没听懂")
        field("用自己的话标记").fill("新增人数如何换算")
        p.wait_for_timeout(8700)
        hit("刚刚没听懂")
        hit("暂停")
        p.wait_for_timeout(230)
        hit("继续录制")
        p.wait_for_timeout(1800)
        hit("结束录课")
        hit("结束录音")
        hit("保存到资料库")
        see("新增人数如何换算")
        hit("本机转写标记前后")
        expect(p.get_by_text("逐句回听，核对后勾选")).to_be_visible(timeout=65000)
        lines = p.get_by_role("textbox", name="校对第").all()
        sample = [el.input_value() for el in lines]
        assert len(lines) >= 2 and "图书馆" in "".join(sample).replace(" ", ""), sample
        print("asr", sample)
        field("校对第 1 句").fill("图书馆的新增人数计算。")
        field("校对第 2 句").fill("未勾选的错误句。")
        p.get_by_label("保留第 2 句").uncheck()
        hit("追加核过的原文")
        expect(p.locator("blockquote").first).to_contain_text("图书馆的新增人数计算。")
        p.reload()
        expect(p.locator("blockquote").first).to_contain_text("图书馆的新增人数计算。")
        p.get_by_text("逐句回听已核对的原文", exact=False).click()
        expect(p.locator(".classcue").first).to_contain_text("图书馆的新增人数计算。")
        expect(p.locator(".classcue")).not_to_have_count(0)
        expect(p.locator(".classcue").first.get_by_role("button").first).to_be_enabled()
        expect(p.locator("body")).not_to_contain_text("未勾选的错误句。")
        hit("从标记开始")
        until("document.querySelector('audio').currentTime>6")
        assert not net, net
        checkpoint(
            "offline recorded audio to speech, partial correction and playback retained with no POST"
        )
