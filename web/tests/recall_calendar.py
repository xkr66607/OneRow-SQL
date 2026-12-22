"""Stay offline and resume two new learning tasks across a real local midnight."""
import argparse
from datetime import date, datetime, timedelta
import json
from pathlib import Path
from urllib.parse import urlparse
from playwright.sync_api import expect, sync_playwright
from web_harness import BrowserCase, checkpoint

parser = argparse.ArgumentParser()
parser.add_argument("operation", choices=["prepare", "resume"])
parser.add_argument("--url", default="http://127.0.0.1:4173/")
parser.add_argument("--channel", choices=["chrome", "msedge"], default="chrome")
parser.add_argument("--run", default="one")
args = parser.parse_args()
assert args.run.isascii() and args.run.isalnum() and len(args.run) <= 32
base = args.url.rstrip("/") + "/"
parsed = urlparse(base)
assert parsed.hostname in ("127.0.0.1", "localhost") and parsed.scheme == "http"
assert not (parsed.username or parsed.password or parsed.query or parsed.fragment)
folder = Path(__file__).resolve().parents[2] / "work" / ("passage-calendar-" + args.channel + "-" + args.run)
assert folder.resolve() == folder
profile = folder / "browser"
marker = folder / "prepared.json"
reading = args.operation == "resume"
today = date.today()
if reading:
    assert profile.resolve() == profile and profile.is_dir()
    prior = json.loads(marker.read_text("utf-8"))
    assert prior["base"] == base
    assert date.fromisoformat(prior["due"]) <= today, "Resume on the following day"
    assert not (folder / "resumed.json").exists()
else:
    folder.mkdir(parents=True, exist_ok=False)

with sync_playwright() as engine:
    ctx = engine.chromium.launch_persistent_context(
        profile,
        channel=args.channel, headless=True, viewport={"width": 390, "height": 844},
        has_touch=True, is_mobile=True,
    )
    app = BrowserCase(ctx.browser, base, folder)
    app.page = p = app.newtab(ctx)
    sent = []
    p.on("request", lambda r: sent.append(r.method) if r.method != "GET" else None)
    hit, field, goto, see = app.hit, app.field, app.goto, app.see
    if reading:
        ctx.set_offline(True)
    goto()
    app.wait_offline_ready()
    ctx.set_offline(True)
    p.reload(wait_until="networkidle")
    assert not p.evaluate("navigator.onLine")

    def answer(word, gap):
        see("看见空缺")
        expect(p.locator("body")).not_to_contain_text(word)
        field("回忆原词").fill(word)
        hit("核对这次回忆")
        see("未用提示 · 原词一致")
        expect(field("这项下次练习")).to_have_value((today + timedelta(days=gap)).isoformat())
        expect(p.locator(".project-heading")).to_contain_text("已存本机")

    if not reading:
        goto("capture")
        field("材料原文").fill("本组到课率是实到人数除以应到人数。补签先另记。")
        field("我的疑问").fill("社团月报如何计算小组指标？")
        hit("保存并继续学习")
        hit("本组到课率")
        answer("本组到课率", 1)
        first = p.url.removeprefix(base + "#/")
        goto("semester/enterprise~6.2")
        hit("单位边际贡献")
        answer("单位边际贡献", 1)
        second = p.url.removeprefix(base + "#/")
        assert first != second and all(x.startswith("project/") for x in (first, second))
        goto("today")
        state = {"base": base, "written": datetime.now().isoformat(), "due": (today + timedelta(days=1)).isoformat(), "first": first, "second": second}
    else:
        goto(prior["second"])
        answer("单位边际贡献", 3)
        see("未用提示写对 2 / 2")
        hit("回本节")
        see("用单位边际贡献评价模式")
        goto("projects")
        goto(prior["first"])
        answer("本组到课率", 3)
        see("未用提示写对 2 / 2")
        goto("review")
        expect(p.get_by_text("到期回忆 · 先独立试试")).to_have_count(0)
        state = {"opened": datetime.now().isoformat(), "due": (today + timedelta(days=3)).isoformat()}
    assert not app.errors and not sent and today == date.today()
    ctx.close()
    out = folder / ("resumed.json" if reading else "prepared.json")
    with out.open("x", encoding="utf-8") as f:
        json.dump(state, f, ensure_ascii=False)
    checkpoint(f"{args.operation} {args.channel} {today} next {state['due']} without time overrides or network writes")
