"""Real UI drafts. Read, ask and carry without writing directly to storage."""
from datetime import date, timedelta
from urllib.parse import urlsplit

from playwright.sync_api import expect

from studio_service import StudioUser, studio
from web_harness import checkpoint, scenario


with scenario("course-aid") as app, studio(app.base) as (endpoint, code):
    assert urlsplit(app.base).hostname in ("localhost", "127.0.0.1")
    app.redact = True
    user = StudioUser(app, endpoint, code)
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844}, has_touch=True, timezone_id="Asia/Shanghai"
    )
    app.page = p = app.newtab(ctx)
    go, hit, see = app.goto, app.hit, app.see
    go()
    app.wait_offline_ready()
    ctx.set_offline(True)

    def start(section):
        go("trial/calculus~" + section)
        hit("独立试一次")
        see("进度已存本机")
        route = p.url.split("#/")[-1]
        assert route.startswith("sitting/")
        hit("保存退出")
        p.wait_for_url("**/#/workbook/calculus")
        return route

    transfer, training, control = [start(section) for section in ["1.1", "1.1", "1.2"]]
    assert len({transfer, training, control}) == 3

    def check(route, ask=False):
        go(route)
        see("进度已存本机")
        expect(app.btn("给我一个提示")).to_be_visible()
        expect(p.get_by_text("已用帮助", exact=True)).to_have_count(0)
        expect(app.btn("这题没参考")).to_have_count(1 if ask else 0)
        assert p.evaluate("document.documentElement.scrollWidth <= innerWidth + 1")

    def submit(value, message, days):
        option = p.locator(".sw-options button").filter(has=p.get_by_text(value, exact=True))
        option.click()
        expect(option).to_have_attribute("aria-pressed", "true")
        hit("提交再看解析")
        see(message)
        see("客观题 1 / 1 分")
        today = date.fromisoformat(p.evaluate("new Date().toLocaleDateString('sv-SE')"))
        see("下次 " + str(today + timedelta(days=days)))

    def sign_and_carry(name, section):
        ctx.set_offline(False)
        go("studio")
        user.login(name, "课程测试", "共用平板", True)
        see("· 独立账号库")
        go("semester/calculus~" + section)
        hit("例题推演")
        expect(app.btn("例题推演")).to_have_attribute("aria-pressed", "true")
        go("studio")
        p.locator(".sync-toggle").click()
        hit("从本机带入一门课")
        see("预览本机课程")
        app.field("选择本机课程").select_option("calculus")
        see("不会把整卷记为求助")
        hit("确认复制到当前账号")
        see("本机原件保留。")
        ctx.set_offline(True)

    def leave():
        ctx.set_offline(False)
        go("studio")
        hit("管理设备")
        hit("退出本机登录")
        see("登录服务")
        ctx.set_offline(True)

    go("semester/calculus")
    for link in (training, transfer, control):
        check(link)
    checkpoint("Three separate guest drafts, only the contents page visited")

    sign_and_carry("lecturealpha", "1.1")
    check(control)
    check(transfer, ask=True)
    check(training, ask=True)
    expect(app.btn("这题没参考")).to_be_in_viewport()
    p.screenshot(path=app.out / "reading-question.png", animations="disabled")
    submit("x≤3", "查阅待确认 · 选择正确", 1)
    see("阅读与本题的关联未确认")
    p.screenshot(path=app.out / "unknown.png", animations="disabled")
    check(transfer, ask=True)
    hit("参考了讲义")
    hit("这题没参考")
    expect(app.btn("这题没参考")).to_have_attribute("aria-pressed", "true")
    submit("1−√y", "自报未参考 · 选择正确", 3)
    see("自报未参考讲义，换题再试")
    check(control)
    checkpoint("Only section 1.1 prompts in account A. Pending +1 and declared unused +3, both full credit")
    leave()
    check(training)
    check(transfer)
    check(control)
    checkpoint("Guest originals untouched after leaving the first account")

    sign_and_carry("lecturebravo", "1.2")
    check(training)
    check(transfer)
    check(control, ask=True)
    hit("参考了讲义")
    submit("收敛到 2", "借助帮助 · 选择正确", 1)
    see("本人确认参考")
    check(training)
    hit("回讲义 · 记为帮助")
    hit("继续上次作答")
    see("从本题回看讲义")
    expect(app.btn("给我一个提示")).to_be_visible()
    expect(app.btn("这题没参考")).to_have_count(0)
    submit("x≤3", "借助帮助 · 选择正确", 1)
    check(transfer, ask=True)
    hit("这题没参考")
    hit("给我一个提示")
    see("已用帮助")
    see("点开本题提示")
    expect(app.btn("这题没参考")).to_have_count(0)
    submit("1−√y", "借助帮助 · 选择正确", 1)
    see("点开本题提示")
    checkpoint("Account B read only 1.2. A direct link, an explicit hint and a reported use remain distinct")
    leave()

    go("semester/calculus~1.1")
    expect(app.field("本节批注")).to_be_visible()
    hit("例题推演")
    check(transfer, ask=True)
    hit("这题没参考")
    see("再次点选可撤回")
    hit("保存退出")
    p.wait_for_url("**/#/workbook/calculus")
    go("semester/calculus~1.1")
    hit("常见错解")
    check(transfer, ask=True)
    expect(app.btn("这题没参考")).to_have_attribute("aria-pressed", "false")
    check(training, ask=True)
    hit("给我一个提示")
    see("已用帮助")
    p.reload()
    see("点开本题提示")
    check(transfer, ask=True)
    check(control)
    checkpoint("New reading asks again. Reload preserves the exact hinted question without leaking clues")
