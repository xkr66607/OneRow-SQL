"""Two ordinary room members, a transfer, explicit private export and a revoked old URL."""
import re

from playwright.sync_api import expect
from studio_service import studio, StudioUser, layout
from web_harness import scenario, checkpoint


with scenario("handover") as app, studio(app.base) as (url, code):
    members = StudioUser(app, url, code)
    app.redact = True
    hit, field, see = app.hit, app.field, app.see
    first = members.client("shade01", "溪水", "电脑", width=1280)
    second = members.client("shade02", "秋禾", "宿舍平板")
    title = "操场遮阳走廊"
    source = "现场观察第八版"
    original = "东侧树冠在十点盖住第二排座椅。"
    peer = "傍晚安静程度仍需现场检查"
    note = "课间人数不足以代表周末"
    task = "在路灯下记录反光板方向"
    summary = "我梳理了抽样范围并设计了回访。"
    exports, forbidden, payloads = [], [], []

    def inspect(request):
        if request.method != "POST":
            return
        if request.url != url + "/studio/v1" or summary in (request.post_data or ""):
            forbidden.append(True)
        data = request.post_data_json
        if data.get("action") == "myContribution":
            payloads.append(set(data))

    for page in [first, second]:
        page.on("request", inspect)
        page.on("download", lambda d: exports.append(d.suggested_filename))
    app.page = first
    hit("发起共读或分享")
    field("邀请标题").fill(title)
    field("来源与版本").fill(source)
    field("共读正文").fill(original + "\n人行道中部有临时围挡。")
    first.get_by_role("checkbox", name=re.compile("我有权分享")).check()
    hit("创建共读室")
    see(original)
    expect(app.btn("刷新房间")).to_be_visible()
    old = first.url
    assert "room" in old
    hit("不能推出")
    field("我的批注").fill(note)
    first.get_by_role("checkbox", name=re.compile("同意署名并入")).check()
    hit("提交批注")
    see("允许并入")
    hit("署名并入")
    see("已并入")
    hit("成员与邀请")
    field("新成员权限").select_option("edit")
    hit("生成短时邀请码")
    invitation = first.locator(".studio-code").inner_text()
    app.page = second
    field("共读邀请码").fill(invitation)
    hit("先看邀请范围")
    hit("核对无误，申请加入")
    see("等待对方核对")
    app.page = first
    hit("刷新房间")
    hit("确认加入")
    see("移出成员")
    hit("生成短时邀请码")
    unused = first.locator(".studio-code").inner_text()
    hit("分工")
    field("新增分工").fill(task)
    hit("发布任务")
    hit("认领")
    hit("我已完成")
    see("已完成 · 溪水")

    app.page = second
    hit("刷新列表")
    second.locator(".studio-entry").filter(has_text=title).click()
    see(original)
    hit("共同稿")
    hit("预览本人贡献")
    see("本次入组尚无本人批注")
    expect(app.btn("复核并保存贡献")).to_have_count(0)
    hit("对读")
    hit("还要核实")
    field("我的批注").fill(peer)
    hit("提交批注")
    see("仅讨论")
    app.page = first
    hit("刷新房间")
    hit("对读")
    see(peer)
    hit("成员与邀请")
    hit("移交项目")
    see("撤销移交")
    hit("共同稿")
    hit("预览本人贡献")
    see("已并入共同稿 1 条")
    app.page = second
    hit("刷新房间")
    hit("成员与邀请 · 待接管")
    hit("确认接管")
    see("关闭并删除房间")
    app.page = first
    hit("刷新房间")
    expect(app.btn("复核并保存贡献")).to_have_count(0)
    hit("成员与邀请")
    see("退出房间")
    expect(app.btn("生成短时邀请码")).to_have_count(0)
    checkpoint("a different owner accepted, the former owner lost admin permissions and the stale preview")

    def checkbox(page, label):
        return page.get_by_role("checkbox", name=re.compile(label))

    def save(page):
        checkbox(page, "已核对不含私料").check()
        with page.expect_download() as dl:
            hit("复核并保存贡献")
        content = dl.value.path().read_text(encoding="utf-8")
        for secret in [title, source, original, note, peer, task, "秋禾", "溪水", invitation, unused]:
            assert secret not in content
        return content

    hit("共同稿")
    hit("预览本人贡献")
    see("已并入共同稿 1 条")
    see("认领任务 1 项，已完成 1 项")
    expect(checkbox(first, "附上本人原创说明")).not_to_be_checked()
    expect(app.btn("复核并保存贡献")).to_be_disabled()
    checkbox(first, "附上本人原创说明").check()
    for bad, message in [(original, "请改写"), (peer, "请改写"), (note, "请改写"), (task, "请改写"), ("我和秋禾分工", "请去掉成员称呼"), ("联系12345678", "请去掉联系方式")]:
        field("本人原创说明").fill(bad)
        see(message)
        expect(app.btn("复核并保存贡献")).to_be_disabled()
    field("本人原创说明").fill(summary)
    checkbox(first, "已核对不含私料").check()
    field("本人原创说明").fill(summary + "再比较")
    expect(app.btn("复核并保存贡献")).to_be_disabled()
    field("本人原创说明").fill(summary)
    layout(app, "only-mine")
    personal = save(first)
    assert summary in personal and "认领任务 1 项，已完成 1 项" in personal
    assert "支持 0 · 局限 1 · 待核 0 · 跨科联系 0" in personal
    app.page = second
    hit("共同稿")
    hit("预览本人贡献")
    see("已并入共同稿 0 条")
    other = save(second)
    assert "认领任务 0 项" in other and "本人自述" not in other
    assert "支持 0 · 局限 0 · 待核 1 · 跨科联系 0" in other
    assert not forbidden and len(payloads) >= 6 and all(x == {"action", "room", "rev"} for x in payloads)
    checkpoint("both actual UTF-8 files checked, optional self-report stayed local, shared material rejected")

    app.page = first
    hit("预览本人贡献")
    checkbox(first, "附上本人原创说明").check()
    field("本人原创说明").fill(summary)
    checkbox(first, "已核对不含私料").check()
    first.context.set_offline(True)
    see("已离线")
    expect(app.btn("复核并保存贡献")).to_have_count(0)
    app.page = second
    hit("成员与邀请")
    hit("移出成员")
    expect(app.btn("移出成员")).to_have_count(0)
    hit("共同稿")
    see("已退出")
    see(note)
    app.page = first
    first.context.set_offline(False)
    see("无权访问")
    for check in (False, True):
        if check:
            first.goto(old)
            see("无权访问")
        for value in [original, peer, note, summary, title, task]:
            assert value not in first.locator("body").inner_text()
        expect(app.btn("预览本人贡献")).to_have_count(0)
        expect(app.btn("复核并保存贡献")).to_have_count(0)
    hit("返回共读室")
    see("还没有参与")
    field("共读邀请码").fill(unused)
    hit("先看邀请范围")
    see("无权访问")
    assert len(exports) == 2 and not forbidden
    assert first.evaluate("!JSON.stringify(localStorage).includes('回访')")
    checkpoint("offline revocation, reconnect, old room URL, retired invite, no extra file or stale private draft")

    hit("关闭提示")
    app.page = second
    hit("成员与邀请")
    field("新成员权限").select_option("edit")
    hit("生成短时邀请码")
    new_code = second.locator(".studio-code").inner_text()
    assert new_code not in [invitation, unused]
    app.page = first
    field("共读邀请码").fill(new_code)
    hit("先看邀请范围")
    hit("核对无误，申请加入")
    see("等待对方核对")
    app.page = second
    hit("刷新房间")
    hit("确认加入")
    see("移出成员")
    app.page = first
    hit("刷新列表")
    first.locator(".studio-entry").filter(has_text=title).click()
    see(original)
    hit("共同稿")
    see("已退出")
    hit("预览本人贡献")
    see("本次入组尚无本人批注")
    expect(app.btn("复核并保存贡献")).to_have_count(0)
    app.page = second
    hit("分工")
    hit("重新打开")
    see("待认领")
    app.page = first
    hit("刷新房间")
    hit("分工")
    see("待认领")
    hit("认领")
    see("我已完成")
    hit("共同稿")
    hit("预览本人贡献")
    see("批注 0 条，已并入共同稿 0 条")
    see("认领任务 1 项，已完成 0 项")
    expect(checkbox(first, "附上本人原创说明")).not_to_be_checked()
    assert len(exports) == 2 and not forbidden
    checkpoint("readmitted former member retains group history, starts at zero, explicitly reclaims the reopened task")
