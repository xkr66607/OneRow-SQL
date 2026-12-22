"""Test the photo workflow with an original bridge diagram, no network or private photo."""

from web_harness import scenario, checkpoint
from playwright.sync_api import expect

with scenario("field-lenses") as app:
    ctx = app.browser.new_context(viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True)
    sample = app.browser.new_page(viewport={"width": 640, "height": 360})
    sample.set_content("""<style>div {position:absolute; background:#35584e}</style>
    <div style="left:10px;top:120px;width:620px;height:25px"></div>
    <div style="left:110px;top:145px;width:25px;height:145px;box-shadow:200px 0 #35584e,400px 0 #35584e"></div>
    <div style="left:290px;top:122px;width:45px;height:21px;background:#963"></div>""")
    file = app.out / "bridge.png"
    sample.screenshot(path=file)
    sample.close()
    app.page = p = app.newtab(ctx)
    field, hit, see = app.field, app.hit, app.see
    uploads = []
    p.on("request", lambda r: uploads.append(r.method) if r.method not in ("GET", "HEAD") else None)
    app.goto("capture")
    app.wait_offline_ready()
    ctx.set_offline(True)
    app.inputfile(file)
    field("我的疑问").fill("桥面与支点")
    hit("保存并继续学习")
    hit("在原页标注与推导")
    canvas = field("连续书写画布")
    hit("圈这里")
    canvas.scroll_into_view_if_needed()
    box = canvas.bounding_box()
    p.mouse.move(box["x"] + .09 * box["width"], box["y"] + .25 * box["height"])
    p.mouse.down()
    p.mouse.move(box["x"] + .89 * box["width"], box["y"] + .82 * box["height"], steps=12)
    p.mouse.up()
    hit("现场观察")
    field("本人确认的对象").select_option(label="桥梁")
    seen = field("直接看见或听见的")
    guessed = field("我的猜想")
    pending = field("下次怎样核对")
    lens = field("观察角度")
    rows = [
        ("结构受力", "桥面下有三条竖线", "可能是三处支点", ""),
        ("材料", "中间有棕色覆盖层", "可能是补漆", "查养护记录"),
        ("建筑史", "", "", "查修缮记载"),
    ]
    for angle, fact, guess, check in rows:
        lens.select_option(label=angle)
        if angle == "材料":
            see("单张照片不能确认")
        for el, value in ((seen, fact), (guessed, guess), (pending, check)):
            expect(el).to_have_value("")
            if value:
                el.fill(value)
        see("已存本机")
    p.reload(wait_until="networkidle")
    for angle, fact, guess, check in reversed(rows):
        lens.select_option(label=angle)
        for el, value in ((seen, fact), (guessed, guess), (pending, check)):
            expect(el).to_have_value(value)
    hit("所有角度 · 3")
    expect(p.locator(".inkpad-fact")).to_have_count(3)
    expect(p.locator(".inkpad-fact").filter(has_text="可能")).to_have_count(0)
    assert not uploads, uploads
    checkpoint("new local bridge drawing, three lenses on one area, no inferred facts, original notes reopened offline")
