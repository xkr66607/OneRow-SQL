"""The same tab switches guest -> A -> B -> A, then deliberately keeps the device library."""
from playwright.sync_api import expect
from web_harness import scenario, checkpoint
from studio_service import StudioUser, studio


with scenario("account-spaces") as app, studio(app.base) as (endpoint, code):
    app.redact = True
    user = StudioUser(app, endpoint, code)
    ctx = app.browser.new_context(viewport={"width": 390, "height": 840}, has_touch=True)
    app.page = p = app.newtab(ctx)
    hit, field, see, go = app.hit, app.field, app.see, app.goto
    names = ["梨树花期对照田 172", "山脊次生林样地 819", "口述史访谈甲册 376"]
    sent = []
    ctx.on("request", lambda r: sent.append(r.post_data or "") if r.method == "POST" else None)
    go()
    app.wait_offline_ready()

    def remember(index):
        go()
        field("随手记下疑问").fill(names[index])
        hit("保存疑问")
        see("疑问详情")
        link = p.url.split("#/")[-1]
        field("我的笔记").fill(names[index] + " 原始记录")
        hit("保存笔记")
        see("笔记已保存")
        go("semester/calculus~1.10")
        field("本节批注").fill(names[index])
        hit("保存笔记")
        see("已存本机")
        go("courses")
        field("查找公共课程").fill(names[index])
        return link

    def check(index, blocked):
        go("courses")
        expect(field("查找公共课程")).to_have_value("")
        go("semester/calculus~1.10")
        expect(field("本节批注")).to_have_value(names[index] if index is not None else "")
        for link in blocked:
            go(link)
            expect(app.btn("回到资料库")).to_be_visible()
            for j, name in enumerate(names):
                if j != index:
                    expect(p.locator("body")).not_to_contain_text(name)
        go("library")
        field("搜索疑问和资料").fill("")
        for j, name in enumerate(names):
            expect(p.get_by_text(name,exact=True)).to_have_count(1 if j == index else 0)

    def sign(n, reg=False, personal=False):
        go("studio")
        user.login("forest" + str(n), "学生" + str(n), "共用平板", reg, personal=personal)
        see("· 本机库" if personal else "· 独立账号库")

    def leave():
        go("studio")
        hit("管理设备")
        hit("退出本机登录")
        see("登录服务")

    guest = remember(0)
    sign(1, True)
    check(None,[guest])
    student_a = remember(1)
    leave()
    check(0,[student_a])
    checkpoint("Guest to A and back: direct links, search state and notes separated")
    sign(2,True)
    check(None,[guest,student_a])
    student_b = remember(2)
    p.reload()
    app.wait_offline_ready()
    check(0,[student_a, student_b])
    sign(1)
    check(1,[guest,student_b])
    go(student_a)
    expect(field("我的笔记")).to_have_value(names[1] + " 原始记录")
    checkpoint("B cannot open A. Reload locks B. Returning A finds own notes and lesson")
    go("studio")
    hit("管理设备")
    ctx.set_offline(True)
    hit("只清除此标签页凭据")
    see("登录服务")
    check(0,[student_a,student_b])
    ctx.set_offline(False)
    sign(2)
    check(2,[student_a,guest])
    leave()
    sign(3,True)
    p.locator(".sync-toggle").click()
    hit("从本机带入一门课")
    see("预览本机课程")
    field("选择本机课程").select_option("calculus")
    p.locator("summary").filter(has_text="复核本节批注").click()
    see(names[0])
    hit("取消带入")
    go("semester/calculus~1.10")
    expect(field("本节批注")).to_have_value("")
    go("studio")
    p.locator(".sync-toggle").click()
    hit("从本机带入一门课")
    see("预览本机课程")
    field("选择本机课程").select_option("calculus")
    hit("确认复制到当前账号")
    see("本机原件保留。")
    hit("从本机带入一门课")
    see("预览本机课程")
    field("选择本机课程").select_option("calculus")
    see("未覆盖已有进度")
    expect(app.btn("确认复制到当前账号")).to_have_count(0)
    hit("取消带入")
    go("semester/calculus~1.10")
    expect(field("本节批注")).to_have_value(names[0])
    field("本节批注").fill("账号另记一条")
    hit("保存笔记")
    see("已存本机")
    go(guest)
    expect(app.btn("回到资料库")).to_be_visible()
    leave()
    check(0,[student_a,student_b])
    checkpoint("Confirmed guest course copy, rejected duplicate, no private note and no change to device original")
    sign(1,personal=True)
    check(0,[student_a,student_b])
    leave()
    assert all(name not in body for name in names for body in sent)
    assert all("libraryWrite" not in body and "libraryCommit" not in body for body in sent)
    checkpoint("Offline exit, B returns, explicit device choice only. No automatic content upload")
