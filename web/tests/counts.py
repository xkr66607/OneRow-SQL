from web_harness import scenario, checkpoint
from playwright.sync_api import expect

with scenario("counts") as app:
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844},
        is_mobile=True,
        has_touch=True,
        accept_downloads=True,
    )
    app.page = p = app.newtab(ctx)
    hit, field, goto, see = app.hit, app.field, app.goto, app.see
    goto("labs")
    app.wait_offline_ready()
    ctx.set_offline(True)
    p.locator(".lab-menu").get_by_text("双时段观察").click()
    p.wait_for_url("**/#/lab/*")

    def widths():
        for w in [320, 390, 768, 1280]:
            p.set_viewport_size({"width": w, "height": 844})
            p.evaluate('document.documentElement.style.fontSize="20px"')
            assert p.evaluate("document.documentElement.scrollWidth") <= w, w
            assert p.locator(".field-study").evaluate(
                "e=>e.scrollWidth<=e.clientWidth+1"
            ), w
        p.set_viewport_size({"width": 390, "height": 844})
        p.evaluate('document.documentElement.style.fontSize=""')

    p.get_by_text("改地点、时段、单位和规则").click()
    field("甲地点").fill("食堂北侧")
    field("乙地点").fill("食堂东侧")
    widths()
    hit("加一次计数")
    hit("加一次计数")
    hit("撤回一次计数")
    expect(field("本次数量")).to_have_value("1")
    field("本次漏计或口径不一致").check()
    field("需补测的原因").fill("刷卡机断电")
    hit("保留失败记录")
    see("需补测")
    expect(app.btn("记下本次观察")).to_be_disabled()
    for i, (n, t) in enumerate([(3, 90), (27, 180), (9, 180), (15, 90)]):
        field("本次数量").fill(str(n))
        field("观察秒数").fill(str(t))
        field("观察时间与条件").fill("周二第" + str(i + 1) + "组单向进门")
        if i == 2:
            see("已存本机")
            p.reload(wait_until="networkidle")
            expect(field("本次数量")).to_have_value(str(n))
        hit("记下本次观察")
    expect(p.locator(".field-bars")).to_have_count(0)
    hit("更高")
    hit("验证预测")
    see("分开看和合起来看，方向相反")
    see("与结果不同")
    expect(p.locator(".row-2")).to_contain_text("6.667")
    expect(p.locator(".row-3")).to_contain_text("5.5")
    field("时段一的统一占比").press("Home")
    expect(p.locator(".row-3")).to_contain_text("9")
    widths()
    app.shot("compare")
    field("我的解释与还需核实的条件").fill("固定平峰时长占比，还要检查饭点限流")
    hit("保存对照与解释")
    see("已记录本次对照")
    see("已存本机")
    p.reload(wait_until="networkidle")
    hit("食堂北侧 · 平峰")
    field("本次漏计或口径不一致").check()
    field("需补测的原因").fill("暴雨导致漏计")
    hit("保留失败记录")
    see("需补测")
    expect(p.locator(".field-bars")).to_have_count(0)
    p.get_by_text("回看第 1 次", exact=False).click()
    with p.expect_download() as dl:
        hit("导出本次 TXT")
    contents = dl.value.path().read_text(encoding="utf-8-sig")
    assert (
        all(
            v in contents
            for v in ["刷卡机断电", "6.667", "5.333", "平峰", "食堂东侧", "饭点限流"]
        )
        and "暴雨" not in contents
    )
    checkpoint(
        "offline collection, failure and retake, reload draft, sign reversal, fixed weight, preserved output and 8 large-text widths"
    )
    p.keyboard.press("Escape")
    field("本次数量").fill("0")
    field("观察秒数").fill("60")
    field("观察时间与条件").fill("雨后同向，实测零人")
    hit("记下本次观察")
    hit("更低")
    hit("验证预测")
    field("我的解释与还需核实的条件").fill("补测时临时限流，仍需换天核实。")
    hit("保存对照与解释")
    see("已记录本次对照")
    see("已存本机")
    p.reload(wait_until="networkidle")
    p.get_by_text("回看第 2 次", exact=False).click()
    see("补测了甲时段一")
    see("只把本次假设占比改到 50%")
    with p.expect_download() as out:
        hit("导出匿名计数摘要")
    data = out.value.path().read_text(encoding="utf-8-sig")
    for text in ("0 次 / 60 秒", "已排除失败记录 2 次", "6.75 / 5.333", "4.5 / 6.5", "9 / 10"):
        assert text in data, text
    for hidden in ("食堂", "刷卡机", "暴雨", "临时限流", "同向", "平峰", "人次"):
        assert hidden not in data, hidden
    checkpoint("retake with observed zero, saved second snapshot, changed rates versus changed weights, summary without free text")
    ctx.close()
