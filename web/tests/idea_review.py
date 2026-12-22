"""Invite a peer to comment only on chosen fields. Retiring the idea closes the room."""
import re
import secrets

from playwright.sync_api import expect
from idea_setup import ideas
from studio_service import studio, StudioUser, layout
from web_harness import checkpoint, scenario

with scenario("idea-review") as app, studio(app.base) as (endpoint, regcode):
    app.redact = True
    user = StudioUser(app, endpoint, regcode)
    a = user.client("teamwriter", "编者", "电脑", width=390)
    b = user.client("teammate", "合作者", "手机", width=320)
    app.page = a
    hit, field, see = app.hit, app.field, app.see
    bodies = []
    a.on("request", lambda r: bodies.append(r.post_data_json)
         if r.method == "POST" and r.url.endswith("/studio/v1") else None)
    mark = secrets.token_hex(3)
    title = "入口标识"
    tab = ideas(app, mark)
    field("想法作者").fill("个人署名" + mark)
    field("候选方向").fill(title)
    field("已有工作").fill("旧研究" + mark)
    field("差异假设").fill("减少排队" + mark)
    field("可能的反例").fill("雷雨" + mark)
    field("最小验证").fill("同一时段\n分组计时")
    field("需要的资源").fill("备用灯箱" + mark)
    field("依据 1的关系").select_option(label="支持")
    field("当前选择").select_option(label="选为课题")
    field("保留或淘汰理由").fill("可现场比对" + mark)
    hit("保留并转入正文")
    expect(field("段落标题")).to_have_value(title)
    tab("想法")
    author_page = a.url
    a.locator(".ms-decision summary").first.click()
    hit("请小组评议这个课题")
    options = a.locator(".ms-decision").get_by_role("checkbox")
    expect(options).to_have_count(4)
    for item in options.all():
        expect(item).not_to_be_checked()
    expect(app.btn("预览选中内容")).to_have_count(0)
    field("分享候选方向").check()
    hit("收起分享选项")
    hit("请小组评议这个课题")
    expect(field("分享候选方向")).not_to_be_checked()
    field("分享候选方向").check()
    field("分享最小验证").check()
    hit("预览选中内容")
    expected = "候选方向　入口标识 / 最小验证　同一时段 分组计时"
    expect(a.get_by_role("dialog").locator("blockquote")).to_have_text(expected)
    expect(a.get_by_role("dialog")).not_to_contain_text(mark)
    expect(app.btn("只发布这一段")).to_be_disabled()
    a.get_by_role("checkbox", name=re.compile("我有权发布本段")).check()
    hit("只发布这一段")
    see("仅限确认的这一段")
    created = [r for r in bodies if r.get("action") == "createDiscussion"]
    assert len(created) == 1
    assert set(created[0]) == {"action", "body", "room", "days", "discussionOnly", "mode"}
    assert created[0]["body"] == expected and created[0]["discussionOnly"] and created[0]["days"] == 1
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
    assert title not in b.locator("body").inner_text()
    hit("核对无误，申请加入")
    see("等待对方核对")
    assert title not in b.locator("body").inner_text()
    app.page = a
    hit("刷新房间")
    see("申请加入")
    hit("确认加入")
    see("移出成员")
    hit("生成短时邀请码")
    other = a.locator(".studio-code").inner_text()
    app.page = b
    hit("刷新列表")
    b.locator(".studio-entry").filter(has_text="单段评议").click()
    see("同一时段")
    assert mark not in b.locator("body").inner_text()
    field("我的批注").fill("能控制入馆人数吗？")
    hit("提交批注")
    see("仅讨论")
    layout(app, "idea-comment")
    checkpoint("selected fields only, previous ideas, author, rationale, sources, counterexample excluded")
    app.page = a
    hit("单段评议")
    hit("刷新房间")
    see("能控制入馆人数吗")
    a.goto(author_page)
    a.locator(".ms-decision summary").first.click()
    hit("在此基础上修订")
    field("当前选择").select_option(label="暂时淘汰")
    field("保留或淘汰理由").fill("场地不可用")
    hit("记录这次判断")
    see("暂时淘汰 · 入口标识")
    expect(app.btn("请小组评议这个课题")).to_have_count(0)
    expect(a.get_by_text("已关闭受影响的", exact=False).first).to_be_visible(timeout=12000)
    app.page = b
    if app.btn("刷新房间").count():
        hit("刷新房间")
    see("无权访问")
    assert title not in b.locator("body").inner_text()
    hit("返回共读室")
    hit("刷新列表")
    expect(b.locator(".studio-entry")).to_have_count(0)
    field("共读邀请码").fill(other)
    hit("先看邀请范围")
    see("无权访问")
    checkpoint("retiring a selected topic revokes discussion and unused invite")
    a.context.close()
    b.context.close()
