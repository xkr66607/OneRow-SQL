"""Test in-place updates on a private origin without touching the user's browser or deployed app."""

import argparse
import mimetypes
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit
from zipfile import ZipFile

from playwright.sync_api import expect, sync_playwright
from web_harness import BrowserCase, checkpoint

parser = argparse.ArgumentParser()
parser.add_argument("--channel", default="chrome")
parser.add_argument("--beta5-course", action="store_true", help="Create a real Beta 5 answer through the prior UI, then verify it offline")
parser.add_argument(
    "--prior", type=Path, help="Optional trusted previous Shiwen static ZIP"
)
parser.add_argument("--dist", type=Path, default=Path(__file__).resolve().parents[1] / "dist")
opt = parser.parse_args()
if opt.beta5_course and not opt.prior:
    parser.error("--beta5-course requires the published Beta 5 ZIP as --prior")
dist = opt.dist.resolve()
if not (dist / "index.html").is_file() or not (dist / "sw.js").is_file():
    parser.error("--dist must be a built Shiwen static directory")
current = {
    p.relative_to(dist).as_posix(): p.read_bytes()
    for p in dist.rglob("*")
    if p.is_file() and not p.is_symlink()
}
assert b"reusePack" in current["sw.js"], "Build the current web client first"
if opt.prior:
    with ZipFile(opt.prior) as z:
        prior = {
            n: z.read(n)
            for n in z.namelist()
            if n in current or n.startswith("assets/")
        }
    assert prior["sw.js"] != current["sw.js"]
else:
    # Use a distinct worker generation even when an older build isn't available.
    prior = current.copy()
    prior["sw.js"] = current["sw.js"].replace(
        b"const id = prefix + ", b"const id = prefix + 'old-' + "
    )
    assert prior["sw.js"] != current["sw.js"]

active = prior
base = "/OneRow-SQL/"
requests = []
types = {
    ".js": "text/javascript",
    ".mjs": "text/javascript",
    ".wasm": "application/wasm",
}


class Files(BaseHTTPRequestHandler):
    def do_GET(self):
        path = urlsplit(self.path).path
        name = path[len(base) :] or "index.html"
        if not path.startswith(base) or name not in active:
            self.send_error(404)
            return
        data = active[name]
        requests.append(name)
        self.send_response(200)
        mime = types.get(Path(name).suffix) or mimetypes.guess_type(name)[0]
        self.send_header("Content-Type", mime or "application/octet-stream")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):
        pass


def original_answer(app):
    app.goto("semester/calculus~12.3")
    app.field("本节批注").fill("包含与恰好等于")
    app.hit("收藏")
    app.see("已收藏")
    app.page.get_by_text("分步练、换情境与章节挑战", exact=True).click()
    app.page.get_by_role("button").filter(has_text="随堂训练").first.click()
    app.see("选择包含全部收敛点的区间")
    app.page.locator(".sw-options button").filter(
        has=app.page.get_by_text("[−1,1]", exact=True)
    ).click()
    app.hit("提交再看解析")
    app.see("客观题 0 / 1 分")
    app.see("选择有误")
    app.page.locator("summary").filter(has_text="上次有疑点").click()
    app.field("调整日期").fill("2030-01-07")
    app.hit("按新日期复习")
    app.see("下次 2030-01-07")
    app.hit("暂停这项复习")
    app.see("已暂停复习")
    return app.page.url


def retained_answer(app, sheet_url):
    app.page.goto(sheet_url, wait_until="networkidle")
    app.see("旧题有歧义 · 暂不计分")
    app.see("选择包含全部收敛点的区间")
    app.see("已暂停复习")
    app.page.locator("summary").filter(has_text="已暂停复习").click()
    expect(app.field("调整日期")).to_have_value("2030-01-07")
    app.page.get_by_text("查看当时的反馈与参考", exact=True).click()
    app.see("右端是调和级数，需要去掉 1。")
    app.hit("用修订题重答")
    app.see("以下哪个区间恰好是")
    app.page.locator(".sw-options button").filter(
        has=app.page.get_by_text("[−1,1)", exact=True)
    ).click()
    app.hit("提交再看解析")
    app.see("客观题 1 / 1 分")
    assert app.page.url != sheet_url
    app.goto("workbook/calculus")
    app.see("已交卷 2")
    app.see("错题回看 0")
    app.hit("批注与收藏 1")
    app.see("包含与恰好等于")
    app.page.goto(sheet_url, wait_until="networkidle")
    app.see("旧题有歧义 · 暂不计分")
    checkpoint("Real prior UI: old answer neutralised, paused date and bookmark intact, new retry stored offline")


