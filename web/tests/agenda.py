"""Exercise a student's private notice, change and focus lifecycle. No time travel."""

from web_harness import scenario, checkpoint
from playwright.sync_api import expect

with scenario("agenda") as app:
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844}, has_touch=True
    )
    app.page = p = app.newtab(ctx)
    hit, field, goto, see = app.hit, app.field, app.goto, app.see
    net = []
    p.on(
        "request",
        lambda r: net.append(r.url) if r.method not in ("GET", "HEAD") else None,
    )
    goto("agenda")
    app.wait_offline_ready()
    ctx.set_offline(True)
    hit("粘贴通知")
    field("所属课程或项目").fill("社区口述史")
    raw = "2031年4月10日19:30交报告、2031年4月14日下午3点展示，地点 A309"
    field("通知原文").fill(raw)
    p.wait_for_timeout(380)
    p.reload()
    expect(field("通知原文")).to_have_value(raw)
    slot = p.locator(".day-slot")

    def take(text, count, first=False):
        if not first:
            hit("拆通知")
        field("通知原文").fill(text)
        hit("拆开核对")
        expect(app.btn("保存勾选的 0 项")).to_be_disabled()
        if first:
            expect(field("日期 1")).to_have_value("2031-04-10")
            expect(field("时刻 2")).to_have_value("15:00")
            expect(field("地点 2")).to_have_value("A309")
        for i in range(count):
            p.get_by_label("已核对第 " + str(i + 1) + " 项").check()
        hit("保存勾选的 " + str(count) + " 项")
        expect(slot).to_have_count(2)

    take(raw, 2, True)
    take(raw, 2)
    take("展示改到2031年4月15日9:30", 1)
    expect(slot.first).to_contain_text("04-10")
    expect(slot.nth(1)).to_contain_text("04-15")
    expect(slot.nth(1)).to_contain_text("09:30")
    app.shot("linked")
    slot.nth(1).click()
    see("前置")
    see("2")
    see("2031-04-14")
    field("下一小步").fill("匿名化受访者编号")
    hit("添加")
    p.get_by_label("匿名化受访者编号").check()
    hit("更改安排")
    field("日期").fill("2031-04-10")
    field("时刻").fill("19:35")
    see("时间重叠")
    hit("放弃更改")
    expect(p.locator(".term-date")).to_contain_text("2031-04-15")
    hit("推迟提醒 1 小时")
    see("恢复提醒")
    p.reload()
    expect(field("匿名化受访者编号")).to_be_checked()
    hit("日程")
    hit("导出待办日历")
    with p.expect_download() as dl:
        hit("下载 ICS")
    body = dl.value.path().read_text("utf8")
    assert body.count("BEGIN:VEVENT") == 2 and "展示" in body and "匿名化" not in body
    checkpoint(
        "pre-confirmed extraction, repeated notice, presentation-only revision, conflict and ICS with no raw note"
    )
    hit("专注")
    field("这次要做什么").fill("核对节选")
    hit("开始专注")
    hit("暂停专注")
    value = p.get_by_role("timer").inner_text()
    p.wait_for_timeout(1100)
    p.reload()
    expect(p.get_by_role("timer")).to_have_text(value)
    hit("接着计时")
    field("实际完成了什么").fill("秘密草稿")
    hit("结束临时专注")
    see("开始专注")
    field("记住我的专注经历").check()
    field("这次要做什么").fill("记住这一轮")
    hit("开始专注")
    field("实际完成了什么").fill("核实了人口基数")
    hit("结束并记下")
    see("核实了人口基数")
    p.reload()
    see("核实了人口基数")
    expect(p.locator("body")).not_to_contain_text("秘密草稿")
    hit("不计入有效投入")
    see("改为有效投入")
    hit("清空专注经历")
    hit("确认清空经历")
    expect(p.locator("body")).not_to_contain_text("核实了人口基数")
    hit("日程")
    expect(slot).to_have_count(2)
    assert not net, net
    checkpoint(
        "offline pause across reload, memory opt-in, reclassify and clear history, no fake completion or uploads"
    )
    for width in [320, 390, 768, 1280]:
        p.set_viewport_size({"width": width, "height": 760})
        for route in ["agenda", "agenda/notice", "agenda/focus"]:
            goto(route)
            p.evaluate('document.documentElement.style.fontSize="20px"')
            assert p.evaluate("document.documentElement.scrollWidth") <= width, (
                width,
                route,
            )
    checkpoint("12 layout checks")
