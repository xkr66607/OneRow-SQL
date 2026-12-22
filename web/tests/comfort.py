"""Local accessibility settings, focus aids and a keyboard-only exercise in mobile layouts."""

from playwright.sync_api import expect
from web_harness import scenario, checkpoint

with scenario("comfort") as app:
    ctx = app.browser.new_context(
        viewport={"width": 360, "height": 720},
        has_touch=True,
        is_mobile=True,
        reduced_motion="no-preference",
    )
    app.page = p = app.newtab(ctx)
    p.add_init_script("""(() => {
        window.requests = 0
        const md = navigator.mediaDevices
        if (!md) return
        const original = md.getUserMedia.bind(md)
        md.getUserMedia = (...args) => {window.requests++; return original(...args)}
    })()""")
    uploads = []
    p.on("request", lambda r: uploads.append(r.method) if r.method not in ("GET", "HEAD") else None)
    field, hit, see, goto = app.field, app.hit, app.see, app.goto
    root = p.locator("html")

    def fit():
        sizes = p.evaluate("() => [innerWidth, document.documentElement.scrollWidth, document.documentElement.clientWidth]")
        assert sizes[1] <= p.viewport_size["width"] + 1, (p.url, sizes)

    def tab_to(el):
        expect(el).to_be_visible()
        for _ in range(90):
            if el.evaluate("e=>document.activeElement===e"):
                return
            p.keyboard.press("Tab")
        raise AssertionError((p.url, el.inner_text(), p.evaluate("document.activeElement.outerHTML.slice(0,140)")))

    def enter(el):
        tab_to(el)
        p.keyboard.press("Enter")

    def press(title):
        enter(app.btn(title))

    goto("settings")
    app.wait_offline_ready()
    ctx.set_offline(True)
    settings = p.locator(".sw-comfort")
    title = settings.locator("summary")
    before = title.evaluate("e=>parseFloat(getComputedStyle(e).fontSize)")
    enter(title)
    for label in ("大号文字", "减少动态效果", "网课默认静音", "按钮轻触反馈"):
        item = field(label)
        tab_to(item)
        p.keyboard.press("Space")
        expect(item).to_be_checked()
    field("收尾提醒").select_option("1")
    expect(root).to_have_class("sw-large sw-still")
    assert title.evaluate("e=>parseFloat(getComputedStyle(e).fontSize)") >= before * 1.2
    print("font", before, title.evaluate("e=>getComputedStyle(e).fontSize"))
    app.shot("settings")
    p.reload()
    expect(root).to_have_class("sw-large sw-still")
    goto("agenda/focus")
    expect(field("收尾提醒")).to_have_value("1")
    field("这次要做什么").fill("用自己的话讲一遍梯度下降")
    field("自定分钟").fill("1")
    hit("开始专注")
    see("快到时间了")
    expect(p.get_by_role("progressbar", name="本次专注进度")).to_be_visible()
    hit("临时查词")
    field("临时查找概念").fill("gradient descent")
    see("梯度下降 · gradient descent")
    hit("收起并清除查词")
    hit("临时查词")
    expect(field("临时查找概念")).to_have_value("")
    hit("收起并清除查词")
    hit("播放轻白噪音")
    see("关闭白噪音")
    hit("暂停专注")
    expect(app.btn("关闭白噪音")).to_have_count(0)
    field("收尾提醒").select_option("0")
    assert p.evaluate("window.requests") == 0
    p.reload()
    hit("接着计时")
    expect(app.btn("播放轻白噪音")).to_be_visible()
    expect(p.locator("body")).not_to_contain_text("快到时间了")
    assert p.evaluate("window.requests") == 0
    hit("结束临时专注")
    see("开始专注")
    expect(p.locator("body")).not_to_contain_text("gradient descent")
    checkpoint("offline focus uses no camera or mic, lookup clears, pause stops noise, reminder disabled on resume")
    for width in (320, 390, 768, 1280):
        p.set_viewport_size({"width": width, "height": 720})
        for path in ("settings", "agenda/focus", "learn/lin1", "today"):
            goto(path)
            expect(root).to_have_class("sw-large sw-still")
            if path == "settings":
                title.press("Enter")
                expect(field("大号文字")).to_be_checked()
            elif path == "agenda/focus":
                expect(field("自定分钟")).to_be_visible()
            elif path == "learn/lin1":
                expect(app.btn("直接练习")).to_be_visible()
            else:
                expect(p.locator("main")).to_be_visible()
            p.evaluate("document.fonts.ready")
            fit()
    p.set_viewport_size({"width": 320, "height": 620})
    goto("learn/lin1")
    press("直接练习")
    press("开始独立练习")
    choice = p.locator(".answer-options button").first
    enter(choice)
    expect(choice).to_have_attribute("aria-pressed", "true")
    tab_to(field("我的判断依据"))
    p.keyboard.insert_text("比较两个方程中的同类项。")
    expect(field("我的判断依据")).to_have_value("比较两个方程中的同类项。")
    fit()
    app.shot("narrow")
    press("提交答案")
    see("答卷回顾")
    fit()
    goto("history")
    expect(p.locator(".recap .queueitem")).to_have_count(1)
    fit()
    checkpoint("keyboard-only answer and single submit at 320px, saved preferences across pages and reload")
    goto("settings")
    enter(title)
    press("恢复默认并清除本机偏好")
    expect(field("大号文字")).not_to_be_checked()
    expect(field("网课默认静音")).not_to_be_checked()
    p.reload()
    assert not p.evaluate("localStorage.getItem('shiwen.display.v1')")
    assert not uploads, uploads
    checkpoint("user can remove local preferences; no upload")
