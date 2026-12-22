"""Shared Playwright harness with new, isolated browser profiles and synthetic inputs."""

import argparse
from contextlib import contextmanager
from datetime import datetime
from pathlib import Path
from urllib.parse import urlsplit

from playwright.sync_api import expect, sync_playwright


class BrowserCase:
    def __init__(self, browser, base, out):
        self.browser = browser
        self.base = base
        self.out = out
        self.errors = []

    record = False

    def study_context(self, **options):
        # Only fresh, synthetic, account-free scenarios may opt into recording.
        if self.record:
            options.update(record_video_dir=self.out / "screen", record_video_size=options["viewport"])
        return self.browser.new_context(**options)

    def newtab(self, ctx):
        p = ctx.new_page()
        if self.record and p.video:
            print("VIDEO", p.video.path().name, flush=True)
        p.on("pageerror", lambda e: self.errors.append(str(e)[:220]))
        p.on(
            "console",
            lambda msg: (
                print("CONSOLE", msg.text[:220], flush=True)
                if msg.type == "error"
                else None
            ),
        )
        p.on(
            "response",
            lambda r: (
                print("HTTP", r.status, r.url[:135], flush=True)
                if r.status >= 400
                else None
            ),
        )
        p.set_default_timeout(12000)
        return p

    def shot(self, name):
        target = self.out / (name + ".png")
        if not target.exists():
            self.page.screenshot(path=target, animations="disabled", full_page=True)

    def btn(self, label):
        return self.page.get_by_role("button", name=label, exact=True)

    def hit(self, label):
        self.btn(label).first.click()

    def field(self, label):
        return self.page.get_by_label(label, exact=True)

    def see(self, label):
        expect(self.page.get_by_text(label, exact=False).first).to_be_visible()

    def ready(self):
        self.page.wait_for_load_state("networkidle")
        self.page.evaluate("document.fonts.ready")

    def wait_offline_ready(self):
        self.page.evaluate("""() => new Promise((resolve, reject) => {
          const sw = navigator.serviceWorker;
          if (sw.controller) return resolve();
          const ready = () => {
            if (!sw.controller) return;
            clearTimeout(timer);
            sw.removeEventListener("controllerchange", ready);
            resolve();
          };
          const timer = setTimeout(() => {
            sw.removeEventListener("controllerchange", ready);
            reject(new Error("No controlling service worker after 30 seconds"));
          }, 30000);
          sw.addEventListener("controllerchange", ready);
          ready();
        })""")

    def goto(self, dest="today"):
        self.page.goto(self.base + "#/" + dest, wait_until="networkidle", timeout=60000)
        self.ready()

    def inputfile(self, file):
        self.see("选择相册或文件")
        self.field("选择材料").set_input_files(file)

    def drag(self, x1, y1, x2, y2):
        surface = self.page.locator(".markable")
        surface.scroll_into_view_if_needed()
        box = surface.bounding_box()

        def move(x, y):
            self.page.mouse.move(
                box["x"] + x * box["width"], box["y"] + y * box["height"], steps=12
            )

        move(x1, y1)
        self.page.mouse.down()
        move(x2, y2)
        self.page.mouse.up()


def checkpoint(label):
    print("PASS", label, flush=True)


def board_camera(pw, channel, out):
    """A local, self-authored board for the silent screen demo. No real camera."""
    import subprocess

    frame = out / "board.png"
    camera = out / "board.y4m"
    with pw.chromium.launch(channel=channel, headless=True) as renderer:
        sheet = renderer.new_page(viewport={"width": 640, "height": 480})
        sheet.set_content("""<!doctype html><meta charset="utf-8">
        <style>
          body { margin:0; background:#113f3b; color:#fffce3; font:26px "Microsoft YaHei",sans-serif }
          article { padding:24px 34px; background:repeating-linear-gradient(transparent 0 45px,#fff1 45px 46px) }
          header,footer { display:flex; justify-content:space-between; align-items:center; color:#bce8cd }
          small { font-size:19px; border:1px solid #bce8cd; padding:3px 10px; border-radius:8px }
          h2 { font:italic 41px Georgia,serif; margin:25px 0 14px; letter-spacing:1px }
          section { margin-top:21px; padding-top:13px; border-top:2px solid #abcdbb70 }
          svg { float:right; width:240px; height:190px }
          strong { color:#fdd97b; font-weight:500 }
          footer { clear:both; padding-top:14px; font-size:21px }
        </style><article>
          <header>01　令 t = x² <small>自编板书 · 虚拟相机</small></header>
          <h2>dt = 2x dx　→　<strong>x dx = dt / 2</strong></h2>
          <section>
            <svg viewBox="0 0 240 190" aria-label="直线在横轴两侧的面积">
              <path d="M25 94H115L25 169Z" fill="#86c5df" opacity=".65"/>
              <path d="M115 94H205V19Z" fill="#f6c566" opacity=".8"/>
              <path d="M10 94H225l-7 -5m7 5l-7 5M115 183V7l-5 7m5 -7l5 7" fill="none" stroke="#d1e7d8" stroke-width="2"/>
              <path d="M25 169L205 19" stroke="#fff7e3" stroke-width="4"/>
              <g fill="#fff7e3" font-size="19"><text x="10" y="86">−1</text><text x="201" y="116">1</text>
              <text x="92" y="116">0</text><text x="227" y="100">x</text><text x="130" y="19">y</text></g>
            </svg>
            02　再看直线
            <h2>y = x</h2>
            <strong>定积分和面积相同吗？</strong>
          </section>
          <footer>试一试　只改变积分上限 <span>1　→　2</span></footer>
        </article>""")
        sheet.screenshot(path=frame)
    subprocess.run([
        "ffmpeg", "-loglevel", "error", "-nostdin", "-n", "-loop", "1", "-i", str(frame),
        "-t", "1", "-r", "12", "-pix_fmt", "yuv420p", "-threads", "1", str(camera),
    ], check=True)
    return ["--use-file-for-fake-video-capture=" + str(camera.resolve())]


