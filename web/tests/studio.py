from web_harness import scenario, checkpoint
from studio_service import studio, StudioUser, layout
from playwright.sync_api import expect
import re

with scenario("studio") as app, studio(app.base) as (endpoint, regcode):
    user = StudioUser(app, endpoint, regcode)
    app.redact = True
    hit, field, see = app.hit, app.field, app.see
    a = user.client("lake21", "林星", "电脑", width=1280)
    submissions = []
    a.on("request", lambda r: submissions.append(r.url) if r.method == "POST" else None)
    b = user.client("lake22", "叶子", "手机")
    b.on("request", lambda r: submissions.append(r.url) if r.method == "POST" else None)
    app.page = a
    hit("发起共读或分享")
    field("邀请标题").fill("温度计校准")
    field("来源与版本").fill("共同观察，第二天")
    secret = "升温到 48 度后读数没再变化"
    field("共读正文").fill(secret + "\n两组实验的探头型号不同。")
    a.get_by_role("checkbox", name=re.compile("我有权分享")).check()
    hit("创建共读室")
    see(secret)
    hit("成员与邀请")
    field("新成员权限").select_option("edit")
    hit("生成短时邀请码")
    ticket = a.locator(".studio-code").inner_text()
    app.page = b
    field("共读邀请码").fill(ticket)
    hit("先看邀请范围")
    see("读 2 段原文")
    assert secret not in b.locator("body").inner_text()
    hit("核对无误，申请加入")
    see("等待对方核对")
    assert secret not in b.locator("body").inner_text()
    hit("取消申请")
    see("申请已取消")
    expect(field("共读邀请码")).to_have_value("")
    field("共读邀请码").fill(ticket)
    hit("先看邀请范围")
    see("无权访问")
    hit("关闭提示")
    app.page = a
    hit("刷新房间")
    expect(a.locator(".studio-code")).to_have_count(0)
    hit("生成短时邀请码")
    ticket = a.locator(".studio-code").inner_text()
    app.page = b
    field("共读邀请码").fill(ticket)
    hit("先看邀请范围")
    hit("核对无误，申请加入")
    see("等待对方核对")
    app.page = a
    hit("刷新房间")
    see("申请加入")
    hit("确认加入")
    see("移出成员")
    hit("分工")
    field("新增分工").fill("分别测量两种探头的量程")
    hit("发布任务")
    see("待认领")
    app.page = b
    hit("刷新列表")
    b.locator(".studio-entry").filter(has_text="温度计校准").click()
    see(secret)
    url = b.url
    hit("分工")
    hit("认领")
    hit("我已完成")
    see("已完成 · 叶子")
    hit("对读")
    hit("不能推出")
    field("我的批注").fill("尚不能证明水温恒定")
    b.get_by_role("checkbox", name=re.compile("同意署名并入")).check()
    hit("提交批注")
    see("允许并入")
    hit("跨学科联系")
    field("类比依据").fill("像相机曝光过度时的亮度饱和")
    expect(app.btn("提交批注")).to_be_disabled()
    field("类比何时失效").fill("若传感器线性区未到上限，不能类推")
    hit("提交批注")
    see("仅讨论")
    layout(app, "paired")
    app.page = a
    hit("刷新房间")
    see("已完成 · 叶子")
    hit("对读")
    hit("署名并入")
    see("已并入")
    hit("共同稿")
    see("尚不能证明水温恒定")
    see("单独提出 · 叶子")
    see("没有合并意见的段落　2")
    assert "相机曝光过度" not in a.locator("body").inner_text()
    layout(app, "joint")
    checkpoint(
        "two real sessions, pending invitation cancelled before text, one attributed note, another nonretained, task credited"
    )
    hit("成员与邀请")
    hit("移交项目")
    see("撤销移交")
    app.page = b
    hit("刷新房间")
    hit("成员与邀请 · 待接管")
    hit("婉拒移交")
    expect(app.btn("确认接管")).to_have_count(0)
    app.page = a
    hit("刷新房间")
    hit("移交项目")
    see("撤销移交")
    for old, new in [(a, b), (b, a)]:
        app.page = new
        hit("刷新房间")
        hit("确认接管")
        see("关闭并删除房间")
        app.page = old
        hit("刷新房间")
        see("退出房间")
        expect(app.btn("生成短时邀请码")).to_have_count(0)
        app.page = new
        hit("分工")
        see("已完成 · 叶子")
        hit("共同稿")
        see("单独提出 · 叶子")
        hit("成员与邀请")
        if new is b:
            hit("移交项目")
            see("撤销移交")
    checkpoint("decline and accept handover both ways, original tasks and attributed work retained")
    app.page = a
    hit("共同稿")
    app.page = b
    hit("对读")
    see(secret)
    b.context.set_offline(True)
    see("已离线")
    assert secret not in b.locator("body").inner_text()
    b.context.set_offline(False)
    see(secret)
    hit("成员与邀请")
    hit("退出房间")
    see("还没有参与")
    b.goto(url)
    see("无权访问")
    assert secret not in b.locator("body").inner_text()
    app.page = a
    hit("刷新房间")
    see("已退出")
    hit("对读")
    assert "相机曝光过度" not in a.locator("body").inner_text()
    see("尚不能证明水温恒定")
    assert all(x == endpoint + "/studio/v1" for x in submissions)
    assert b.evaluate("!JSON.stringify(localStorage).includes('恒定')")
    checkpoint(
        "offline cover, exit, retained name only with consent, old link blocked, no AI request, 8 layout checks"
    )