def upgrade(browser, damaged):
    global active
    active = prior
    ctx = browser.new_context()
    app = BrowserCase(browser, address, None)
    app.page = app.newtab(ctx)
    app.goto("settings")
    app.page.evaluate("navigator.serviceWorker.ready.then(r=>r.scope)")
    app.hit("准备离线包")
    complete = "当前版本的页面、OCR 和 PDF 资源"
    expect(app.page.get_by_text(complete, exact=False)).to_be_visible(timeout=70000)
    app.goto()
    question = "课程更新后还能看到这条疑问吗？"
    app.field("随手记下疑问").fill(question)
    app.hit("保存疑问")
    app.see("疑问详情")
    url = app.page.url
    course_url = original_answer(app) if opt.beta5_course and not damaged else None
    app.goto("settings")
    old = app.page.evaluate("caches.keys().then(x=>x.find(k=>k.startsWith('shiwen:')))")
    assert old
    if damaged:
        # This is a real basic response under the wrong cache key, not a synthetic opaque entry.
        app.page.evaluate(
            """async key => {
            const cache = await caches.open(key)
            const other = await cache.match('./index.html')
            if (other?.type !== 'basic') throw Error('missing origin response')
            await cache.put('./pack/ocr.worker.js',other)
        }""",
            old,
        )
    before = len(requests)
    active = current
    app.page.evaluate("""async () => {
        const reg = await navigator.serviceWorker.ready
        await reg.update()
        const until = Date.now() + 60000
        while (!reg.waiting || reg.waiting.state !== 'installed') {
            if (Date.now() > until) throw Error('New service worker did not finish installing')
            await new Promise(r => setTimeout(r,100))
        }
    }""")
    if not opt.prior:
        app.see("已有新版")
    assert not [
        n
        for n in requests[before:]
        if n.startswith("pack/")
        and n
        not in (
            "pack/flight.png",
            "pack/display.ttf",
            "pack/version.txt",
            "pack/NOTICE.txt",
        )
    ]
    assert old in app.page.evaluate("caches.keys()")
    app.page.close()
    # A page outside the worker's scope can wait for activation without keeping the old tab alive.
    observer = ctx.new_page()
    observer.route(
        "**/observe",
        lambda route: route.fulfill(content_type="text/html", body="Ready"),
    )
    observer.goto(address.removesuffix(base) + "/observe")
    observer.evaluate(
        """async ([old,scope]) => {
        const until = Date.now() + 30000
        while (Date.now() < until) {
            const reg = await navigator.serviceWorker.getRegistration(scope)
            if (reg?.active?.state === 'activated' && !reg.waiting &&
                !(await caches.keys()).includes(old)) return
            await new Promise(r => setTimeout(r,100))
        }
        throw Error('Old worker still controls the app after the last tab closed')
    }""",
        [old, address],
    )
    ctx.set_offline(True)
    app.page = app.newtab(ctx)
    app.page.goto(url, wait_until="networkidle")
    app.see(question)
    app.see("离线使用中")
    assert old not in app.page.evaluate("caches.keys()")
    if course_url:
        retained_answer(app, course_url)
    app.goto("settings")
    app.see("离线资源")
    assert (
        app.page.evaluate("fetch('./pack/version.txt').then(r=>r.text())")
        == current["pack/version.txt"].decode()
    )
    core_pack = {
        "pack/flight.png",
        "pack/display.ttf",
        "pack/version.txt",
        "pack/NOTICE.txt",
    }
    assert (
        app.page.evaluate("fetch('./pack/NOTICE.txt').then(r=>r.text())")
        == current["pack/NOTICE.txt"].decode()
    )
    optional = {
        name for name in current if name.startswith("pack/") and name not in core_pack
    }
    needed = {name for name in optional if prior.get(name) != current[name]}
    if damaged:
        needed.add("pack/ocr.worker.js")
    cached = app.page.evaluate(
        """async scope => {
        const key=(await caches.keys()).find(k=>k.startsWith('shiwen:'))
        const paths=(await (await caches.open(key)).keys()).map(v=>v.url.slice(scope.length))
        return paths.filter(v=>v.startsWith('pack/'))
    }""",
        address,
    )
    assert optional - set(cached) == needed, (
        sorted(optional - set(cached)),
        sorted(needed),
    )
    if needed:
        app.see("建议在有网络时下载")
        # Earlier packages can have a different optional OCR manifest.
        speech = {
            "local-speech.js",
            "vosk.js",
            "voice.sha256",
            "mediabunny-MPL-2.0.txt",
        }
        reading_ready = all(
            v.split("/")[-1] in speech
            or v.startswith("pack/zh-")
            and v.endswith(".bin")
            for v in needed
        )
        if reading_ready:
            app.see("识字与阅读已就绪")
        else:
            expect(app.page.get_by_text("识字与阅读已就绪", exact=False)).to_have_count(
                0
            )
            expect(app.btn("只准备识字与阅读")).to_be_visible()
        ctx.set_offline(False)
        start = len(requests)
        app.hit("准备离线包")
        expect(app.page.get_by_text(complete, exact=False)).to_be_visible(timeout=70000)
        fetched = [n for n in requests[start:] if n in optional]
        assert sorted(fetched) == sorted(needed), (sorted(fetched), sorted(needed))
        checkpoint(
            f"cache reused {len(optional) - len(needed)} verified extras, only {len(needed)} new or damaged assets fetched on request"
        )
    else:
        app.see(complete)
        checkpoint(
            "existing learner record and full offline pack survived update with no extra downloads"
        )
    assert not app.errors, app.errors
    ctx.close()


expect.set_options(timeout=13000)
with ThreadingHTTPServer(("127.0.0.1", 0), Files) as server:
    address = f"http://127.0.0.1:{server.server_port}{base}"
    threading.Thread(target=server.serve_forever, daemon=True).start()
    try:
        with sync_playwright() as pw:
            browser = pw.chromium.launch(channel=opt.channel)
            upgrade(browser, False)
            upgrade(browser, True)
            browser.close()
    finally:
        server.shutdown()
