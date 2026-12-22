"""Simulate an interrupted first load before the offline pack is installed."""
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

with scenario("chunk_recovery") as app:
    ctx = app.browser.new_context(viewport={"width": 320, "height": 720}, service_workers="block")
    app.page = p = app.newtab(ctx)
    blocked = []

    def interrupt(route):
        blocked.append(route.request.url)
        route.abort("connectionrefused")

    ctx.route("**/assets/pathway-*.js", interrupt)
    app.goto("paths/works")
    assert blocked
    alert = p.get_by_role("alert")
    expect(alert).to_contain_text("暂时打不开「学习路线」")
    expect(alert).to_contain_text("保留浏览器")
    assert p.evaluate("document.documentElement.scrollWidth <= innerWidth")
    ctx.set_offline(True)
    expect(app.btn("重新加载本页")).to_be_disabled()
    app.hit("回到今日学习")
    expect(p).to_have_title("拾问 · 今日学习")
    expect(alert).to_have_count(0)
    checkpoint("first route interrupted, home and offline guard survive")
    p.go_back()
    expect(alert).to_contain_text("学习路线")
    ctx.unroute("**/assets/pathway-*.js")
    ctx.set_offline(False)
    expect(app.btn("重新加载本页")).to_be_enabled()
    app.hit("重新加载本页")
    expect(app.field("一句话学习目标")).to_be_visible()
    expect(alert).to_have_count(0)
    assert p.url.endswith("#/paths/works")
    checkpoint("retry the original deep link without deleting data")
