"""Compare identical first-viewport tasks. No accounts, timings or student data."""

import argparse
import json
import mimetypes
from pathlib import Path
from urllib.parse import urlsplit
from zipfile import ZipFile

from playwright.sync_api import expect, sync_playwright

parser = argparse.ArgumentParser()
parser.add_argument("--channel", default="chrome")
parser.add_argument(
    "--prior", type=Path, help="Trusted previous release ZIP for comparison"
)
parser.add_argument("--dist", type=Path, default=Path(__file__).resolve().parents[1] / "dist")
opt = parser.parse_args()
dist = opt.dist.resolve()
assert (dist / 'sw.js').is_file()
sizes = [(320, 640), (360, 740), (390, 844), (430, 932), (768, 1024), (1440, 900)]
base = "http://127.0.0.1:4189/"
fixtures = {
    str(f.relative_to(dist).as_posix()): f.read_bytes()
    for f in dist.rglob("*")
    if f.is_file() and not f.is_symlink()
}
past = {}
if opt.prior:
    with ZipFile(opt.prior) as z:
        past = {
            n: z.read(n)
            for n in z.namelist()
            if n in fixtures or n.startswith("assets/")
        }


def test(browser, layout, sources):
    def reply(route):
        assert route.request.method == "GET" and route.request.url.startswith(base)
        filename = urlsplit(route.request.url).path.lstrip("/") or "index.html"
        data = sources.get(filename)
        mime = (
            {".js": "text/javascript", ".css": "text/css"}.get(Path(filename).suffix)
            or mimetypes.guess_type(filename)[0]
            or "application/octet-stream"
        )
        route.fulfill(status=200 if data else 404, body=data or b"", content_type=mime)

    results = []
    current_actions = []
    for w, h in sizes:
        context = browser.new_context(
            viewport={"width": w, "height": h}, has_touch=True, service_workers="block"
        )
        context.route("**/*", reply)
        page = context.new_page()
        page.set_default_timeout(6000)
        page.goto(base + "#/today")

        def button(name, current=page):
            return current.get_by_role("button", name=name, exact=True).first

        quick = page.get_by_label("随手记下疑问", exact=True)
        expect(quick).to_be_attached()
        if layout == "tasks":
            page.locator(".sw1-more > summary").click()
            button("其他待办 · 切换为任务优先").click()
            expect(button("其他待办 · 切换为课程优先")).to_be_visible()
            page.reload()
            page.locator(".sw1-more > summary").click()
            expect(button("其他待办 · 切换为课程优先")).to_be_visible()
            page.locator(".sw1-more > summary").click()
        page.evaluate("document.fonts.ready")
        page.evaluate("window.scrollTo({top:0,behavior:'instant'})")
        page.evaluate("""() => new Promise((resolve, reject) => {
          const end = performance.now() + 5000;
          function frame() {
            if (scrollY === 0) resolve();
            else if (performance.now() > end) reject(new Error('scroll did not settle'));
            else requestAnimationFrame(frame);
          }
          frame();
        })""")

        def visible(target):
            if not target.count():
                return False
            return target.evaluate("""e=>{
              const r=e.getBoundingClientRect()
              if(!r.height||r.x<0||r.top<0||r.bottom>innerHeight||r.right>innerWidth+1)return false
              return [r.y+5,r.bottom-5,r.y+r.height/2].every(y=>e.contains(document.elementFromPoint(r.left+r.width/2,y)))
            }""")

        start = button("开始这一课")
        row = [
            int(visible(x))
            for x in (button("找课程学" if layout == "previous" else "直接找课"),
                      button("用我的资料提问" if layout == "previous" else "拍题或导入"),
                      button("录课堂并标记疑问" if layout == "previous" else "录课堂"),
                      button("考前练习"), quick, start)
        ]
        results.append(row)
        if layout != "previous":
            current_actions.append([int(visible(button(label))) for label in
                ("直接找课", "拍题或导入", "录课堂", "新建任务", "做实验", "星图")])
        if layout != "previous":
            assert page.evaluate("document.documentElement.scrollWidth<=innerWidth+1")
        if layout != "previous":
            page.locator(".sw1-more > summary").click()
            for target in (button("考前练习"), quick, start):
                target.scroll_into_view_if_needed()
                expect(target).to_be_visible()
            start.tap()
            expect(page.get_by_text("相交 · 唯一解", exact=False).first).to_be_visible()
            assert page.url.endswith("#/learn/lin1")
            page.goto(base + "#/today")
            page.locator(".sw1-more > summary").click()
        quick.fill("线程为什么还要独立的栈？")
        button("保存疑问").tap()
        button("提示一步").tap()
        expect(
            page.get_by_text("线程为什么还要独立的栈？", exact=False).first
        ).to_be_attached()
        context.close()
    print(layout, json.dumps(results), list(map(sum, zip(*results))), flush=True)
    if layout != "previous":
        # The updated brief puts assessment, free-form notes and full courses on level two.
        # Report the original six controls above as a separate series, never as equivalent scores.
        print("current primary controls", json.dumps(current_actions), flush=True)
        assert all(all(r) for r in current_actions), current_actions


with sync_playwright() as pw:
    browser = pw.chromium.launch(channel=opt.channel, headless=True)
    print(browser.version, "find, capture, record, exam, quick note, short lesson")
    if past:
        test(browser, "previous", past)
    for mode in ["subjects", "tasks"]:
        test(browser, mode, fixtures)
    browser.close()
