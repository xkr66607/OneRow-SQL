"""Loop a real local clip three times. Use tools/test-video.ps1 first."""

import os
from pathlib import Path
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

fixtures = Path(os.environ.get("SHIWEN_MEDIA", "work/clip-fixture"))

with scenario("focus_replay") as app:
    ctx = app.browser.new_context(viewport={"width": 320, "height": 720}, is_mobile=True, has_touch=True)
    app.page = p = app.newtab(ctx)
    field, hit, see, goto = app.field, app.hit, app.see, app.goto
    posts = []
    p.on("request", lambda r: posts.append(r.method) if r.method not in ("GET", "HEAD") else None)
    goto("settings")
    app.wait_offline_ready()
    ctx.set_offline(True)
    p.locator(".sw-comfort > summary").click()
    field("网课默认静音").check()
    field("大号文字").check()
    goto("films")
    field("在这个浏览器保留媒体副本").check()
    field("选择网课或作品文件").set_input_files(fixtures / "morning.mp4")
    see("本机转写")
    player = p.get_by_label("当前网课视频")
    expect(player).to_have_js_property("muted", True)
    field("选择 SRT 或 VTT").set_input_files(fixtures / "room.srt")
    hit("确认使用字幕")
    field("查找字幕").fill("三人")
    hit("循环这一句")
    subtitles = p.get_by_role("group", name="当前时间与字幕")
    expect(subtitles).to_contain_text("三人")
    for timecode in [subtitles.locator("b"), p.locator(".cue-phrase b").first]:
        assert timecode.evaluate("el=>el.clientHeight <= parseFloat(getComputedStyle(el).lineHeight)+1")
    expect(app.btn("我在抄笔记")).to_be_visible(timeout=25000)
    hit("暂停原片")
    hit("我在抄笔记")
    see("已说明在抄笔记")
    hit("撤销说明")
    hit("我在抄笔记")
    hit("关闭此类提醒")
    expect(app.btn("关闭此类提醒")).to_have_count(0)
    expect(player).to_have_js_property("muted", True)
    assert p.evaluate("document.documentElement.scrollWidth") <= 321
    app.shot("quiet")
    goto("agenda/focus")
    p.reload()
    reminder = field("反复回看时提供学习建议")
    expect(reminder).not_to_be_checked()
    reminder.check()
    p.reload()
    expect(reminder).to_be_checked()
    goto("history")
    expect(p.locator(".recap .queueitem")).to_have_count(0)
    assert not posts, posts
    checkpoint("muted caption playback, three real loops, correction and undo, persisted opt-out, no answer created")
