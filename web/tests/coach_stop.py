"""Stop one in-flight question without widening the retry. Local Studio, synthetic replies only."""

import os
import secrets
from contextlib import contextmanager
from pathlib import Path
from queue import Queue
from subprocess import PIPE, Popen, TimeoutExpired
from threading import Thread
from urllib.parse import urlsplit

from playwright.sync_api import expect
from studio_service import StudioUser
from web_harness import checkpoint, scenario


@contextmanager
def local_team(app):
    origin = urlsplit(app.base)
    assert origin.scheme == "http" and origin.hostname in {"localhost", "127.0.0.1"}
    enroll = secrets.token_urlsafe(32)
    script = """
    import {createStudio} from './server/studio/rpc.mjs'
    import {GatewayIssue} from './server/providers.mjs'
    let calls = 0, resume
    const model = {
      info: {provider: 'Ollama', model: 'local-fixture'}, daily: 3, limit: 6,
      async ask() {
        const n = ++calls
        if (n <= 2) await new Promise(resolve => { resume = resolve; console.log('held', n) })
        if (n === 1) throw new GatewayIssue(504, 'timeout')
        if (n === 2) console.log('late')
        return {provider:'本机测试', answer:'模拟回复 ' + n, citations:['S1'], next:'', reference:''}
      }
    }
    const svc = createStudio({webOrigin:process.env.ORIGIN,enroll:process.env.ENROLL,model})
    svc.listen(0, '127.0.0.1', () => console.log(svc.address().port))
    process.stdin.on('data', () => resume?.())
    process.stdin.on('end', () => { resume?.(); svc.close(); svc.closeAllConnections() })
    """
    env = {k: v for k, v in os.environ.items() if k.upper() in {"PATH", "SYSTEMROOT", "WINDIR", "TMP", "TEMP"}}
    env.update(ORIGIN=origin.scheme + "://" + origin.netloc, ENROLL=enroll)
    with Popen(
        ["node", "--input-type=module", "-e", script], cwd=Path(__file__).resolve().parents[2],
        env=env, stdin=PIPE, stdout=PIPE, text=True, encoding="utf8",
    ) as child:
        lines = Queue()

        def listen():
            for line in child.stdout:
                lines.put(line.strip())

        def release():
            child.stdin.write("release\n")
            child.stdin.flush()

        Thread(target=listen, daemon=True).start()
        try:
            address = "http://127.0.0.1:" + str(int(lines.get(timeout=12)))
            yield StudioUser(app, address, enroll), lines, release
        finally:
            child.stdin.close()
            try:
                child.wait(8)
            except TimeoutExpired:
                child.terminate()
                child.wait(5)
                raise


with scenario("coach_stop") as app, local_team(app) as (user, lines, release):
    app.redact = True
    p = user.client("scope-retry", "林同学", "小屏", True)
    hit, field, see = app.hit, app.field, app.see
    dialog = p.locator("dialog[open]")
    posts = []
    p.on("request", lambda r: posts.append(r.post_data_json)
         if r.method == "POST" and r.url.endswith("/v1/help") else None)

    def remaining(n):
        hit("核对剩余次数")
        expect(dialog).to_contain_text(f"查询时剩余 {n} 次")

    question = "样本相差多少克？"
    edited = "样本分别为 1 千克和 950 克，我应先统一单位吗？"
    hit("连接账号模型")
    see("当前标签页已连接")
    app.goto("capture")
    field("材料原文").fill("甲样本为 1 千克。乙样本为 950 克。排除标记 U418。")
    field("我的疑问").fill(question)
    hit("保存并继续学习")
    hit("问 AI")
    hit("预览发送范围")
    remaining(3)
    hit("先不用")
    expect(dialog).to_have_count(0)
    assert not posts
    hit("问 AI")
    hit("解释原句")
    field("要问的问题").fill(edited)
    quotes = dialog.locator(".quotes input")
    quotes.nth(1).check()
    hit("预览发送范围")
    expect(dialog).not_to_contain_text("U418")
    app.btn("确认本次发送").dblclick()
    assert lines.get(timeout=12) == "held 1"
    release()
    expect(dialog).to_contain_text("模型响应超时")
    remaining(2)
    assert len(posts) == 1
    checkpoint("Cancelling preview cost nothing. Double click led to a single timed-out request.")

    hit("确认本次发送")
    assert lines.get(timeout=12) == "held 2"
    hit("停止请求")
    expect(dialog).to_contain_text("已停止等待")
    expect(dialog).to_contain_text("可能已收到请求并计次")
    release()
    assert lines.get(timeout=12) == "late"
    remaining(1)
    hit("修改范围")
    expect(field("要问的问题")).to_have_value(edited)
    expect(app.btn("解释原句")).to_have_attribute("aria-pressed", "true")
    assert [quotes.nth(i).is_checked() for i in range(3)] == [True, True, False]
    hit("预览发送范围")
    p.context.set_offline(True)
    hit("确认本次发送")
    expect(dialog).to_contain_text("未连接到网关")
    p.context.set_offline(False)
    remaining(1)
    assert len(posts) == 3
    checkpoint("Stop retained the edit and quotes. Disconnect did not reach Studio or trigger a retry.")

    hit("确认本次发送")
    expect(dialog).to_contain_text("模拟回复 3")
    hit("回到疑问")
    assert len(posts) == 4 and all(item == posts[0] for item in posts)
    assert posts[0]["question"] == edited and [s["id"] for s in posts[0]["sources"]] == ["S1", "S2"]
    assert "U418" not in str(posts)
    expect(p.get_by_text("模拟回复 2", exact=True)).to_have_count(0)
    hit("问 AI")
    expect(field("要问的问题")).to_have_value(question)
    assert [quotes.nth(i).is_checked() for i in range(3)] == [True, False, False]
    hit("预览发送范围")
    remaining(0)
    expect(dialog).to_contain_text("可以先用本机辅导")
    hit("先不用")
    app.goto("settings")
    p.locator(".trust-open").click()
    trail = p.locator(".trail").inner_text()
    assert trail.count("本机已停止") == 1 and trail.count("请求未完成") == 2
    assert trail.count("已收到网关回复") == 1 and edited not in trail
    assert len(posts) == 4 and lines.empty()
    checkpoint("No late reply, no excluded quote, no reused draft. Four confirmations but three accepted calls.")
    p.context.close()
