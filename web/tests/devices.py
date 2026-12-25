import re

from playwright.sync_api import expect
from web_harness import checkpoint, scenario

with scenario("devices") as app:
    ctx = app.browser.new_context(
        viewport={"width": 1280, "height": 864},
        timezone_id="Asia/Shanghai",
        accept_downloads=True,
    )
    app.page = app.newtab(ctx)
    app.goto("settings")
    app.page.evaluate("navigator.serviceWorker.ready.then(reg=>reg.scope)")
    if app.btn("准备离线包").is_visible():
        app.hit("准备离线包")
    expect(
        app.page.get_by_text("当前版本的页面、OCR 和 PDF 资源", exact=False)
    ).to_be_visible(timeout=180000)
    app.page.reload(wait_until="networkidle")
    ctx.set_offline(True)
    app.page.reload(wait_until="networkidle")
    app.see("离线使用中")
    app.goto("capture")
    app.inputfile(app.out / "leaf.png")
    for _ in range(4):
        image = app.page.locator(".paperbox img")
        expect(image).to_be_visible()
        prior = image.get_attribute("src")
        app.hit("旋转")
        expect(image).to_be_visible()
        expect(image).not_to_have_attribute("src", prior)
    app.drag(0.036, 0.332, 0.753, 0.505)
    app.hit("识别选区")
    expect(app.field("材料原文")).to_have_value(re.compile("叶片"), timeout=60000)
    app.drag(0.036, 0.63, 0.8, 0.785)
    app.see("2 处圈选")
    app.hit("遮挡")
    app.field("我的疑问").fill("请复述图中的两处信息")
    app.hit("保存并继续学习")
    app.hit("先自己试试")
    expect(app.page.locator(".covered")).to_have_count(2)
    app.field("我的答案").fill("气孔关闭影响水分散失。")
    app.hit("提交作答")
    expect(app.page.locator(".highlight")).to_have_count(2)
    app.goto("capture")
    app.inputfile(app.out / "lecture.pdf")
    app.see("第 1 / 2 页")
    app.hit("下一页")
    app.see("第 2 / 2 页")
    app.hit("提取本页文字")
    app.field("我的疑问").fill("离线 PDF 练习")
    app.hit("保存并继续学习")
    app.see("疑问详情")
    app.see("第 2 / 2 页")
    checkpoint("offline reload, 4 rotations, OCR, two covered regions, PDF second page")
    ctx.set_offline(False)
    # Edge can leave an unhandled microphone prompt pending in headless mode.
    ctx.grant_permissions([])
    app.goto("record")
    app.page.get_by_role("checkbox").check()
    app.hit("开始录课")
    app.see("无法使用麦克风")
    app.hit("不录音，只记问题")
    app.see("选择相册或文件")
    checkpoint("microphone denied and fallback")
    ctx.clear_permissions()
    ctx.grant_permissions(["microphone"])
    app.goto("record")
    app.page.get_by_role("checkbox").check()
    app.hit("开始录课")
    app.see("正在录制")
    app.field("用自己的话标记").fill("这一段希望课后回听")
    app.hit("刚刚没听懂")
    app.see("保存后可回听")
    app.page.locator('[aria-label^="撤销 "][aria-label$=" 的标记"]').click()
    app.see("已撤销这处标记")
    expect(app.field("用自己的话标记")).to_have_value("这一段希望课后回听")
    app.hit("刚刚没听懂")
    app.hit("暂停")
    expect(app.btn("刚刚没听懂")).to_be_disabled()
    app.hit("继续录制")
    expect(app.page.locator(".clockbox strong")).not_to_have_text("00:00")
    app.hit("刚刚没听懂")
    app.page.set_viewport_size({"width": 390, "height": 844})
    for _ in range(10):
        app.hit("刚刚没听懂")
    for by in (18000, -18000):
        app.page.mouse.wheel(0, by)
        app.page.wait_for_timeout(260)
        for title in ("刚刚没听懂", "暂停", "结束录课"):
            button = app.btn(title)
            expect(button).to_be_in_viewport()
            box = button.bounding_box()
            assert (
                box["y"] + box["height"]
                < app.page.locator(".bottom").bounding_box()["y"]
            )
    app.page.set_viewport_size({"width": 1280, "height": 864})
    app.hit("结束录课")
    app.hit("结束录音")
    app.hit("保存到资料库")
    app.see("从标记开始")
    expect(app.page.locator("audio")).to_have_count(1)
    app.page.reload(wait_until="networkidle")
    app.hit("从标记开始")
    expect(app.page.locator("audio")).to_have_js_property("readyState", 4)
    app.shot("audio")
    checkpoint(
        "simulated microphone, pause/resume, markers, encrypted-backup eligible audio blob and playback"
    )
    app.goto()
    app.page.locator(".sw1-more > summary").click()
    app.field("随手记下疑问").fill("能否解释屏蔽效应？")
    app.see("已存本机草稿")
    app.page.reload(wait_until="networkidle")
    expect(app.field("随手记下疑问")).to_have_value("能否解释屏蔽效应？")
    app.hit("保存疑问")
    app.see("疑问详情")
    app.hit("固定到今日")
    app.see("已固定在今日")
    app.goto()
    app.see("能否解释屏蔽效应？")
    app.page.keyboard.press("Control+k")
    app.field("输入搜索内容").fill("屏蔽")
    expect(app.page.locator("dialog .itemrow")).to_have_count(1)
    app.hit("关闭")
    checkpoint("autosave, pin and global search")
    app.page.close()
    mobile = app.browser.new_context(
        viewport={"width": 393, "height": 852}, is_mobile=True, has_touch=True
    )
    app.page = app.newtab(mobile)
    app.goto()
    app.shot("phone")
    app.hit("拍题或导入")
    app.inputfile(
        {
            "name": "演示.txt",
            "mimeType": "text/plain",
            "buffer": "太阳按光谱分型。".encode(),
        }
    )
    expect(app.field("材料原文")).to_have_value("太阳按光谱分型。")
    app.field("我的疑问").fill("恒星分类")
    app.hit("保存并继续学习")
    app.see("疑问详情")
    app.hit("先自己试试")
    app.field("我的答案").fill("按光谱")
    app.hit("提交作答")
    app.see("作答反馈")
    app.hit("回到疑问")
    app.see("作答记录")
    checkpoint("mobile import to answer")
    for width in [320, 375, 393, 728, 880, 960, 1100, 1440]:
        app.page.set_viewport_size({"width": width, "height": 844})
        for url in [
            "today",
            "capture",
            "library",
            "review",
            "settings",
            "record",
            "examples",
            "examples/ratio",
            "examples/history",
            "activity",
        ]:
            app.page.goto(app.base + "#/" + url)
            expect(app.page.locator("main h1")).to_be_visible()
            expect(app.page.locator(".boot")).to_have_count(0)
            app.page.evaluate(
                "new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)))"
            )
            overflow = app.page.evaluate(
                "document.documentElement.scrollWidth-window.innerWidth"
            )
            assert overflow <= 1, (url, width, overflow)
    checkpoint("80 responsive route/viewport checks")
