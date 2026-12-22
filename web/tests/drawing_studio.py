"""Offline student flow for the projection studio, with fresh application storage."""
import re
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

with scenario("drawing-studio") as app:
    ctx = app.browser.new_context(viewport={"width": 360, "height": 800}, is_mobile=True, has_touch=True)
    app.page = p = app.newtab(ctx)
    posts = []
    p.on("request", lambda r: posts.append(r.method) if r.method != "GET" else None)
    app.goto("semester/drawing~3.1")
    app.wait_offline_ready()
    launch = app.btn("打开三视图实验台")
    expect(launch).to_be_visible()
    ctx.set_offline(True)
    launch.click()
    see, hit = app.see, app.hit
    see("从前排看台阶")
    studio = p.get_by_role("region", name="三视图实验台")
    svg = studio.locator(".ds-stack")
    choices = studio.locator(".ds-choices button")
    snapshot = lambda: svg.locator("polygon").first.get_attribute("points")
    before = snapshot()
    assert before
    for width in [320, 360, 430]:
        p.set_viewport_size({"width": width, "height": 800})
        assert p.evaluate("document.documentElement.scrollWidth <= innerWidth + 1")
        assert choices.first.locator("svg[role=img]").evaluate("el => el.clientWidth > 42 && el.clientHeight > 36")
    p.set_viewport_size({"width": 360, "height": 800})
    studio.locator(".ds-choices").screenshot(path=app.out / "choices.png")
    hit("向右转动模型")
    assert snapshot() != before
    hit("向左转动模型")
    assert snapshot() == before
    hit("抬高视角")
    assert snapshot() != before
    hit("降低视角")
    expect(app.btn("核对这张投影图")).to_be_disabled()
    app.shot("rotate")
    hit("沿投射线看 · 记提示")
    see("沿线柱高 2、2、1")
    hit("下一条投射线")
    see("沿线柱高 2、1、1")
    assert svg.locator(".ds-floor.hot").count() == 3
    choices.nth(0).click()
    see("草稿已保存")
    expect(choices.nth(0)).to_have_attribute("aria-pressed", "true")
    assert p.evaluate("document.documentElement.scrollWidth <= innerWidth + 1")
    checkpoint("rotate, trace a real projection ray, save choice offline")
    p.reload(wait_until="networkidle")
    expect(launch).to_contain_text("有草稿")
    launch.click()
    expect(choices.nth(0)).to_have_attribute("aria-pressed", "true")
    hit("核对这张投影图")
    see("橙色格与模型不符")
    see("已记录为看过提示或重做")
    assert studio.locator(".ds-diff").count() > 0
    app.shot("correction")
    hit("查看这道题的答卷")
    expect(p).to_have_url(re.compile(r"#/marked/[^/]+$"))
    hit("回讲义补这一步")
    expect(launch).to_contain_text("已作答 1 / 3")
    launch.click()
    studio.get_by_role("button", name=re.compile(r"^1 · 主视")).click()
    choices.nth(1).click()
    hit("核对这张投影图")
    see("与模型投影一致")
    see("已记录为看过提示或重做")
    checkpoint("reload and verify the incorrect attempt and assisted retry")
    hit("下一幅")
    see("凸台前后的落差")
    choices.nth(3).click()
    hit("核对这张投影图")
    see("首次作答 · 未看投射线提示")
    hit("下一幅")
    see("俯看转角书架")
    choices.nth(0).click()
    hit("核对这张投影图")
    see("与模型投影一致")
    hit("回到本节讲义")
    expect(launch).to_contain_text("已作答 3 / 3")
    p.set_viewport_size({"width": 1250, "height": 850})
    for lesson, keys in (("4.3", (1, 0, 2)), ("5.2", (2, 1, 3))):
        app.goto("semester/drawing~" + lesson)
        launch.click()
        for i, good in enumerate(keys):
            choices.nth(good).click()
            hit("核对这张投影图")
            see("与模型投影一致")
            see("首次作答 · 未看投射线提示")
            if i == 2:
                app.shot("desk-" + lesson)
                hit("回到本节讲义")
            else:
                hit("下一幅")
        expect(launch).to_contain_text("已作答 3 / 3")
    p.reload(wait_until="networkidle")
    expect(launch).to_contain_text("已作答 3 / 3")
    assert not posts, posts
    checkpoint("all 9 correct geometric projections across three lessons, no POST")
