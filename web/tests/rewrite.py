"""First personal cloze, same-day correction and next-day recall, no backend."""

import datetime as dt
from playwright.sync_api import expect
from web_harness import checkpoint, scenario

with scenario("rewrite") as app:
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True
    )
    app.page = p = app.newtab(ctx)
    start = dt.datetime(2026, 12, 19, 1, 0, tzinfo=dt.UTC)
    p.clock.set_fixed_time(start)
    hit, field, see = app.hit, app.field, app.see
    sent = []
    ctx.on(
        "request",
        lambda r: sent.append(r.method) if r.method not in ("GET", "HEAD") else None,
    )
    app.goto("capture")
    app.wait_offline_ready()
    ctx.set_offline(True)
    hit("挖空")
    field("材料原文").fill("发射端的功率为43 mW。接收端是另一台设备。")
    field("想遮住的原词").fill("mW")
    hit("保存并继续学习")
    see("疑问详情")
    hit("先自己试试")
    assert "mW" not in p.locator("body").inner_text()
    field("我的答案").fill("MW")
    hit("提交作答")
    see("与原词不同")
    hit("遮住原词再写一次")
    see("当场订正")
    assert "mW" not in p.locator("body").inner_text()
    assert "MW" not in p.locator("body").inner_text()
    field("重新写下原词").fill("m W")
    hit("核对订正")
    see("仍有差别")
    field("重新写下原词").fill("mW")
    hit("核对订正")
    see("本次订正相符")
    see("与原词不同")
    hit("回到疑问")
    hit("加入明天")
    see("手动安排")
    p.close()
    app.page = p = app.newtab(ctx)
    p.clock.set_fixed_time(start + dt.timedelta(days=1))
    app.goto("today")
    entry = p.locator(".duepanel .itemrow")
    expect(entry).to_have_count(1)
    entry.first.tap()
    see("我的答案")
    assert all(
        s not in p.locator("body").inner_text() for s in ("mW", "MW", "上次写成")
    )
    field("我的答案").fill("mW")
    hit("提交作答")
    see("原词一致")
    see("对照上次错误")
    expect(p.locator(".comparison div").first).to_contain_text("MW")
    expect(p.locator(".comparison div").last).to_contain_text("mW")
    for width in [320, 390, 768, 1280]:
        p.set_viewport_size({"width": width, "height": 844})
        assert p.evaluate("document.documentElement.scrollWidth <= innerWidth+1")
    app.shot("correction")
    assert not sent, sent
    checkpoint(
        "offline cloze, case and internal spaces, hidden rewrite, one due item after restart, old answer only after submission, four widths, zero uploads"
    )
