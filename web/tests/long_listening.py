"""Optional ten-minute mock-media test after tools/test-listening.ps1. No real microphone."""
from pathlib import Path
import sys
import time

from playwright.sync_api import expect
from web_harness import checkpoint, scenario


short = "--skip-playthrough" in sys.argv
if short:
    sys.argv.remove("--skip-playthrough")

fixture = Path(__file__).resolve().parents[2] / "work" / "listening-fixture"
video, track = fixture / "shuttle.mp4", fixture / "shuttle.vtt"
assert video.is_file() and track.read_text("utf8").count("-->") == 60, "Run tools/test-listening.ps1"

with scenario("long-listening") as app:
    ctx = app.study_context(viewport={"width": 390, "height": 844}, permissions=["microphone"])
    app.page = p = app.newtab(ctx)
    sent = []
    p.on("request", lambda req: sent.append(req.method) if req.method not in {"GET", "HEAD"} else None)
    hit, field, see = app.hit, app.field, app.see
    app.goto()
    app.wait_offline_ready()
    ctx.set_offline(True)
    app.goto("films")
    p.get_by_label("在这个浏览器保留媒体副本").check()
    field("选择网课或作品文件").set_input_files(video)
    player = p.locator("video").first
    expect(player).to_be_visible()

    def wait_video(prop, value, seconds=20):
        until = time.monotonic() + seconds
        while time.monotonic() < until:
            if player.evaluate("(v, key) => v[key]", prop) >= value:
                return
            p.wait_for_timeout(300 if seconds > 60 else 75)
        raise AssertionError((prop, value, player.evaluate("(v, key) => v[key]", prop)))

    wait_video("readyState", 1)
    assert abs(player.evaluate("v => v.duration") - 600) < 0.1
    player.evaluate("v => v.muted = true")
    field("选择 SRT 或 VTT").set_input_files(track)
    hit("确认使用字幕")
    see("精听 · 60 句")
    if not short:
        start = time.monotonic()
        hit("播放原片")
        for minute in range(1, 11):
            wait_video("currentTime", minute * 60 - 0.05, 124)
            assert player.evaluate("v => v.playbackRate") == 1
            print("minute", minute, round(time.monotonic() - start, 2), flush=True)
        expect(player).to_have_js_property("ended", True)
        played = player.evaluate("v => [v.played.length, v.played.start(0), v.played.end(0)]")
        assert played[0] == 1 and played[1] < 0.1 and played[2] >= 599.9, played
        assert time.monotonic() - start >= 599
        checkpoint("600s at 1x with a single uninterrupted played range, offline synthetic input, muted output")

    def find(fragment):
        field("查找字幕").fill(fragment)
        cue = p.locator(".cue-phrase").filter(has_text=fragment).first
        expect(cue).to_be_visible()
        return cue

    def save_marker(note, question, key):
        app.btn("记在这句").first.click()
        field("片段笔记").fill(note)
        p.locator("summary").filter(has_text="插一道题").click()
        field("片段问题").fill(question)
        field("本人参考原词").fill(key)
        hit("保存片段标记")
        row = p.locator(".take-log").filter(has_text=note)
        expect(row).to_contain_text(question)
        row.get_by_role("button", name="试答插题 · 0 次").click()
        field("片段作答").fill(key)
        hit("核对本题")
        expect(p.get_by_role("dialog").get_by_text("与原词相符", exact=True)).to_be_visible()
        p.keyboard.press("Escape")
        expect(row).to_contain_text("试答插题 · 1 次")
        hit("精听")

    def correct(line):
        app.btn("校对").first.click()
        field("校对字幕").fill(line)
        hit("保存校对")
        see("已存本机")

    control = "东门去程"
    changed = "返程末班"
    find("east gate")
    save_marker(control, "Which gate?", "east")
    wrong = "The return shuttle leaves at five."
    right = "The return shuttle leaves at nine."
    find("at five.")
    correct(wrong)
    save_marker(changed, "What time is the return shuttle?", "five")
    find("at five.").click()
    wait_video("currentTime", 580.9)
    hit("暂停原片")
    hit("录两版跟读")
    see("回到原声")
    for i in (1, 2):
        hit("录下这次尝试")
        hit("我已获准，开始录音")
        see("结束录音")
        p.wait_for_timeout(1450)
        hit("结束录音")
        hit("保留这条录音")
        expect(p.get_by_role("dialog")).to_have_count(0)
        field("本次自评").fill("模拟录音，第" + str(i) + "次")
        hit("保存这次尝试")
        see("已记录 " + str(i) + " 次")
    hit("回到原声")
    hit("跟到当前句")
    expect(p.locator(".cue-list > div[aria-current=time]")).to_contain_text("继续两版跟读")
    checkpoint("Two answered excerpt questions, two simulated shadowing attempts at 09:41")

    find("at five.")
    correct(right)
    p.reload(wait_until="networkidle")
    player.evaluate("v => v.muted = true")
    field("查找字幕").fill("at nine.")
    see("跟读待更新")
    hit("标疑与插题")
    notes = p.locator(".take-log")
    expect(notes).to_have_count(2)
    stable, stale = notes.filter(has_text=control), notes.filter(has_text=changed)
    expect(stable).to_contain_text("east gate")
    expect(stable).not_to_contain_text("待核对")
    expect(stale).to_contain_text(wrong)
    expect(stale).to_contain_text("旧摘录和插题待核对")
    for row, answer in [(stable, "east"), (stale, "five")]:
        expect(row).to_contain_text("试答插题 · 1 次")
        row.locator("summary").filter(has_text="历次作答").click()
        expect(row).to_contain_text(answer + " · 与原词相符")
    checkpoint("Reopening marked only the changed cue, retaining both original questions and answers")
    hit("精听")
    field("查找字幕").fill("at nine.")
    p.locator(".cue-list > div").filter(has_text="跟读待更新").locator(".cue-phrase").click()
    wait_video("currentTime", 581.3)
    hit("暂停原片")
    p.once("dialog", lambda d: d.accept())
    hit("核对后继续跟读")
    see("已记录 2 次")
    hit("回到原声")
    hit("跟到当前句")
    expect(p.locator(".cue-list > div[aria-current=time]")).to_contain_text("继续两版跟读")
    assert not sent, sent
    assert not p.evaluate("navigator.onLine")
    checkpoint("Relinking retained the two existing takes. No outbound writes")
