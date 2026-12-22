"""Prepare synthetic media using tools/test-voice-notice.ps1 first."""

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
        stream.writeframes((fixtures / "schedule-speaker.pcm").read_bytes())
    with scenario("voice_notice", audio=source) as app:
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
        slot = p.locator(".day-slot")

        def accept(date, clock, count):
            expect(field("日期 1")).to_have_value(date)
            expect(field("时刻 1")).to_have_value(clock)
            expect(app.btn("保存勾选的 0 项")).to_be_disabled()
            p.get_by_label("已核对第 1 项").check()
            hit("保存勾选的 1 项")
            expect(slot).to_have_count(count)

        goto("agenda/notice")
        field("所属课程或项目").fill("课堂观察")
        field("通知原文").fill("2031年4月10日19:30提交观察日志")
        hit("拆开核对")
        accept("2031-04-10", "19:30", 1)
        goto("record")
        p.get_by_label("我已取得本次录音许可").check()
        hit("开始录课")
        see("刚刚没听懂")
        field("用自己的话标记").fill("汇报时间")
        p.wait_for_timeout(12600)
        hit("刚刚没听懂")
        hit("暂停")
        p.wait_for_timeout(230)
        hit("继续录制")
        p.wait_for_timeout(1800)
        hit("结束录课")
        hit("结束录音")
        hit("保存到资料库")
        see("汇报时间")
        hit("本机转写标记前后")
        expect(p.get_by_text("逐句回听，核对后勾选")).to_be_visible(timeout=65000)
        lines = p.get_by_role("textbox", name="校对第").all()
        sample = [el.input_value() for el in lines]
        print("synthetic speech", sample)
        assert lines and any(sample)
        target = "2031年4月14日下午3点展示观察日志"
        number = next(i for i, text in enumerate(sample) if "展示" in text and "三点" in text)
        lines[number].fill(target)
        for i in range(len(sample)):
            if i != number:
                p.get_by_label(f"保留第 {i+1} 句", exact=True).uncheck()
        hit("追加核过的原文")
        expect(p.locator("blockquote").first).to_contain_text(target)
        p.reload()
        p.get_by_text("逐句回听已核对的原文", exact=False).click()
        hit("用这句排日程")
        see("只从这句已校对的录音提取")
        expect(p.locator("blockquote").first).to_have_text(target)
        field("所属课程或项目").fill("课堂观察")
        hit("拆开核对")
        accept("2031-04-14", "15:00", 2)
        hit("拆通知")
        field("通知原文").fill("提交观察日志提前至2031年4月8日，展示时间不变。")
        hit("拆开核对")
        see("保持原安排")
        accept("2031-04-08", "19:30", 2)
        p.reload()
        expect(slot.nth(1)).to_contain_text("04-14")
        expect(slot.nth(1)).to_contain_text("15:00")
        slot.first.click()
        see("通知依据 · 2")
        see("2031-04-10")
        hit("日程")
        slot.nth(1).click()
        see("通知依据 · 1")
        app.shot("speech")
        p.locator(".term-quote button").first.click()
        p.get_by_text("逐句回听已核对的原文", exact=False).click()
        expect(p.locator(".classcue")).to_have_count(1)
        expect(p.locator(".classcue")).to_contain_text(target)
        p.locator(".classcue button").first.click()
        until("document.querySelector('audio').currentTime > 0.1")
        assert not net, net
        checkpoint(
            "offline speech and separate text notice, single-deadline change keeps original time and other task, both sources reopen"
        )
