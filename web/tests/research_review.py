"""Two disposable accounts, three new sources, one author-approved paragraph, actual revocation."""
import re
import json
import os
import secrets
from zipfile import ZipFile

from playwright.sync_api import expect
from studio_service import studio, StudioUser, layout
from web_harness import checkpoint, scenario

with scenario("research-review") as app, studio(app.base) as (endpoint, regcode):
    app.redact = True
    user = StudioUser(app, endpoint, regcode)
    a = user.client("paperwriter", "编者", "电脑", width=390)
    b = user.client("campusguest", "校外同学", "手机", width=320)
    app.page = a
    hit, field, see = app.hit, app.field, app.see
    bodies = []
    a.on("request", lambda r: bodies.append(r.post_data_json)
         if r.method == "POST" and r.url.endswith("/studio/v1") else None)
    mark = secrets.token_hex(3)
    title = "校内预约调研" + mark
    private = "私下提醒" + mark
    source = "受访者编号" + mark
    source_title = '采访登记册' + secrets.token_hex(8) + mark
    passage = "两份校报转述同一调查。\n另有访谈提到排队，尚不足以估计整体比例。"
    app.goto("projects")
    a.locator(".project-options button").filter(has_text="对照原句").click()
    hit("补充研究信息")
    field("想弄清的问题").fill(title)
    hit("导入两篇原文")
    for tag, text in (("甲", "据《夜读简报》，2025年问卷调查样本为240人，预约率同比上升。"),
                      ("乙", "根据《夜读简报》，2025年预约率同比上升。")):
        field("材料" + tag + "标题").fill("内部校报" + tag + mark)
        field("材料" + tag + "正文").fill(text)
    hit("放入对读区")

    def quote(i):
        a.locator(".original-page").nth(i).locator(".column-text button").first.tap()

    quote(0)
    quote(1)
    field("共同出处").fill("夜读简报")
    hit("标为同源并保存")
    hit("加原文")
    field("材料甲标题").fill(source_title)
    field("材料甲正文").fill(source + "，访谈中有人提到晚间仍需排队。")
    hit("放入对读区")
    quote(2)
    hit("实测记录")
    field("出处或受访者").fill("独立走访")
    hit("单独列为证据")
    see("3 条依据 · 2 个已标出处")
    hit("研究与写作")

    def tab(name):
        a.get_by_role("navigation", name="研究工具").get_by_role(
            "button", name=name, exact=True
        ).click()

    tab("正文")
    field("本人署名").fill("个人署名" + mark)
    field("本段正文").fill(passage)
    field("口头讲解").fill("仅在答辩时讲" + mark)
    for n in range(1, 4):
        field("依据 " + str(n) + "的关系").select_option(label="支持")
    hit("加一段")
    field("段落标题").fill("待核补充")
    field("本段正文").fill(private)
    field("依据 1的关系").select_option(label="支持")
    tab("版本")
    field("这次改动").fill("留作内部核对" + mark)
    hit("保留为第 1 版")
    see("与当前草稿对照")
    tab("检查与导出")
    for help in ("同伴协作", "独立完成"):
        hit("记本人贡献")
        expect(app.btn("记入成长档案")).to_be_disabled()
        hit("梳理引用关系")
        hit(help)
        expect(a.get_by_role("dialog")).not_to_contain_text(mark)
        a.get_by_role("checkbox", name=re.compile("确认为本人贡献")).check()
        hit("记入成长档案")
        expect(a.get_by_role("dialog")).to_have_count(0)
    tab("正文")
    hit("编辑第 2 段")
    field("本段正文").fill(private + " · 仅工作稿")
    expect(a.locator(".project-heading,.ms h1").first).to_be_visible()
    see("已存本机")
    tab("检查与导出")
    expect(app.btn("邀请评议第 2 段")).to_be_disabled()
    paper_url = a.url
    hit("邀请评议第 1 段")
    expect(app.btn("只发布这一段")).to_be_disabled()
    expect(a.get_by_role("dialog")).not_to_contain_text(mark)
    a.get_by_role("checkbox", name=re.compile("我有权发布本段")).check()
    hit("只发布这一段")
    see("仅限确认的这一段")
    created = [r for r in bodies if r.get("action") == "createDiscussion"]
    assert len(created) == 1
    assert set(created[0]) == {"action", "body", "room", "days", "discussionOnly", "mode"}
    assert created[0]["body"] == passage.replace("\n", " ") and created[0]["discussionOnly"]
    assert all(mark not in str(r) for r in bodies)
    assert mark not in a.evaluate("JSON.stringify(localStorage)")
    hit("成员与邀请")
    field("新成员权限").select_option(label="仅批注此段")
    hit("生成短时邀请码")
    key = a.locator(".studio-code").inner_text()
    app.page = b
    field("共读邀请码").fill(key)
    hit("先看邀请范围")
    see("仅批注此段")
    assert "两份校报" not in b.locator("body").inner_text()
    hit("核对无误，申请加入")
    see("等待对方核对")
    assert "两份校报" not in b.locator("body").inner_text()
    app.page = a
    hit("刷新房间")
    see("申请加入")
    hit("确认加入")
    see("移出成员")
    hit("生成短时邀请码")
    unused = a.locator(".studio-code").inner_text()
    app.page = b
    hit("刷新列表")
    b.locator(".studio-entry").filter(has_text="单段评议").click()
    see("两份校报")
    assert mark not in b.locator("body").inner_text()
    expect(app.btn("分工")).to_have_count(0)
    expect(app.btn("共同稿")).to_have_count(0)
    expect(b.get_by_text("同意署名并入", exact=False)).to_have_count(0)
    field("我的批注").fill("能否对照同一周的晚间预约？")
    hit("提交批注")
    see("仅讨论")
    layout(app, "discussion")
    checkpoint("single selected body, no draft/source/title/notes; two-party approval, only comments")
    app.page = a
    hit("单段评议")
    hit("刷新房间")
    see("同一周的晚间预约")
    stale = None
    stale_files = []
    if os.getenv("SHIWEN_REVIEW_STALE") == "yes":
        stale = app.newtab(a.context)
        stale.on("download", lambda d: stale_files.append(d.suggested_filename))
        stale.goto(app.base + "#/portfolio", wait_until="networkidle")
        old = stale.locator(".folio-leaf").filter(has_text="第 1 段")
        old.get_by_role("checkbox").check()
        stale.get_by_role("button", name="预览所选 1 条", exact=True).click()
        expect(stale.get_by_role("dialog")).to_contain_text("第 1 段")
        stale.get_by_label("简历节选", exact=False).uncheck()
        a.bring_to_front()
    external = os.getenv("SHIWEN_REVIEW_LIBRARY") == "yes"
    offline = os.getenv("SHIWEN_REVIEW_OFFLINE") == "yes"
    if external:
        app.goto("recall")
        field("找回原句").fill(source)
        hit("查找")
        a.locator(".rf-result .rf-line").filter(has_text="采访登记册").first.click()
        hit("打开本人原件")
        hit("管理")
    else:
        a.goto(paper_url)
        tab("对照")
        hit("核对依据 3")
    if offline:
        a.context.set_offline(True)
    if external:
        hit("设为仅本机，禁止发送给 AI")
    else:
        hit("撤回引用并归档原文")
        see("原件受限、变更或已撤回")
    if offline:
        see("在线评议尚未确认关闭")
        app.page = b
        hit("刷新房间")
        see("两份校报")
        app.page = a
        if external:
            # Simulate closing an offline tab, then signing in to a different account.
            a.reload()
            a.context.set_offline(False)
            app.goto("studio")
            other = StudioUser(app, endpoint, regcode)
            other.login("anotherwriter", "另一作者", "备用电脑", True)
            hit("刷新列表")
            expect(a.locator(".studio-entry")).to_have_count(0)
            app.page = b
            hit("刷新房间")
            see("两份校报")
            app.page = a
            a.reload()
            user.login("paperwriter", "编者", "电脑", False)
            checkpoint("offline receipt survived reload and remained inactive under a different account")
        else:
            a.context.set_offline(False)
            app.goto("studio")
        see("已关闭受影响的")
        a.goto(paper_url)
        checkpoint("owner offline explicitly pending; online revisit closed author-owned room")
    else:
        expect(a.get_by_text("已关闭受影响的", exact=False).first).to_be_visible(timeout=12000)
        if external:
            a.goto(paper_url)
            checkpoint("source restriction outside the manuscript closed the affected discussion")
    tab("检查与导出")
    expect(app.btn("预览可编辑 PPT")).to_be_disabled()
    expect(app.btn("邀请评议第 1 段")).to_be_disabled()
    a.get_by_role("checkbox", name="导出第 1 段").uncheck()
    expect(app.btn("预览报告")).to_be_enabled()
    restricted = (source_title, "采访登记册", source, "访谈中有人提到", "独立走访",
                  "仅在答辩时讲", "两份校报转述", "访谈提到排队", "尚不足以估计")
    for trigger, save, suffix in (
        ("预览报告", "下载报告", "txt"),
        ("预览演示", "下载离线演示", "html"),
        ("预览可编辑 PPT", "下载可编辑 PPT", "pptx"),
    ):
        hit(trigger)
        a.get_by_role("checkbox", name="我已核实内容、引用权限和署名").check()
        with a.expect_download(timeout=35000) as item:
            hit(save)
        target = app.out / ("retained." + suffix)
        item.value.save_as(target)
        content = target.read_bytes()
        if suffix == "pptx":
            # Scan every payload and member name, including notes, metadata and relationships.
            with ZipFile(target) as package:
                assert any("notesSlides/" in name for name in package.namelist())
                content = b"\n".join(name.encode() + package.read(name) for name in package.namelist())
        assert private.encode() in content and "内部校报甲".encode() in content
        for value in restricted:
            assert value not in item.value.suggested_filename
            assert value.encode() not in content and value.encode("utf-16le") not in content
    checkpoint("withdrawn source, title, study details and notes absent from report, offline slides and all PPTX members")
    tab("正文")
    hit("编辑第 2 段")
    expect(field("本段正文")).to_have_value(private + " · 仅工作稿")
    if stale:
        stale.bring_to_front()
        download = stale.get_by_role("button", name="下载个人档案", exact=True)
        if download.is_visible():
            download.click()
            expect(stale.get_by_text("资料或贡献记录已变化", exact=False)).to_be_visible()
        expect(stale.get_by_role("dialog")).to_have_count(0)
        assert not stale_files
        stale.close()
        a.bring_to_front()
        checkpoint("another tab opened a portfolio preview before withdrawal, but cannot download the stale proof")
    app.goto("portfolio")
    see("共 2 条 · 可选 1 条")
    disabled = a.locator(".folio-leaf").filter(has_text="第 1 段")
    active = a.locator(".folio-leaf").filter(has_text="第 2 段")
    expect(disabled.get_by_role("checkbox")).to_be_disabled()
    active.get_by_role("checkbox").check()
    hit("预览所选 1 条")
    expect(a.get_by_role("dialog")).not_to_contain_text(mark)
    for resume in (True, False):
        a.get_by_label("简历节选", exact=False).set_checked(resume)
        with a.expect_download() as exported:
            hit("导出文字")
        text = exported.value.path().read_text(encoding="utf8")
        assert "第 2 段" in text
        assert all(x not in text for x in [*restricted, mark, "第 1 段", "仅工作稿", "私下提醒"])
    with a.expect_download() as saved:
        hit("下载个人档案")
    name = app.out / "contribution.swfolio"
    saved.value.save_as(name)
    raw = name.read_text(encoding="utf8")
    assert all(x not in raw for x in [*restricted, mark, "夜读简报", "资料", "两份校报", "采访", "受访者", "同伴协作", "仅工作稿", "私下提醒", "受限"])
    unpacked = json.loads(raw)
    assert len(unpacked["works"]) == 1 and unpacked["works"][0]["help"] == "独立完成"
    assert "ref" not in unpacked["works"][0]
    app.page = b
    if app.btn("刷新房间").count():
        hit("刷新房间")
    see("无权访问")
    assert "两份校报" not in b.locator("body").inner_text()
    hit("返回共读室")
    hit("刷新列表")
    expect(b.locator(".studio-entry")).to_have_count(0)
    field("共读邀请码").fill(unused)
    hit("先看邀请范围")
    see("无权访问")
    checkpoint("withdrawn interview closes old room and unused invite, independent paragraph and private draft survive")
    app.goto("portfolio")
    field("选择档案文件").set_input_files(name)
    hit("确认导入档案")
    see("导入记录")
    field("选择档案文件").set_input_files(name)
    see("可添加 0 条")
    checkpoint("archive invalidates linked claim, independent statement anonymized, reimport blocked pending user verification, duplicate ignored")
    a.context.close()
    b.context.close()
