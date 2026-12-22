# Real browser to a private, temporary local gateway. No external model keys.
import argparse
import os
import secrets
import socket
import subprocess
import time
import urllib.request
from pathlib import Path

from playwright.sync_api import expect, sync_playwright

p = argparse.ArgumentParser()
p.add_argument("--url", default="http://127.0.0.1:4173/")
p.add_argument("--model", default="qwen2.5-coder:14b")
p.add_argument("--artifacts", type=Path, default=Path("work/web-translation"))
p.add_argument("--channel", default="chrome")
opt = p.parse_args()
opt.artifacts.mkdir(parents=True, exist_ok=True)
with socket.socket() as s:
    s.bind(("127.0.0.1", 0))
    port = str(s.getsockname()[1])
host = "http://127.0.0.1:" + port
token = secrets.token_hex(28)
from urllib.parse import urlsplit

url = urlsplit(opt.url)
if url.hostname not in ["127.0.0.1", "localhost"]:
    raise RuntimeError("Run this local model demo on your own preview only.")
env = {
    **os.environ,
    "STUDY_TOKEN": token,
    "STUDY_PROVIDER": "ollama",
    "OLLAMA_MODEL": opt.model,
    "PORT": port,
    "STUDY_WEB_ORIGIN": url.scheme + "://" + url.netloc,
}
gateway = subprocess.Popen(
    ["node", "server/index.mjs"], env=env, stdout=subprocess.DEVNULL
)
try:
    for n in range(50):
        try:
            if urllib.request.urlopen(host + "/healthz", timeout=0.5).status == 200:
                break
        except OSError:
            time.sleep(0.12)
    else:
        raise RuntimeError("gateway unavailable")
    with sync_playwright() as pw:
        b = pw.chromium.launch(channel=opt.channel, headless=True)
        page = b.new_page(viewport={"width": 1300, "height": 920})
        attempts = []
        errors = []
        page.on(
            "request",
            lambda r: (
                attempts.append(r.post_data_json)
                if r.method == "POST" and r.url == host + "/v1/help"
                else None
            ),
        )
        page.on("pageerror", lambda e: errors.append(str(e)[:110]))

        def hit(s):
            page.get_by_role("button", name=s, exact=True).first.click()

        def edit(s, text):
            page.get_by_label(s, exact=True).fill(text)

        def see(s):
            expect(page.get_by_text(s, exact=False).first).to_be_visible()

        page.goto(opt.url + "#/settings", wait_until="networkidle")
        edit("网关地址", host)
        edit("网关口令", token)
        hit("应用到本页")
        see("本页已配置")
        import re

        page.on("dialog", lambda d: d.accept())
        page.goto(opt.url + "#/volumes")
        hit("放入长文")
        edit("书名或论文标题", "数据解释")
        edit("版次或日期", "初稿")
        source = "Increasing the sample size does not remove selection bias."
        edit(
            "长文正文", source + "\nDo not submit this private line with marker T-716."
        )
        hit("存入并阅读")
        expect(page.get_by_role("button", name="翻译这句")).to_be_disabled()
        hit("本书设置")
        page.get_by_role("checkbox", name=re.compile("允许朗读")).check()
        see("已保存权限")
        hit("关闭")
        edit("句旁批注", "不要发送这条笔记 W-821")
        hit("保存本句")
        hit("翻译这句")
        assert not attempts
        with page.expect_response(lambda r: r.url.endswith("/v1/help") and r.request.method == "POST", timeout=95000) as response:
            hit("同意发送这句")
        reply = response.value
        assert reply.status == 200, (reply.status, reply.json().get("error"))
        page.get_by_role("button", name="填入对照栏").click(timeout=95000)
        text = page.get_by_label("对照译文", exact=True).input_value()
        assert len(attempts) == 1 and attempts[0]["mode"] == "translate"
        assert attempts[0]["sources"] == [{"id": "S1", "text": source}]
        assert all(x not in str(attempts) for x in ("T-716", "W-821"))
        assert (
            "样本" in text
            and re.search("偏[差倚]|选择性", text)
            and re.search("[不没无]", text)
        )
        hit("保存本句")
        print("PASS real translation from one authorized sentence:", text[:140])
        hit("本书设置")
        see("已返回")
        page.get_by_role("checkbox", name=re.compile("允许朗读")).uncheck()
        see("本书外发已关闭")
        hit("关闭")
        page.reload()
        expect(page.get_by_role("button", name="翻译这句")).to_be_disabled()
        expect(page.get_by_label("对照译文", exact=True)).to_have_value(text)
        assert len(attempts) == 1 and not errors, errors
        print(
            "PASS no repeat after relock and reload; source and translation are distinct."
        )
        b.close()
finally:
    if gateway.poll() is None:
        gateway.terminate()
        gateway.wait(timeout=10)
