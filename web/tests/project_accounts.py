"""Private worksheets stay on the device, with a separate scope per login and service."""
from playwright.sync_api import expect
from web_harness import checkpoint, scenario
from studio_service import StudioUser, studio

with scenario("project_accounts") as app, studio(app.base) as (server, code):
    app.redact = True
    user = StudioUser(app, server, code)
    page = user.client("ledger01", "甲方", "同一浏览器")
    hit, field, goto, see = app.hit, app.field, app.goto, app.see
    secret = "校内专用物料L707"
    leaked = []
    def watch(request):
        if request.method == "POST" and (request.url != server + "/studio/v1" or secret in (request.post_data or "")):
            leaked.append(True)
    page.context.on("request", watch)

    def visit():
        goto("paths/works")
        see("带着自己的材料开课")

    def signout():
        goto("studio")
        hit("管理设备")
        hit("退出本机登录")
        see("登录服务")

    def sign(name, alias, fresh=False):
        goto("studio")
        user.login(name, alias, "同一浏览器", fresh)

    visit()
    hit("开始月报课")
    field("粘贴或修改表格").fill("日期,类别,金额\n2025/4/5," + secret + ",98.05")
    hit("读取表格")
    field("Python 筛选条件").fill('r["category"] == "' + secret + '"')
    field("预测合计（元）").fill("98.05")
    hit("运行并保存")
    see("¥ 98.05")
    field("说明依据").fill(secret+" 的自带记录")
    hit("提交本节作品")
    hit("留在这里复查")
    goto("studio")
    hit("发起共读或分享")
    expect(field("共读正文")).to_have_value("")
    hit("只分享题面")
    expect(field("选择普通文字题").locator("option")).to_have_count(1)
    expect(field("只发这道题")).to_have_value("")
    assert secret not in page.locator("body").inner_text()
    page.keyboard.press("Escape")
    checkpoint("private completed project is not a team room, prefilled text or shareable question")
    signout()
    visit()
    see("开始月报课")
    assert secret not in page.locator("body").inner_text()
    sign("ledger02", "乙方", True)
    visit()
    see("开始月报课")
    hit("开始摄影课")
    see("定下主体位置")
    signout()
    sign("ledger01", "甲方")
    visit()
    see("开始摄影课")
    goto("studio")
    hit("管理设备")
    hit("申请注销账号")
    see("注销后无法再登录找回")
    hit("先整理本机实作课")
    hit("继续月报课")
    see("¥ 98.05")
    expect(field("Python 筛选条件")).to_have_value('r["category"] == "' + secret + '"')
    hit("删除本机课程")
    hit("确认删除本课")
    see("开始月报课")
    signout()
    sign("ledger02", "乙方")
    visit()
    see("继续摄影课")
    expect(app.btn("继续月报课")).to_have_count(0)
    hit("删除本机课程")
    hit("确认删除本课")
    see("开始摄影课")
    assert not leaked and secret not in page.evaluate("JSON.stringify(localStorage)")
    checkpoint("one browser, guest and two loopback logins: separate worksheets, no POST of student data, independent deletion")
