import json
from pathlib import Path
from web_harness import scenario, checkpoint
from playwright.sync_api import expect

tools = json.loads(
    (Path(__file__).resolve().parents[2] / "resources/tools.json").read_text(
        encoding="utf8"
    )
)
with scenario("tools") as app:
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True
    )
    app.page = p = app.newtab(ctx)
    hit, field, see, goto = app.hit, app.field, app.see, app.goto
    goto()
    app.wait_offline_ready()
    ctx.set_offline(True)
    p.locator(".mobilebrand").get_by_role("button", name="全部工具").click()
    expect(p.locator(".tool-open")).to_have_count(len(tools))
    for text, label in [
        ("学分", "选课与学分"),
        ("论文", "长文书架"),
        ("推导", "推导草稿"),
    ]:
        field("查找工具").fill(text)
        hit("固定到今日" + label)
        expect(app.btn("取消固定" + label)).to_be_visible()
    field("查找工具").fill("录音")
    hit("固定到今日录课堂")
    see("最多固定三个工具")
    goto()
    p.reload(wait_until="networkidle")
    expect(p.locator(".favs")).to_contain_text("长文书架")
    p.locator(".favs").get_by_text("推导草稿").click()
    see("草稿名称")
    p.keyboard.press("Escape")
    p.keyboard.press("Control+k")
    field("输入搜索内容").fill("时间冲突")
    p.locator(".quicktools").get_by_text("选课与学分").click()
    expect(p).to_have_url(app.base + "#/degree")
    checkpoint("pin limit, persistence, one action from Today, CTRL+K task search")
    for path in ["tools", "capture", "today"]:
        goto(path)
        p.wait_for_timeout(250)
        for w in [320, 390, 768, 1280]:
            p.set_viewport_size({"width": w, "height": 844})
            p.evaluate('document.documentElement.style.fontSize="20px"')
            assert p.evaluate("document.documentElement.scrollWidth") <= w, (path, w)
            for row in [".toolrow", ".mobilebrand", ".tool-leaf", ".favs"]:
                bad = p.locator(row).evaluate_all(
                    "a=>a.filter(e=>e.scrollWidth>e.clientWidth+2).map(e=>e.textContent)"
                )
                assert not bad, (w, path, row, bad[:1])
        p.evaluate('document.documentElement.style.fontSize=""')
    checkpoint("12 large text layouts, local toolbars and controls checked")
    for t in tools:
        goto("tools")
        p.locator(".tool-bands").get_by_role(
            "button", name=t["title"], exact=True
        ).click()
        expect(p).to_have_url(app.base + "#/" + t["route"])
        p.locator(".wrapmain h1").first.wait_for(timeout=7500)
        if t["route"] == "capture/ink":
            p.keyboard.press("Escape")
        assert not p.get_by_text("找不到安排", exact=False).count()
        p.wait_for_timeout(100)
    checkpoint("all " + str(len(tools)) + " tools reachable offline")
