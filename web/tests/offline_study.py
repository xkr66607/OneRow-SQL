"""N08. Use synthetic media from tools/test-video.ps1, in a new browser profile."""

import os
import re
import time
from pathlib import Path

from playwright.sync_api import expect
from web_harness import checkpoint, scenario

fixtures = Path(os.environ.get("SHIWEN_MEDIA", "work/clip-fixture"))
clip, subs = fixtures / "morning.mp4", fixtures / "room.srt"
assert clip.is_file() and subs.is_file()

with scenario("offline_study") as app:
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844},
        is_mobile=True,
        has_touch=True,
        accept_downloads=True,
    )
    app.page = p = app.newtab(ctx)
    outgoing = []
    ctx.on(
        "request",
        lambda req: (
            outgoing.append(req.method) if req.method not in ("GET", "HEAD") else None
        ),
    )
    hit, field, goto, see = app.hit, app.field, app.goto, app.see

    def reopen(url):
        global p
        p.close()
        app.page = p = app.newtab(ctx)
        p.goto(url, wait_until="networkidle")
        app.ready()
        assert p.evaluate("!navigator.onLine")

    def wait_for_playback(condition):
        until = time.monotonic() + 14
        while time.monotonic() < until:
            if p.evaluate(condition):
                return
            p.wait_for_timeout(70)
        raise AssertionError(condition)

    def copies():
        # Read only the count, never populate storage or save anything from the test.
        return p.evaluate("""async () => {
          const name = "shiwen-1:" + new URL("./",location.href).pathname;
          if (!(await indexedDB.databases()).some(x => x.name===name)) return -1;
          return new Promise((resolve, reject)=>{
            const r = indexedDB.open(name);
            r.onerror = () => reject(r.error);
            r.onsuccess = () => {
              const db = r.result;
              const n = db.transaction("media","readonly").objectStore("media")
                .count(IDBKeyRange.bound("reel/","reel/\\uffff"));
              n.onsuccess = () => resolve(n.result);
              n.onerror = () => reject(n.error);
              db.close();
            };
          });
        }""")

    goto("reader/rprob5")
    app.wait_offline_ready()
    see("合并速率")
    hit("收藏这一章")
    with p.expect_download() as dl:
        hit("下载讲义与解析 TXT")
    assert "合并速率" in dl.value.path().read_text(encoding="utf-8-sig")
    chapter = p.url

    goto("films")
    p.get_by_label("在这个浏览器保留媒体副本").check()
    field("选择网课或作品文件").set_input_files(clip)
    see("本机转写")
    field("选择 SRT 或 VTT").set_input_files(subs)
    hit("确认使用字幕")
    see("精听 · 5 句")
    see("已存本机")
    assert copies() == 1
    lesson = p.url

    goto("resources")
    field("搜索公共资料").fill("概率论")
    hit("期中模拟")
    panel = p.locator(".range-picker").filter(has_text="概率论与数理统计")
    panel.get_by_role("button", name="分层、合并与辛普森悖论", exact=True).click()
    expect(panel).to_contain_text("5 章 · 5 题")
    hit("开始概率论与数理统计期中模拟")
    see("答题进度")
    paper = p.url
    ctx.set_offline(True)
    reopen(chapter)
    note = "图书馆两组数据先确认是否重复计数，再找共同的时间单位。"
    field("本章笔记").fill(note)
    p.locator(".paragraph").nth(1).click()
    see("已存本机")
    expect(app.btn("交卷后再下载本章解析")).to_be_disabled()
    reopen(lesson)
    see("本机转写")
    p.locator("video").first.evaluate("v=>v.muted=true")
    wait_for_playback("document.querySelector('video')?.readyState>=1")
    field("查找字幕").fill("三人")
    hit("循环这一句")
    wait_for_playback(
        "!document.querySelector('video').paused && document.querySelector('video').currentTime>8.2"
    )
    wait_for_playback("document.querySelector('video').currentTime<7.9")
    hit("暂停原片")
    hit("记在这句")
    cue = "先到的五人和后来三人有无重复？"
    field("片段笔记").fill(cue)
    p.locator("summary").filter(has_text="插一道题").click()
    field("片段问题").fill("第一组先到几人？")
    field("本人参考原词").fill("5")
    hit("保存片段标记")
    hit("试答插题 · 0 次")
    field("片段作答").fill("3")
    hit("核对本题")
    see("和原词不同")
    p.keyboard.press("Escape")
    see("试答插题 · 1 次")
    see("已存本机")
    checkpoint(
        "offline reopen, annotated source, stored clip and captions, real playback loop and one wrong cue answer"
    )

    reopen(paper)
    answers = ["40", "3/4", "36", "1", "3.875"]
    for i, reply in enumerate(answers):
        field("本题作答").fill(reply)
        see("已存本机")
        if i == 2:
            reopen(paper)
            expect(field("本题作答")).to_have_value(reply)
        hit("下一题" if i < 4 else "交卷看解析")
    see("数值相符 4")
    see("需重练 1")
    questions = p.locator(".by-question")
    expect(questions).to_have_count(5)
    for i, reply in enumerate(answers):
        row = questions.nth(i)
        expect(row.locator(".submitted")).to_contain_text(reply)
        expect(row.locator("p").last).to_have_text(re.compile(r"\S{4,}"))
    expect(questions.last).to_contain_text("把 50 人次除以 10 分钟")
    questions.last.get_by_role("button", name="返回本章依据").click()
    see("合并速率")
    assert p.url == chapter
    expect(field("本章笔记")).to_have_value(note)
    checkpoint(
        "five explanations, interrupted paper restored, four correct, wrong answer 3.875 led to the annotated rate chapter"
    )

    reopen(lesson)
    p.locator(".screen-minor summary").click()
    p.once("dialog", lambda d: d.dismiss())
    hit("移除媒体副本")
    assert copies() == 1
    p.once("dialog", lambda d: d.accept())
    hit("移除媒体副本")
    see("仅本次打开")
    see("已存本机")
    assert copies() == 0
    reopen(lesson)
    see("重新关联原片")
    see("精听 · 5 句")
    hit("标疑与插题")
    see(cue)
    see("试答插题 · 1 次")
    p.locator(".take-log summary").click()
    see("3 · 与原词不同")
    app.shot("notes-after-removal")
    reopen(paper)
    expect(p.locator(".by-question")).to_have_count(5)
    see("数值相符 4")
    see("需重练 1")
    see("我的作答　3.875")
    reopen(chapter)
    expect(field("本章笔记")).to_have_value(note)
    expect(p.locator(".paragraph").nth(1)).to_have_attribute("aria-pressed", "true")
    assert not outgoing, outgoing
    checkpoint(
        "cancel kept the media, confirmed removal deleted the one stored copy only. Quiz, five answers, timed notes and source retained after tab replacement, zero uploads"
    )
