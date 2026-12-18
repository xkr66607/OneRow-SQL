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
p.add_argument("--artifacts", type=Path, default=Path("work/web-ollama"))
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
        page.goto(opt.url + "#/capture")
        edit(
            "材料原文",
            "叶片气孔关闭，水蒸气通过气孔向外扩散受阻，蒸腾减弱。未选中的讲义：项目代号 L-305。",
        )
        edit("我的疑问", "气孔关闭为什么会让水分散失减少？")
        edit("课程或主题", "不应发送的课程名")
        hit("保存并继续学习")
        hit("问 AI")
        hit("解释原句")
        hit("预览发送范围")
        assert not attempts
        assert "L-305" not in page.locator("dialog").inner_text()
        hit("确认本次发送")
        expect(
            page.locator("dialog").get_by_text("模型生成", exact=False)
        ).to_be_visible(timeout=95000)
        content = page.locator("dialog").inner_text()
        assert len(attempts) == 1
        assert sorted(attempts[0]) == ["mode", "question", "sources"]
        assert (
            len(attempts[0]["sources"]) == 1
            and "L-305" not in str(attempts)
            and "课程名" not in str(attempts)
        )
        assert "气孔" in content and "S1" in content
        assert token not in content and not errors
        print(
            "PASS one confirmed call and one selected sentence to",
            opt.model,
            flush=True,
        )
        print(content[:300])
        page.screenshot(path=opt.artifacts / "model.png")
        hit("这条回答存疑")
        edit("想核对的地方", "回到讲义检查因果和条件")
        hit("加入待核实")
        see("这条回答待核实")
        hit("回到疑问")
        hit("有模型回答待核实，查看引用")
        see("核对备注 · 回到讲义检查因果和条件")
        page.goto(opt.url.rstrip("/") + "/#/review/check", wait_until="networkidle")
        see("模型回答存疑")
        hit("去复核")
        hit("结束核实")
        see("已结束这条核实")
        assert len(attempts) == 1
        print("PASS one reported model reply reviewed without another network request")
        see("看过原文或讲解")
        see("问答记录")
        hit("管理")
        hit("设为仅本机，禁止发送给 AI")
        expect(page.get_by_text("问答记录", exact=True)).to_have_count(0)
        hit("问 AI")
        see("不能发给模型")
        hit("关闭")
        assert len(attempts) == 1
        hit("管理")
        hit("允许按次确认 AI 发送")
        see("问答记录")
        print("PASS local-only revocation blocks requests and hides old quotes")
        page.reload(wait_until="networkidle")
        hit("问 AI")
        see("还没有连接模型")
        assert len(attempts) == 1
        print("PASS refresh discards token and prevents background retries")
        hit("关闭")
        page.goto(opt.url.rstrip("/") + "/#/settings", wait_until="networkidle")
        expect(page.locator(".trust-open")).to_contain_text("1 次发送确认")
        page.locator(".trust-open").click()
        see("已收到网关回复")
        receipt = page.locator(".trail").inner_text()
        assert (
            "S1" in receipt
            and token not in receipt
            and "叶片" not in receipt
            and "L-305" not in receipt
        )
        assert len(attempts) == 1
        print("PASS persistent receipt contains no quote or credential")
        b.close()
finally:
    if gateway.poll() is None:
        gateway.terminate()
        gateway.wait(timeout=10)
