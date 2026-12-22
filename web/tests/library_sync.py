"""Fresh accounts and browser profiles. The service never sees the private sentences or recovery key."""
from web_harness import scenario,checkpoint
from studio_service import StudioUser,studio,layout
from playwright.sync_api import expect
import re,json

def wire(req):
    if req.method=="POST" and req.url.endswith("/studio/v1"):
        body=req.post_data_json
        if body['action'].startswith("library"):
            requests.append(req.post_data)
            if body["action"]=="libraryCommit":
                commits.append(body["op"])

with scenario("library-sync") as app, studio(app.base) as (endpoint,regcode):
    app.redact=True
    user=StudioUser(app,endpoint,regcode)
    hit,field,see=app.hit,app.field,app.see
    requests=[]
    commits=[]
    def open_panel(p):
        app.page=p
        if not p.url.endswith("#/studio"):app.goto("studio")
        p.locator(".sync-toggle[aria-expanded=false]").click() if p.locator(".sync-toggle[aria-expanded=false]").count() else None
    def start(p,key=None):
        open_panel(p)
        if not key:
            hit("生成学习恢复码")
            key=p.locator(".sync-phrase").inner_text()
            field("输入已另存的学习恢复码").fill(key)
        else:
            field("学习恢复码").fill(key)
        p.locator(".sync-consent input").check()
        hit("解锁并开启自动同步")
        expect(p.locator(".sync-state")).to_contain_text("已同步",timeout=17000)
        return key
    def changed(p,action):
        with p.expect_response(lambda r:r.request.method=="POST" and r.url.endswith("studio/v1")
              and r.request.post_data_json["action"]=="libraryCommit",timeout=19000) as x:
            action()
        assert x.value.status==200,x.value.status
    a=user.client("coursepair","叶同学","书桌",True,1280)
    a.on("request",wire)
    key=start(a)
    app.goto()
    title="月环比应该除哪一个月"
    first="我先取同年上一个月"
    second="平板离线时写，不能误用同比"
    later="书桌改成把分母标在轴上"
    field("随手记下疑问").fill(title)
    hit("保存疑问")
    see("疑问详情")
    target=a.url.split("#/")[-1]
    field("我的笔记").fill(first)
    changed(a,lambda:hit("保存笔记"))
    def study():
        app.goto("semester/calculus~12.3")
        field("本节批注").fill("收敛圆边界要逐点验算")
        hit("保存笔记")
        see("已存本机")
    changed(a,study)
    b=user.client("coursepair","叶同学","平板",False)
    b.on("request",wire)
    start(b,key)
    app.goto("semester/calculus~12.3")
    expect(field("本节批注")).to_have_value("收敛圆边界要逐点验算")
    app.goto(target)
    expect(field("我的笔记")).to_have_value(first)
    checkpoint("Opt-in account-wide sync resumed a lesson and personal note on a fresh device without selecting records")
    b.context.set_offline(True)
    field("我的笔记").fill(second)
    hit("保存笔记")
    see("笔记已保存")
    app.page=a
    app.goto(target)
    field("我的笔记").fill(later)
    changed(a,lambda:hit("保存笔记"))
    b.context.set_offline(False)
    open_panel(b)
    btn=b.get_by_role("button",name=re.compile("^核对版本"))
    expect(btn).to_be_visible(timeout=22500)
    btn.first.click()
    see(second)
    see(later)
    layout(app,"both")
    changed(b,lambda:hit("两份都留"))
    expect(b.locator(".sync-state")).to_contain_text("已同步",timeout=15000)
    assert all(x not in packet for packet in requests for x in [key,title,first,second,later,"收敛圆边界要逐点验算"])
    checkpoint("Concurrent offline edits preserved, compared and both kept, no cleartext or key in library requests")
    open_panel(a)
    hit("立即核对")
    # The count also includes lesson visits, so verify the two notes themselves.
    app.goto("library")
    expect(a.get_by_text(title,exact=True)).to_have_count(2,timeout=18500)
    for note in [second,later]:
        field("搜索疑问和资料").fill(note)
        expect(a.get_by_text(title,exact=True)).to_have_count(1)
        a.get_by_text(title,exact=True).click()
        expect(field("我的笔记")).to_have_value(note)
        app.goto("library")
    a.reload()
    app.goto("studio")
    see("登录服务")
    user.login("coursepair","叶同学","书桌",False)
    start(a,key)
    old=len(commits)
    hit("移除云端学习库")
    hit("确认移除并暂停")
    see("云端学习库已移除")
    app.page=b
    hit("立即核对")
    expect(b.locator(".sync-state")).to_contain_text("曾清空",timeout=15000)
    assert len(commits)==old
    app.goto(target)
    expect(field("我的笔记")).to_have_value(later)
    checkpoint("Reload locked the session. Explicit purge stopped stale uploads, local copy intact")
