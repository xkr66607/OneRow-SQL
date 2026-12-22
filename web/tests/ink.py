import re
from web_harness import scenario, checkpoint
from playwright.sync_api import expect

with scenario("ink") as app:
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True
    )
    app.page = p = app.newtab(ctx)
    field, hit, see, goto = app.field, app.hit, app.see, app.goto
    posts = []
    p.on("request", lambda req: posts.append(req.url) if req.method != "GET" else None)
    p.on("dialog", lambda d: d.accept())
    goto("settings")
    app.wait_offline_ready()
    hit("准备离线包")
    expect(p.get_by_text("当前版本的页面", exact=False)).to_be_visible(timeout=70000)
    ctx.set_offline(True)
    goto("capture")
    hit("多页推导草稿")
    field("草稿名称").fill("先展开再合并")
    hit("打开空白纸")
    canvas = field("连续书写画布")

    def bitmap():
        return canvas.evaluate("c=>c.toDataURL()")

    def draw(dots, interrupt=False):
        canvas.scroll_into_view_if_needed()
        b = canvas.bounding_box()
        for i, (x, y) in enumerate(dots):
            p.mouse.move(
                b["x"] + b["width"] * x,
                b["y"] + b["height"] * y,
                steps=1 if i == 0 else 6,
            )
            if not i:
                p.mouse.down()
        if interrupt:
            canvas.dispatch_event(
                "pointercancel",
                {"pointerId": 1, "pointerType": "mouse", "isPrimary": True},
            )
        p.mouse.up()
        p.wait_for_timeout(140)

    def layout(name):
        for w in (320, 390, 768, 1280):
            p.set_viewport_size({"width": w, "height": 844})
            p.evaluate('document.documentElement.style.fontSize="20px"')
            assert p.evaluate("document.documentElement.scrollWidth") <= w, (
                name,
                w,
                p.evaluate("document.documentElement.scrollWidth"),
            )
        p.evaluate('document.documentElement.style.fontSize=""')
        p.set_viewport_size({"width": 390, "height": 844})
        app.shot(name)

    wait = lambda: see("已存本机")
    blank = bitmap()
    draw([(0.14, 0.06), (0.23, 0.15)], True)
    assert bitmap() == blank
    draw([(0.23, 0.06), (0.14, 0.15)])
    wait()
    first = bitmap()
    assert first != blank
    hit("暂停")
    draw([(0.33, 0.07), (0.42, 0.16)])
    assert bitmap() == first
    hit("继续书写")
    field("保留后续书写过程").check()
    draw([(0.14, 0.06), (0.23, 0.15)])
    wait()
    assert bitmap() != first
    hit("撤销末笔")
    wait()
    assert bitmap() == first
    hit("回放此页新笔迹")
    expect(field("笔画进度")).to_have_attribute("max", "2")
    assert bitmap() == blank
    field("笔画进度").focus()
    p.keyboard.press("ArrowRight")
    assert bitmap() not in (blank, first)
    hit("返回当前稿")
    field("保留后续书写过程").uncheck()
    expect(app.btn("回放此页新笔迹")).to_have_count(0)
    draw([(0.14, 0.06), (0.23, 0.15)])
    draw([(0.13, 0.24), (0.22, 0.34)])
    draw([(0.22, 0.24), (0.13, 0.34)])
    checkpoint(
        "cancel, pause, retained undo only after opting in, revoked playback removed"
    )
    field("书写模式").select_option(label="独立训练")
    for n, x in enumerate(["(x+1)^2", "x^2+1"], 1):
        hit("第" + str(n) + "行")
        hit("推导")
        field("这步算式").fill(x)
        hit("确认这行文字")
        wait()
    field("指着这里想问什么").fill("这里少了哪一项")
    expect(p.locator(".inkpad-hint")).to_have_count(0)
    hit("交卷并试算")
    see("找到一处不相等")
    see("代入 x = 1")
    wait()
    p.reload(wait_until="networkidle")
    see("第一处试算不等")
    expect(field("指着这里想问什么")).to_have_value("这里少了哪一项")
    layout("proof")
    hit("重新作答")
    field("看不清").check()
    hit("交卷并试算")
    see("先核对这一行")
    expect(p.get_by_text("代入 x = 1", exact=False)).to_have_count(0)
    field("书写模式").select_option(label="边写边查")
    hit("识别或补拍局部")
    field("补拍局部").set_input_files(app.out / "leaf.png")
    expect(p.locator("dialog .markable")).to_be_visible()
    field("校正后文字").fill("x^2+2*x+1")
    hit("确认并替换这行")
    see("本次试算未见差异")
    hit("圈这里")
    draw([(0.07, 0.04), (0.66, 0.39)])
    see("这里已有标记")
    hit("回到标记 2 · 推导")
    expect(field("这步算式")).to_have_value("x^2+2*x+1")
    hit("重绑")
    hit("第3行")
    expect(app.btn("确认这行文字")).to_be_enabled()
    hit("确认这行文字")
    wait()
    checkpoint(
        "independent before hand-in, no guess for obscured equation, recheck from supplementary image, overlap and rebind"
    )
    hit("添一页草稿")
    hit("第1行")
    hit("现场观察")
    field("本人确认的对象").select_option(label="桥梁")
    field("直接看见或听见的").fill("从侧面能数到 3 座桥墩")
    field("我的猜想").fill("可能是连续梁")
    field("观察角度").select_option(label="建筑史")
    expect(field("我的猜想")).to_have_value("")
    field("直接看见或听见的").fill("刻有施工年份")
    wait()
    layout("inspect")
    p.reload(wait_until="networkidle")
    expect(field("直接看见或听见的")).to_have_value("刻有施工年份")
    field("观察角度").select_option(label="结构受力")
    expect(field("我的猜想")).to_have_value("可能是连续梁")
    hit("上一页草稿")
    expect(field("这步算式")).to_have_value("(x+1)^2")
    assert not posts, posts
    checkpoint(
        "two-page local drawing, same spot from multiple disciplines, facts and hypotheses separate, 8 layouts, no upload"
    )
    hit("下一页草稿")
    hit("添一页草稿")
    field("书写模式").select_option(label="静默记录")
    hit("第1行")
    hit("推导")
    hit("识别或补拍局部")
    field("校正后文字").fill("(x+1)^2\nx^2+1")
    expect(app.btn("确认并替换这行")).to_be_disabled()
    hit("拆成 2 行待核")
    expect(field("这步算式")).to_have_value("(x+1)^2")
    hit("确认这行文字")
    wait()
    hit("标记 5 · 推导")
    hit("确认这行文字")
    wait()
    expect(p.locator(".inkpad-hint")).to_have_count(0)
    field("书写模式").select_option(label="边写边查")
    see("交叉乘出来的项")
    hit("这两行无需相等")
    see("这两行分开记录")
    hit("恢复相邻试算")
    see("找到一处不相等")
    field("书写模式").select_option(label="独立训练")
    expect(p.locator(".inkpad-hint")).to_have_count(0)
    hit("交卷并试算")
    see("首次交卷")
    field("书写模式").select_option(label="边写边查")
    hit("只改这一步")
    field("修正后这一行").fill("x^2+2*x+1")
    hit("确认改字并复核")
    see("本次试算未见差异")
    field("书写模式").select_option(label="独立训练")
    hit("交卷并试算")
    wait()
    p.reload(wait_until="networkidle")
    expect(p.locator(".inkpad-pair").last).to_contain_text("x^2+1")
    expect(p.locator(".inkpad-pair").last).to_contain_text("x^2+2*x+1")
    layout("resubmitted")
    field("书写模式").select_option(label="边写边查")
    hit("第2行")
    hit("分录")
    field("本笔分录").fill("借 库存商品 120.01\n贷 银行存款 120.00")
    hit("拆成 2 行待核")
    hit("确认这行文字")
    wait()
    hit("标记 7 · 分录")
    hit("确认这行文字")
    see("相差 0.01 元")
    hit("只改这一步")
    field("修正后这一行").fill("贷 银行存款 120.01")
    hit("确认改字并复核")
    see("借贷合计相等")
    layout("ledger")
    assert not posts, posts
    checkpoint("split and verify, refuse a comparison, one-line correction, initial vs resubmitted, exact cents")
    goto("capture")
    app.inputfile(app.out / "leaf.png")
    hit("识别本页")
    expect(field("材料原文")).to_have_value(re.compile(".*叶片", re.S), timeout=60000)
    field("我的疑问").fill("保卫细胞在哪里？")
    hit("保存并继续学习")
    hit("在原页标注与推导")
    expect(canvas).to_be_visible()
    hit("圈这里")
    draw([(0.036, 0.332), (0.753, 0.505)])
    hit("识别或补拍局部")
    hit("本机识别这一处")
    expect(field("校正后文字")).to_have_value(re.compile(".*叶片", re.S), timeout=60000)
    assert "915" not in field("校正后文字").input_value()
    field("校正后文字").fill("气孔关闭时，叶片水分散失减慢。")
    hit("确认并替换这行")
    wait()
    p.reload(wait_until="networkidle")
    expect(canvas).to_be_visible()
    hit("识别或补拍局部")
    expect(field("选中的原位置")).to_be_visible()
    p.keyboard.press("Escape")
    hit("另存并用本机提示")
    see("本人选取 · S1")
    expect(p.locator(".guide-original")).to_contain_text("气孔关闭时")
    field("辅导问题").fill("为什么会减少水分散失？")
    expect(field("辅导问题")).to_have_value("为什么会减少水分散失？")
    assert not posts, posts
    checkpoint(
        "original photo crop transcribed on-device, correction and reopen, only the chosen line enters the local tutor"
    )
