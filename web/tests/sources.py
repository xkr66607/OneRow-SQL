from web_harness import scenario, checkpoint
from playwright.sync_api import expect

with scenario("sources") as app:
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844},
        is_mobile=True,
        has_touch=True,
        accept_downloads=True,
    )
    app.page = p = app.newtab(ctx)
    hit, field, goto, see = app.hit, app.field, app.goto, app.see
    requests = []
    p.on(
        "request",
        lambda r: (
            requests.append(r.url)
            if "uni.example" in r.url or r.method == "POST"
            else None
        ),
    )
    goto("resources")
    app.wait_offline_ready()
    ctx.set_offline(True)
    hit("跨库找资料 · 校内与外部入口")
    field("跨库关键词").fill("回归入门")
    for f in ["中文", "带练习", "可下载", "十分钟内"]:
        field(f).check()
    see("回归入门与残差")
    hit("加书签 回归入门与残差")
    field("仅书签").check()
    expect(p.locator(".hub-item")).to_have_count(1)
    hit("读本章")
    with p.expect_download() as dl:
        hit("下载讲义与解析 TXT")
    txt = dl.value.path().read_text(encoding="utf-8-sig")
    assert all(t in txt for t in ["残差", "预测值为 11", "核对与解析"])
    hit("做这章的 3 道题")
    p.wait_for_url("**/#/paper/*")
    goto("reader/rprob6")
    expect(app.btn("交卷后再下载本章解析")).to_be_disabled()
    goto("sources")
    field("仅书签").check()
    hit("规划该科路线")
    p.wait_for_url("**/#/paths/new-prob")
    goto("sources")
    hit("校内入口")
    field("资源名").fill("统计学课堂讲义")
    field("院校、班级或适用范围").fill("示范学院 冬季一班")
    field("官方入口").fill("https://uni.example.edu/?token=one")
    expect(app.btn("仅保存入口")).to_be_disabled()
    field("官方入口").fill("https://uni.example.edu/course")
    field("相关学科").select_option("prob")
    hit("仅保存入口")
    hit("校内")
    see("统计学课堂讲义")
    p.get_by_text("记录访问情况").click()
    hit("仅有摘要")
    see("本人标记")
    p.reload(wait_until="networkidle")
    hit("校内")
    see("本人标记 · 仅有摘要")
    for w in [320, 390, 768, 1280]:
        p.set_viewport_size({"width": w, "height": 844})
        p.evaluate('document.documentElement.style.fontSize="20px"')
        assert p.evaluate("document.documentElement.scrollWidth") <= w, w
    p.get_by_text("记录访问情况").click()
    p.once("dialog", lambda d: d.accept())
    hit("移除入口")
    see("还没有登记校内入口")
    hit("外部")
    field("跨库关键词").fill("公报")
    see("该页公开可读")
    field("可下载").check()
    see("当前目录没有符合")
    assert not requests
    checkpoint(
        "offline search, chapter TXT, answer guard, bookmark to route, scoped campus link and warning survives reload, 4 widths, zero requests to campus"
    )
    ctx.close()
