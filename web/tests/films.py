"""Prepare synthetic media using tools/test-video.ps1 first."""

import os
from pathlib import Path
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

fixtures = Path(os.environ.get("SHIWEN_MEDIA", "work/clip-fixture"))
A, B, subs = [fixtures / name for name in ["morning.mp4", "evening.mp4", "room.srt"]]
assert all(x.is_file() for x in (A, B, subs))
with scenario("films") as app:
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
    expect(p.get_by_text("当前版本的页面", exact=False)).to_be_visible(timeout=70000)
    ctx.set_offline(True)

    def start(file, cache=True):
        goto("films")
        if cache:
            p.get_by_label("在这个浏览器保留媒体副本").check()
        field("选择网课或作品文件").set_input_files(file)
        see("本机转写")
        until("document.querySelector('video')?.readyState>=1")
        p.locator("video").first.evaluate("v=>v.muted=true")
        return p.url

    def screen():
        assert p.evaluate("document.documentElement.scrollWidth<=innerWidth+1")

    def wait():
        see("已存本机")

    first = start(A)
    hit("本机转写")
    expect(p.get_by_text("确认使用字幕")).to_be_visible(timeout=120000)
    hit("确认使用字幕")
    see("含待校对转写")
    see("图书馆")
    print(
        "Automatic captions", p.locator(".cue-phrase").all_inner_texts()[:8], flush=True
    )
    app.btn("校对").first.click()
    field("校对字幕").fill("第一章 图书馆的变化")
    hit("保存校对")
    wait()
    p.reload(wait_until="networkidle")
    see("第一章 图书馆的变化")
    p.locator("video").first.evaluate("v=>v.muted=true")
    screen()
    checkpoint(
        "optional speech pack, AAC decoded and Chinese speech transcribed on device while offline, corrections retained"
    )
    field("选择 SRT 或 VTT").set_input_files(subs)
    hit("确认使用字幕")
    see("精听 · 5 句")
    hit("延后 0.5 秒")
    see("偏移 0.5s")
    with p.expect_download() as out:
        hit("导出字幕")
    assert "00:00:07.700 -->" in out.value.path().read_text(encoding="utf-8")
    hit("提前 0.5 秒")
    field("查找字幕").fill("三人")
    hit("循环这一句")
    until(
        "!document.querySelector('video').paused && document.querySelector('video').currentTime>8"
    )
    until("document.querySelector('video').currentTime<7.9")
    hit("暂停原片")
    wait()
    hit("章节清单")
    field("重看范围").select_option("例题")
    see("已选 1 段")
    field("清单名称").fill("周末例题")
    hit("保存清单")
    wait()
    hit("播放所选")
    until("!document.querySelector('video').paused")
    until(
        "document.querySelector('video').paused && Math.abs(document.querySelector('video').currentTime-12.5)<0.18",
        timeout=12000,
    )
    checkpoint(
        "cue loop restarted and single example ended at next chapter boundary 12.5s"
    )
    hit("精听")
    field("查找字幕").fill("五人")
    hit("记在这句")
    field("片段笔记").fill("两组人是否重复计数？")
    p.locator("summary").filter(has_text="插一道题").click()
    field("片段问题").fill("先到几个人？")
    field("本人参考原词").fill("5")
    hit("保存片段标记")
    wait()
    hit("试答插题 · 0 次")
    field("片段作答").fill("3")
    hit("核对本题")
    see("和原词不同")
    hit("回听这段")
    until("!document.querySelector('video').paused")
    see("片段插题 ·")
    field("片段作答").fill("５")
    hit("核对本题")
    expect(
        p.get_by_role("dialog").get_by_text("与原词相符", exact=True)
    ).to_be_visible()
    p.keyboard.press("Escape")
    wait()
    hit("转成个人疑问")
    p.get_by_role("button", name="返回网课片段", exact=False).first.click()
    see("本机转写")
    until("Math.abs(document.querySelector('video')?.currentTime-7.2)<0.2")
    screen()
    checkpoint(
        "student quiz, wrong answer, replay, automatic pause, corrected attempt and precise link to independent question"
    )
    second = start(B, False)
    p.reload(wait_until="networkidle")
    see("重新关联原片")
    field("重新选择原片").set_input_files(A)
    see("旧时间点没有变化")
    field("重新选择原片").set_input_files(B)
    see("本机转写")
    p.locator("video").first.evaluate("v=>v.muted=true")
    hit("对照作品")
    see("同时循环两段")
    field("本次对照内容").fill("讲两个集合的同一处例子")
    field("录制条件").fill("同一讲稿，第二次改变语速")
    field("本人观察").fill("第二次结尾吞音")
    field("下一次只练").fill("继续练最后半句")
    hit("同时循环两段")
    until("[...document.querySelectorAll('video')].filter(x=>!x.paused).length===2")
    hit("停止对照")
    hit("保存本次对照")
    see("回看两次练习")
    wait()
    p.reload(wait_until="networkidle")
    hit("对照作品")
    hit("回看两次练习")
    expect(field("本人观察")).to_have_value("第二次结尾吞音")
    screen()
    with p.expect_download() as out:
        hit("导出笔记")
    report = out.value.path().read_text("utf-8")
    assert "第二次结尾吞音" in report and "本人练习" in report
    assert first != second and not net, net
    checkpoint(
        "missing original, wrong re-link refused, simultaneous practice, persisted comparison, plain-text export, zero uploads"
    )
