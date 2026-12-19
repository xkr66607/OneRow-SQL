from web_harness import scenario, checkpoint
from studio_service import studio, StudioUser, layout
from playwright.sync_api import expect
import re

with scenario("pad_sync") as app, studio(app.base) as (endpoint, regcode):
    user = StudioUser(app, endpoint, regcode)
    app.redact = True
    hit, field, see = app.hit, app.field, app.see
    a = user.client("studio21", "林同学", "电脑", width=1280)
    logged = []

    def capture(req):
        if req.method == "POST":
            logged.append(req.post_data)

    a.on("request", capture)
    hit("私人接力")
    hit("生成个人恢复码")
    key = a.locator(".studio-code").inner_text()
    field("再次输入已保存的恢复码").fill(key)
    hit("验证并启用")
    hit("新建接力稿")
    title = "湿地采样 12 月"
    line = "第 31 个采样点重复取样"
    field("接力稿标题").fill(title)
    field("所选原句").fill(line)
    field("我的接力笔记").fill("补对照点")
    hit("同步此稿")
    see("已同步第 1 版")
    b = user.client("studio21", "林同学", "平板", False)
    b.on("request", capture)
    hit("私人接力")
    field("输入恢复码").fill("a" * 43)
    hit("解锁接力稿")
    see("无法解锁")
    field("输入恢复码").fill(key)
    hit("解锁接力稿")
    b.locator(".studio-entry").filter(has_text=title).click()
    expect(field("所选原句")).to_have_value(line)
    b.context.set_offline(True)
    field("我的接力笔记").fill("补拍沉积层断面")
    see("本机草稿已加密保存")
    assert b.evaluate("!JSON.stringify(localStorage).includes('沉积层')")
    app.page = a
    field("我的接力笔记").fill("加测上游流速")
    field("下一步做什么").fill("校准流速仪")
    a.get_by_role("checkbox", name=re.compile("自动同步此稿")).check()
    see("已同步第 2 版")
    a.get_by_role("checkbox", name=re.compile("自动同步此稿")).uncheck()
    app.page = b
    b.get_by_role("checkbox", name=re.compile("自动同步此稿")).check()
    b.context.set_offline(False)
    see("另一台设备也做了修改")
    see("加测上游流速")
    expect(field("我的接力笔记")).to_have_value("补拍沉积层断面")
    layout(app, "choose")
    hit("把两份笔记并列")
    hit("采用对方接着做")
    hit("按当前输入结束核对")
    hit("同步此稿")
    see("已同步第 3 版")
    app.page = a
    hit("核对云端")
    see("已接上 平板")
    expect(field("我的接力笔记")).to_have_value("补拍沉积层断面\n\n加测上游流速")
    expect(field("下一步做什么")).to_have_value("校准流速仪")
    for value in [key, line, title, "上游流速", "校准流速仪", "补拍沉积层"]:
        assert all(value not in x for x in logged)
    checkpoint(
        "two independent devices, wrong recovery refused, encrypted offline draft, reconnect conflict, both kept, 4 layouts, no plaintext upload"
    )
    app.page = b
    b.context.set_offline(True)
    field("我的接力笔记").fill("补测前校准")
    see("本机草稿已加密保存")
    b.close()
    app.page = a
    hit("接力稿列表")
    hit("管理设备")
    see("平板")
    hit("终止登录")
    expect(a.get_by_text("平板", exact=True)).to_have_count(0)
    ctx = b.context
    ctx.set_offline(False)
    app.page = b = app.newtab(ctx)
    app.goto("studio")
    user.login("studio21", "林同学", "平板", False)
    hit("私人接力")
    field("输入恢复码").fill(key)
    hit("解锁接力稿")
    hit(title + " · 本机")
    expect(field("我的接力笔记")).to_have_value("补测前校准")
    app.page = a
    hit("更新清单")
    see("平板")
    hit("终止登录")
    expect(a.get_by_text("平板", exact=True)).to_have_count(0)
    app.page = b
    hit("同步此稿")
    see("本机登录已结束")
    app.page = a
    hit("私人接力")
    field("输入恢复码").fill(key)
    hit("解锁接力稿")
    a.locator(".studio-entry").filter(has_text=title).click()
    expect(field("我的接力笔记")).to_have_value("补拍沉积层断面\n\n加测上游流速")
    hit("删除这份云端稿")
    see("已同步 · 0")
    hit("账号")
    hit("申请注销账号")
    field("重新输入账号密码").fill(user.phrase)
    hit("确认永久注销")
    see("登录服务")
    checkpoint(
        "offline reload on paired tablet, device termination blocks upload, confirmed deletion and account erasure"
    )
