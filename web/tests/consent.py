"""Two local tabs, one mocked gateway. No model or live credentials required."""

import secrets
from urllib.parse import urlsplit

from playwright.sync_api import expect
from web_harness import checkpoint, scenario

with scenario("consent") as app:
    assert urlsplit(app.base).hostname in {"127.0.0.1", "localhost"}
    ctx = app.browser.new_context(
        viewport={"width": 1140, "height": 860}, service_workers="block"
    )
    origin = "http://127.0.0.1:19927"
    token = secrets.token_hex(25)
    posts = []

    def respond(route):
        request = route.request
        headers = {
            "Access-Control-Allow-Origin": app.base.rstrip("/"),
            "Access-Control-Allow-Methods": "POST",
            "Access-Control-Allow-Headers": "content-type, authorization",
        }
        if request.method == "OPTIONS":
            route.fulfill(status=204, headers=headers)
            return
        assert request.method == "POST"
        posts.append(request.post_data_json)
        route.fulfill(
            headers=headers,
            json={
                "provider": "仅测试",
                "answer": "仅按 S1 作答",
                "citations": ["S1"],
                "next": "",
                "reference": "",
            },
        )

    ctx.route(origin + "/**", respond)
    page = app.page = app.newtab(ctx)
    app.goto("settings")
    app.field("网关地址").fill(origin)
    app.field("网关口令").fill(token)
    app.hit("应用到本页")
    app.see("本页已配置")
    app.goto("capture")
    app.field("材料原文").fill("放热反应使环境变暖。未选材料标志 L-305。")
    app.field("我的疑问").fill("环境为什么会变暖？")
    app.hit("保存并继续学习")
    app.see("问 AI")

    def preview():
        app.hit("问 AI")
        app.hit("解释原句")
        app.hit("预览发送范围")
        expect(app.btn("确认本次发送")).to_be_visible()
        assert "L-305" not in page.locator("dialog").inner_text()

    preview()
    app.hit("先不用")
    expect(page.locator("dialog[open]")).to_have_count(0)
    assert not posts
    preview()
    other = app.page = app.newtab(ctx)
    item_url = page.url
    other.goto(item_url, wait_until="networkidle")
    app.hit("管理")
    app.hit("设为仅本机，禁止发送给 AI")
    app.see("仅本机")
    app.page = page
    app.hit("确认本次发送")
    app.see("不能发给模型")
    assert not posts
    app.hit("关闭")
    app.goto("settings")
    expect(page.locator(".trust-open")).to_contain_text("0 次发送确认")
    checkpoint(
        "cancel and cross-tab restriction before confirmation sent zero requests and left no false receipt"
    )
    other.close()
    page.goto(item_url, wait_until="networkidle")
    app.hit("管理")
    app.hit("允许按次确认 AI 发送")
    preview()
    app.hit("确认本次发送")
    expect(page.locator("dialog").get_by_text("仅按 S1 作答")).to_be_visible()
    app.hit("回到疑问")
    assert len(posts) == 1 and "L-305" not in str(posts)
    app.goto("settings")
    expect(page.locator(".trust-open")).to_contain_text("1 次发送确认")
    page.locator(".trust-open").click()
    app.see("已收到网关回复")
    receipt = page.locator(".trail").inner_text()
    assert "S1" in receipt and "环境" not in receipt and token not in receipt
    page.once("dialog", lambda d: d.accept())
    app.hit("清除本机发送记录")
    app.see("本机暂无记录")
    page.reload(wait_until="networkidle")
    expect(page.locator(".trust-open")).to_contain_text("0 次发送确认")
    assert len(posts) == 1
    checkpoint(
        "single explicit send produced one content-free receipt, cleared independently without retry"
    )
    ctx.close()
