"""Exercise the on-device student flow. Only use a fresh test profile and synthetic text."""
from contextlib import contextmanager
from pathlib import Path
import os
import re
import socket
import subprocess
from datetime import datetime, timedelta

from playwright.sync_api import expect
from web_harness import checkpoint, scenario

ATTEMPT = "我把两个三角形的面积直接相加，得到 1。"
QUESTION = "为什么这个定积分是零，面积却不为零？"


@contextmanager
def gateway():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = str(sock.getsockname()[1])
    args = ["node", str(Path(__file__).with_name("step_gateway.mjs")), port]
    model = os.getenv("SHIWEN_STEP_OLLAMA")
    if model:
        args.extend(["ollama", model])
    child = subprocess.Popen(args, stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
    try:
        code = child.stdout.readline().strip()
        if not re.fullmatch("[0-9]{8}", code):
            raise RuntimeError("Gateway did not start")
        yield port, code, model
    finally:
        child.stdin.close()
        try:
            child.wait(5)
        except subprocess.TimeoutExpired:
            child.terminate()
            child.wait(5)


def study():
    with scenario("step_flow") as app, gateway() as (port, code, model):
        ctx = app.browser.new_context(
            viewport={"width": 390, "height": 844}, has_touch=True, is_mobile=True,
        )
        app.base = "http://127.0.0.1:" + port + "/"
        app.page = p = app.newtab(ctx)
        now = datetime.now().replace(hour=15, minute=30, second=0, microsecond=0)
        p.clock.set_fixed_time(now)
        app.goto("reader/rcal7")
        app.wait_offline_ready()
        field, see, hit = app.field, app.see, app.hit
        payloads = []
        p.on("request", lambda r: payloads.append(r.post_data_json) if r.url.endswith("/v1/help") else None)
        p.get_by_text("例题推演", exact=True).first.click()
        field("围绕所选段落提问").fill(QUESTION)
        hit("转成我的疑问")
        hit("问 AI")
        hit("本机分步辅导 · 不用配置")
        field("我试到哪一步").fill(ATTEMPT)
        hit("让 AI 看这一步")
        app.redact = True
        field("一次性连接码").fill(code)
        hit("连接本机")
        expect(field("我刚才试了这一步")).to_have_value(ATTEMPT)
        app.redact = False
        field("要问的问题").fill("第二周的车费比第一周多几元？")
        hit("预览发送范围")
        see("缺少实际金额")
        expect(app.btn("确认本次发送")).to_be_disabled()
        assert not payloads
        hit("修改范围")
        field("要问的问题").fill("两周分别 9 元和 17 元，第二周多几元？")
        hit("预览发送范围")
        expect(app.btn("确认本次发送")).to_be_enabled()
        assert not payloads
        hit("修改范围")
        field("要问的问题").fill(QUESTION)
        hit("预览发送范围")
        see(ATTEMPT)
        target = "Ollama / " + model if model else "DeepSeek / deepseek-flash"
        if os.getenv("SHIWEN_TEST_BAILIAN") == "1":
            target = "DeepSeek / Bailian/deepseek-v4.1-flash-1214"
        see(target)
        hit("核对剩余次数")
        expect(p.get_by_text(re.compile("查询时剩余|网关未设次数上限")).first).to_be_visible()
        assert not payloads
        checkpoint("quota check sends no question or student evidence")
        hit("修改范围")
        assert not payloads
        hit("预览发送范围")
        app.shot("preview")
        hit("确认本次发送")
        expect(app.btn("留到明天")).to_be_visible(timeout=100000 if model else 12000)
        assert len(payloads) == 1
        data = payloads[0]
        assert data["target"] == target
        assert set(data) == {"question", "attempt", "sources", "mode", "target"}
        assert data["attempt"] == ATTEMPT and data["question"] == QUESTION and data["mode"] == "diagnose"
        assert len(data["sources"]) == 2 and [s["id"] for s in data["sources"]] == ["S1", "S2"]
        assert all("速度积分" not in s["text"] for s in data["sources"])
        assert "机器人" not in p.locator("body").inner_text()
        hit("留到明天")
        see("已留到")
        app.shot("hint")
        hit("回到分步辅导")
        app.goto("today")
        expect(p.locator(".step-due")).to_have_count(0)
        checkpoint("Selected two quotes, confirmed once, deferred without opening")
        ctx.set_offline(True)
        p.clock.set_fixed_time(now + timedelta(days=1))
        p.reload(wait_until="networkidle")
        p.get_by_text("先独立作答", exact=True).first.click()
        assert "机器人" not in p.locator("body").inner_text()
        hit("现在试一道")
        see("机器人沿直线")
        prompt = p.locator(".step-try .prose").first.inner_text()
        a, b = map(int, re.findall(r"(\d+) 米", prompt))
        assert "向左的一段取负" not in p.locator("body").inner_text()
        p.reload(wait_until="networkidle")
        p.get_by_text("回到题目", exact=True).first.click()
        see(prompt)
        field("位移（米）").fill(str(a - b))
        field("路程（米）").fill(str(a + b + 1))
        field("这一次我会怎么做").fill("左右方向相反，位移要相减。")
        expect(app.btn("提交再看参考")).to_be_disabled()
        hit("我没用帮助")
        see("草稿已存本机")
        p.reload(wait_until="networkidle")
        p.get_by_text("回到题目", exact=True).first.click()
        expect(field("这一次我会怎么做")).to_have_value("左右方向相反，位移要相减。")
        expect(app.btn("我没用帮助")).to_have_attribute("aria-pressed", "true")
        assert "向左的一段取负" not in p.locator(".step-try").inner_text()
        hit("提交再看参考")
        for text in ["位移（米） · 数值相符", "路程（米） · 再核对", "跨日首次打开", "本人报告未用帮助", "向左的一段取负"]:
            see(text)
        assert len(payloads) == 1
        app.shot("feedback")
        p.reload(wait_until="networkidle")
        expect(p.locator(".step-due")).to_have_count(0)
        checkpoint("Simulated next day, offline reopen, private answer and separate numeric feedback")


if __name__ == "__main__":
    study()