@contextmanager
def scenario(name, *, audio=None):
    parser = argparse.ArgumentParser()
    parser.add_argument("--url", default="http://127.0.0.1:4173/")
    parser.add_argument(
        "--artifacts",
        type=Path,
        default=Path("work/web-checks")
        / (name + "-" + datetime.now().strftime("%Y%m%d-%H%M%S-%f")),
    )
    parser.add_argument("--channel", default="chrome")
    parser.add_argument("--record", action="store_true", help="Record supported synthetic exercises on loopback")
    opts = parser.parse_args()
    if opts.record:
        origin = urlsplit(opts.url)
        permitted = {"semesters", "class-video", "project_course", "practice-record", "research", "pictures"}
        if (name not in permitted or origin.scheme != "http" or origin.hostname != "127.0.0.1"
                or origin.username is not None or origin.password is not None
                or origin.path not in ("", "/") or origin.query or origin.fragment):
            parser.error("Recording requires an isolated local synthetic exercise.")
    out = opts.artifacts
    if out.exists() and any(out.iterdir()):
        parser.error("Please use a new directory for --artifacts")
    out.mkdir(exist_ok=True, parents=True)
    expect.set_options(timeout=11000)
    with sync_playwright() as pw:
        video = board_camera(pw, opts.channel, out) if opts.record and name == "class-video" else []
        browser = pw.chromium.launch(
            channel=opts.channel,
            headless=True,
            slow_mo=375 if opts.record else 0,
            args=["--use-fake-device-for-media-stream"] + video
            + (
                ["--use-file-for-fake-audio-capture=" + str(audio.resolve())]
                if audio
                else []
            ),
        )
        fixture(browser, out)
        case = BrowserCase(browser, opts.url.rstrip("/") + "/", out)
        case.record = opts.record
        try:
            yield case
            assert not case.errors, case.errors
            checkpoint("no page exceptions")
        except Exception:
            print("Errors", case.errors[:4], flush=True)
            if (
                not getattr(case, "redact", False)
                and hasattr(case, "page")
                and not case.page.is_closed()
            ):
                try:
                    print(
                        "Last",
                        case.page.url,
                        case.page.locator("body").inner_text(timeout=2500)[-450:],
                        flush=True,
                    )
                    case.shot("failed")
                except Exception:
                    print("Page unavailable for diagnostic", flush=True)
            raise
        finally:
            if case.record:
                for context in browser.contexts:
                    context.close()
            browser.close()


def fixture(browser, out):
    example = browser.new_page(viewport={"width": 1240, "height": 720})
    sample = """<html lang="zh"><style>
        *{box-sizing:border-box}body{margin:0;background:#fff;color:#173a35;font:42px 'Microsoft YaHei',sans-serif}
        .sheet{width:1240px;height:720px;position:relative;padding:64px 82px;break-after:page}
        h2{font-size:44px;margin:0 0 30px;border-bottom:2px solid #cedecc;padding-bottom:36px}
        p{position:absolute;margin:0;top:254px;color:#111;font-size:50px;line-height:87px}
        .below{top:464px}small{position:absolute;bottom:50px;font-size:24px}
        @page{size:1240px 720px;margin:0}
        </style><div class="sheet"><h2>植物生理学 · 气孔与水分</h2>
        <p>气孔关闭时，叶片水分散失减慢。</p>
        <p class="below">观测点 915 位于另一片样地。</p><small>自编练习材料 · 仅用于定位与识别验证</small></div></html>"""
    example.set_content(sample)
    example.screenshot(path=out / "leaf.png")
    section = sample[sample.index("<div") : sample.index("</html>")]
    example.set_content(
        sample.replace(
            section,
            section.replace("植物生理学 · 气孔与水分", "植物实验课 · 实验方法").replace(
                "气孔关闭时，叶片水分散失减慢。", "第一页只介绍实验装置。"
            )
            + section,
        )
    )
    example.pdf(
        path=out / "lecture.pdf", prefer_css_page_size=True, print_background=True
    )
    example.close()
