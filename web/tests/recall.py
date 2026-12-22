from web_harness import scenario, checkpoint
from playwright.sync_api import expect

with scenario("recall") as app:
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844},
        is_mobile=True,
        has_touch=True,
        accept_downloads=True,
    )
    app.page = p = app.newtab(ctx)
    writes = []
    ctx.on(
        "request",
        lambda req: (
            writes.append(req.url) if req.method not in ("GET", "HEAD") else None
        ),
    )
    hit, field, see, goto = app.hit, app.field, app.see, app.goto
    goto("capture")
    app.wait_offline_ready()
    ctx.set_offline(True)
    for i, (title, count) in enumerate(
        [("北区走访", 32), ("南区回访", 37), ("学生复印件", 32), ("保密访谈", 38)]
    ):
        if i:
            goto("capture")
        field("材料原文").fill(f"受访者姓名暂不公开。试点样本量为{count}人。名单待查。")
        field("我的疑问").fill(title)
        field("仅在本机学习，禁止发送给 AI").set_checked(i == 3)
        hit("保存并继续学习")
        p.wait_for_url("**/#/item/*")
    goto("library")
    hit("跨资料找原句 · 问旧笔记")
    field("找回原句").fill("样本量")
    hit("查找")
    see("同句共 2 处")
    expect(p.locator(".rf")).not_to_contain_text("保密访谈")
    p.locator(".rf-result .rf-line").filter(has_text="南区回访").click()
    expect(p.locator("dialog mark")).to_have_text("试点样本量为37人。")
    hit("打开本人原件")
    p.wait_for_url("**/#/item/*")
    goto("recall")
    hit("同文核对")
    see("1 组相同正文")
    see("相似材料，哪里改了？")
    pair=p.locator(".near-match")
    expect(pair).to_have_count(1)
    expect(pair).to_contain_text("第 2 句 · 试点样本量为32人。")
    expect(pair).to_contain_text("第 2 句 · 试点样本量为37人。")
    expect(pair).not_to_contain_text("38人")
    expect(p.locator(".rf")).not_to_contain_text("保密访谈")
    field("在相似材料中筛选").fill("南区")
    expect(pair).to_have_count(0)
    field("在相似材料中筛选").fill("")
    expect(pair).to_have_count(1)
    pair.scroll_into_view_if_needed()
    app.shot("changed")
    checkpoint(
        "4 original sources, protected one hidden, two identical + one different, jump to S2"
    )
    hit("问旧笔记")
    for i, title in enumerate(["北区走访", "南区回访"]):
        if i:
            p.locator(".rf-history .rf-line").click()
        p.locator(".rf-grant").filter(has_text=title).get_by_role(
            "button", name="选句授权"
        ).click()
        p.locator(".rf-pick").filter(has_text="试点样本").click()
        hit("仅授权选中 1 句")
        expect(p.locator("dialog[open]")).to_have_count(0)
    p.reload(wait_until="networkidle")
    hit("问旧笔记")
    field("问当时的记录").fill("我今天怎么记的样本量？")
    hit("查原句")
    see("数字有差异")
    expect(p.locator(".rf-result")).to_have_count(2)
    expect(p.locator(".rf")).not_to_contain_text("名单待查")
    for w in [320, 390, 768, 1280]:
        p.set_viewport_size({"width": w, "height": 844})
        p.evaluate('document.documentElement.style.fontSize="20px"')
        assert p.evaluate("document.documentElement.scrollWidth") <= w, w
    p.set_viewport_size({"width": 390, "height": 844})
    p.evaluate('document.documentElement.style.fontSize=""')
    app.btn("摘录").first.click()
    hit("摘录")
    hit("预览摘录 · 2 句")
    with p.expect_download() as dl:
        hit("核对授权并导出 TXT")
    body = dl.value.path().read_text(encoding="utf-8-sig")
    assert all(x in body for x in ["32人", "37人", "原文 S2"]) and all(
        x not in body for x in ["38人", "姓名", "名单待查", "复印件"]
    )
    hit("预览摘录 · 2 句")
    t = app.newtab(ctx)
    t.goto(app.base + "#/recall", wait_until="networkidle")
    t.get_by_role("button", name="问旧笔记").click()
    t.locator(".rf-history .rf-line").click()
    t.get_by_role("button", name="撤回 北区走访").click()
    see("刷新再查")
    expect(p.locator("dialog[open]")).to_have_count(0)
    t.close()
    hit("刷新再查")
    hit("问旧笔记")
    field("问当时的记录").fill("样本量")
    hit("查原句")
    expect(p.locator(".rf-result")).to_have_count(1)
    expect(p.locator(".rf-result")).to_contain_text("37人")
    assert not writes
    checkpoint(
        "2 explicit S2 grants, disagreement, 4 widths, TXT verified, second-tab revocation closes preview, no upload"
    )
    ctx.close()
