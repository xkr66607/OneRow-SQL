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
        viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True, permissions=["microphone"]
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
    field("对照译文").fill("Our library has changed.")
    hit("保存校对")
    wait()
    p.reload(wait_until="networkidle")
    see("第一章 图书馆的变化")
    p.locator("video").first.evaluate("v=>v.muted=true")
    screen()
    checkpoint(
        "optional speech pack, AAC decoded and Chinese speech transcribed on device while offline, corrections retained"
    )
    field("查找字幕").fill("changed")
    see("Our library has changed.")
    hit("录两版跟读")
    see("回到原声")
    expect(field("本次条件")).to_have_value("原速 · 同一句")
    for review in ("第一遍把音连在一起", "第二遍我试着停了半拍"):
        hit("录下这次尝试")
        hit("我已获准，开始录音")
        see("结束录音")
        p.wait_for_timeout(1500)
        hit("结束录音")
        hit("保留这条录音")
        expect(p.get_by_role("dialog")).to_have_count(0)
        field("本次自评").fill(review)
        hit("保存这次尝试")
        expect(field("本次自评")).to_have_value("")
    see("已记录 2 次")
    hit("标记较晚录音这段有噪声")
    see("当前片段含噪声标记，不可评")
    hit("回到原声")
    see("继续两版跟读")
    hit("延后 0.5 秒")
    see("跟读待更新")
    p.once("dialog",lambda d:d.accept())
    hit("核对后继续跟读")
    see("已记录 2 次")
    see("当前片段含噪声标记，不可评")
    field("片段长度").press("Home")
    hit("慢练 0.75×")
    hit("回放较早录音")
    see("慢练不计原速结果")
    hit("只练这 1 秒")
    for whole, summary in ((False, "局部停顿重录"), (True, "按原条件重新表达")):
        if whole:
            hit("回整段脱稿完成")
            expect(field("本次条件")).to_have_value("原速 · 同一句")
        hit("脱稿录整段" if whole else "重录这一段")
        hit("我已获准，开始录音")
        if whole:
            see("结束录音")
            p.wait_for_timeout(1500)
            hit("结束录音")
        hit("保留这条录音")
        expect(p.get_by_role("dialog")).to_have_count(0)
        field("本次自评").fill(summary)
        hit("保存这次尝试")
        expect(field("本次自评")).to_have_value("")
    see("已记录 4 次")
    expect(app.btn("原速 1×")).to_have_attribute("aria-pressed", "true")
    hit("回到原声")
    see("继续两版跟读")
    screen()
    checkpoint("bilingual correction, noise refusal, one second slow drill and whole retake, same project")
    with p.expect_download() as repeat:
        hit("导出字幕")
    captured = repeat.value.path().read_text(encoding="utf-8")

    def import_track(raw):
        field("选择 SRT 或 VTT").set_input_files(
            {"name": "checked.vtt", "mimeType": "text/vtt", "buffer": raw.encode()}
        )

    import_track(captured)
    see("跟读保留 1 处")
    hit("放弃草稿")
    see("继续两版跟读")
    import_track(captured)
    see("跟读保留 1 处")
    hit("确认使用字幕")
    wait()
    p.reload(wait_until="networkidle")
    see("Our library has changed.")
    hit("继续两版跟读")
    see("已记录 4 次")
    project_url = p.url
    hit("回到原声")
    import_track(captured.replace("图书馆的变化", "图书馆的扩建"))
    see("待回听核对 1 处")
    hit("确认使用字幕")
    wait()
    see("跟读原句有变化")
    expect(app.btn("继续两版跟读")).to_have_count(0)
    app.btn("校对").first.click()
    field("校对字幕").fill("第一章 图书馆的扩建")
    field("对照译文").fill("Our library has expanded.")
    hit("保存校对")
    see("跟读待更新")
    p.once("dialog", lambda d: d.accept())
    hit("核对后继续跟读")
    see("已记录 4 次")
    assert p.url == project_url, (p.url, project_url)
    hit("回到原声")
    see("第一章 图书馆的扩建")
    checkpoint("Discard, reimport same bilingual track, retain recordings, edit source and explicitly realign same project")
    goto("films")
    field("检索视频和笔记").fill("library has expanded")
    expect(p.locator(".film-hits button")).to_have_count(1)
    expect(p.locator(".film-hits button")).to_contain_text("已校对字幕")
    p.locator(".film-hits button").click()
    until("document.querySelector('video')?.readyState>=1")
    see("第一章 图书馆的扩建")
    goto("portfolio")
    hit("补录成果")
    field("成果名称").fill("我录的口语练习")
    field("能力").fill("口语表达")
    field("学期").fill("上学期")
    field("参与方式").select_option("有提示")
    field("我做了什么").fill("录两版，排除噪声后重听，并重录整句。")
    project = field("关联本机记录").locator("option").filter(has_text="项目 ·")
    expect(project).to_have_count(1)
    field("关联本机记录").select_option(project.get_attribute("value"))
    hit("保存成果")
    see("本机有记录")
    field("选入").check()
    hit("预览所选 1 条")
    p.get_by_label("简历节选", exact=False).uncheck()
    with p.expect_download() as dl:
        hit("下载个人档案")
    raw = dl.value.path().read_text("utf-8")
    assert "我录的口语练习" in raw and "有提示" in raw
    for hidden in ('"ref"', '"media"', "morning.mp4", "library", "图书馆", "原速", "局部停顿重录", "按原条件重新表达"):
        assert hidden not in raw, hidden
    hit("关闭")
    checkpoint("growth portfolio links four attempts, exports only personal statement without original media, transcript, refs or private notes")
    p.goto(first)
    see("继续两版跟读")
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
    hit("回听这段")
    until("!document.querySelector('video').paused")
    see("片段插题 ·")
    expect(field("片段作答")).to_have_value("")
    p.keyboard.press("Escape")
    wait()
    checkpoint("A second explicit replay pauses on the same question without reusing the last answer")
    goto("films")
    field("检索视频和笔记").fill("重复计数")
    match = p.locator(".film-hits button")
    expect(match).to_contain_text("片段笔记")
    expect(match).to_contain_text("00:00:07.200")
    match.click()
    until("Math.abs(document.querySelector('video')?.currentTime-7.2)<0.2")
    assert p.evaluate("document.querySelector('video').paused")
    checkpoint(
        "Catalogue query seeks directly to a translated cue or a bookmarked second without autoplay"
    )
    hit("标疑与插题")
    see("两组人是否重复计数？")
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
