"""F08. Three separate browser sessions, two intentionally share the same display name."""
import re

from playwright.sync_api import expect
from studio_service import StudioUser, studio, layout
from web_harness import scenario, checkpoint

q = "纵轴从 95 开始，柱高翻倍代表人数翻倍吗？"
secret = "PRIVATE_ORIGINAL_93 老师的要点和答案留在发送者自己设备。"
first = "LOCAL_DRAFT_61 需要比较实际数字。"
again = "LOCAL_DRAFT_74 先读坐标，再看两组差值。"

with scenario("nearby") as app, studio(app.base) as (url, enroll):
    app.redact = True
    sender, guest, other = [
        StudioUser(app, url, enroll).client("near" + str(i), who, "本机" + str(i))
        for i, who in enumerate(["青禾", "阿树", "阿树"])
    ]
    hit, see, field = app.hit, app.see, app.field
    endpoint = url + "/studio/v1"
    requests = []
    leaks = []

    def watch(r):
        if r.method != "POST":
            return
        raw = r.post_data or ""
        if r.url != endpoint or any(t in raw for t in [secret[:12], first[:10]]):
            leaks.append(True)
        payload = r.post_data_json
        if payload.get("action") == "shareQuestion":
            requests.append(payload)

    for p in [sender, guest, other]:
        p.context.on("request", watch)

    def use(p):
        app.page = p

    def refresh(p, room=False):
        use(p)
        with p.expect_response(lambda r: r.request.method == "POST" and
                                r.request.post_data_json.get("action") == ("room" if room else "rooms")):
            hit("刷新房间" if room else "刷新列表")
        p.evaluate("new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)))")

    def invite():
        refresh(sender, True)
        hit("生成当面邀请码")
        expect(sender.locator(".nq-code")).to_be_visible()
        return sender.locator(".nq-code").inner_text()

    def open_scope(p, token):
        use(p)
        field("共读邀请码").fill(token)
        with p.expect_response(lambda r: r.request.method == "POST" and
                                r.request.post_data_json.get("action") == "peek") as response:
            hit("先看邀请范围")
        scope = response.value.json()
        assert not any(k in scope for k in ("source", "lines", "room", "answer", "body"))
        assert scope.get("nearby") and scope["count"] == 1 and scope["access"] == "read"
        assert q not in p.locator("body").inner_text()
        see("一题，仅读")

    def apply(p, code):
        open_scope(p, code)
        hit("申请接收这道题")
        expect(p.locator(".nq-pin")).to_be_visible()
        assert q not in p.locator("body").inner_text()
        pin = p.locator(".nq-pin").inner_text()
        assert re.fullmatch(r"[1-9]\d{5}", pin)
        refresh(sender, True)
        see("申请人")
        expect(field("对方屏幕核对码")).to_have_value("")
        assert pin not in sender.locator(".nq-box").inner_text()
        return pin

    use(sender)
    app.goto("capture")
    field("材料原文").fill(secret)
    field("我的疑问").fill(q)
    hit("保存并继续学习")
    see("疑问详情")
    app.goto("studio")
    hit("发起共读或分享")
    hit("只分享题面")
    see("未使用 NFC")
    field("公开课程简称").fill("统计阅读")
    field("只发这道题").fill("图上有几组？\n答案：两组")
    see("发现答案")
    expect(app.btn("预览实际发送内容")).to_be_disabled()
    field("只发这道题").fill("第1题 找坐标。\n第2题 找单位。")
    see("发现多道题")
    field("选择普通文字题").select_option(label=q)
    hit("只在本次删改题面")
    field("只发这道题").fill(q + "\n参考答案：暂不发送")
    expect(app.btn("预览实际发送内容")).to_be_disabled()
    field("只发这道题").fill(q)
    hit("预览实际发送内容")
    expect(app.btn("创建限时题面")).to_be_disabled()
    assert q in sender.locator(".nq-box").inner_text()
    assert secret not in sender.locator(".nq-box").inner_text()
    assert not requests
    hit("返回修改")
    hit("预览实际发送内容")
    sender.get_by_role("checkbox", name=re.compile("我有权分享")).check()
    hit("创建限时题面")
    see("当面邀请一位同学")
    assert len(requests) == 1
    assert set(requests[0]) == {"action", "room", "label", "body", "accept"}
    assert requests[0]["body"] == q and not leaks
    hit("当面邀请一位同学")
    checkpoint("sender selects one real local note, no answer, no source and no send before confirmed preview")

    code = invite()
    assert re.fullmatch(r"[A-F0-9]{4}( [A-F0-9]{4}){5}", code)
    open_scope(other, code)
    hit("拒收并作废此码")
    see("此邀请码已作废")
    code = invite()
    open_scope(guest, code)
    hit("申请接收这道题")
    see("单题核对码")
    hit("取消申请")
    see("申请已取消")
    assert q not in guest.locator("body").inner_text()
    code = invite()
    pin = apply(other, code)
    field("对方屏幕核对码").fill("000000")
    hit("核对无误，开放题面")
    see("当面核对码不一致")
    refresh(other)
    assert q not in other.locator("body").inner_text()
    use(sender)
    hit("拒绝并作废邀请")
    refresh(other)
    expect(other.locator(".nq-pin")).to_have_count(0)
    checkpoint("wrong recipient rejected, cancelled and declined codes cannot deliver, wrong check number did not grant")

    code = invite()
    pin = apply(guest, code)
    refresh(guest)
    expect(guest.locator(".nq-pin")).to_have_text(pin)
    open_scope(guest, code)
    see("已经申请过")
    hit("清空输入")
    use(sender)
    field("对方屏幕核对码").fill(pin)
    hit("核对无误，开放题面")
    see("撤销对方访问")
    refresh(guest)
    guest.locator(".studio-entry").filter(has_text="统计阅读").click()
    see("独立试一试")
    see(q)
    assert secret not in guest.locator("body").inner_text()
    expect(app.btn("提交批注")).to_have_count(0)
    field("我的独立作答").fill(first)
    hit("遮住初答再试")
    expect(field("我的独立作答")).to_have_count(0)
    assert first not in guest.locator("body").inner_text()
    field("再答一次").fill(again)
    hit("对照两次回答")
    see(first)
    see(again)
    layout(app, "local-attempt")
    assert not leaks
    checkpoint("two private attempts in memory, four widths, no model calls, answers or original notes transmitted")

    app.goto("studio")
    open_scope(guest, code)
    see("已有这道题的访问记录")
    expect(guest.locator(".studio-entry").filter(has_text="统计阅读")).to_have_count(1)
    hit("打开已收到的题")
    see(q)
    expect(field("我的独立作答")).to_have_value("")
    field("我的独立作答").fill(first)
    use(sender)
    hit("撤销对方访问")
    see("生成当面邀请码")
    use(guest)
    expect(field("我的独立作答")).to_have_count(0,timeout=16500)
    assert q not in guest.locator("body").inner_text()
    assert first not in guest.locator("body").inner_text()
    use(sender)
    app.goto("studio")
    hit("撤销这次分享")
    see("已撤销此次单题分享")
    expect(sender.locator(".studio-entry").filter(has_text="统计阅读")).to_have_count(0)
    assert not leaks
    checkpoint("repeated reception reuses grant, leaving clears attempt, rescinding hides open copy, list can revoke")
    for p in [guest,other,sender]:
        p.context.close()
