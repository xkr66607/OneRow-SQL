"""Opt-in photo excerpt transferred across isolated browser profiles via the temporary service."""
from playwright.sync_api import expect
from web_harness import scenario,checkpoint
from studio_service import StudioUser,studio
from paper_fixture import paper,checked_state,QUESTION,QUOTE,LABEL,PRIVATE

def one(p):
    assert checked_state(p)==dict(records=1,media=0,plans=False,attempts=0,leak=False)

with scenario("paper-relay") as app, studio(app.base) as (url,enroll):
    app.redact=True
    hit,field,see,goto=app.hit,app.field,app.see,app.goto
    packets=[]
    def watch(req):
        if req.method=="POST" and req.url.endswith("/studio/v1") and req.post_data_json["action"].startswith("library"):
            packets.append(req.post_data)
    user=StudioUser(app,url,enroll)
    def panel(p):
        app.page=p
        goto("studio")
        if p.locator(".sync-toggle[aria-expanded=false]").count():p.locator(".sync-toggle").click()
    def unlock(p,key=None):
        p.on("request",watch)
        panel(p)
        if not key:
            hit("生成学习恢复码")
            key=p.locator(".sync-phrase").inner_text()
            field("输入已另存的学习恢复码").fill(key)
        else:
            field("学习恢复码").fill(key)
        p.locator(".sync-consent input").check()
        hit("解锁并开启自动同步")
        expect(p.locator(".sync-state")).to_contain_text("已同步",timeout=25000)
        return key
    def commits(p,action):
        with p.expect_response(lambda r:r.request.method=="POST" and r.url.endswith("/studio/v1") and
                r.request.post_data_json["action"]=="libraryCommit",timeout=28000) as r:
            action()
        assert r.value.status==200
    a=user.client("paper-test","自测","手机浏览器",True,390)
    target=paper(app,check=True)
    one(a)
    assert paper(app)==target
    one(a)
    hit("校对接力原句")
    field("修正圈内原句").fill(QUOTE+"先看收敛半径。")
    hit("保存原句校对")
    see("先看收敛半径。")
    assert a.url.endswith(target)
    hit("校对接力原句")
    field("修正圈内原句").fill(QUOTE)
    hit("保存原句校对")
    expect(a.locator("dialog")).to_have_count(0)
    before="两个端点都要检查"
    field("我的笔记").fill(before)
    hit("保存笔记")
    see("笔记已保存")
    key=unlock(a)
    checkpoint("A phone-width viewport crops a sheet, rejects locked selection, confirms a corrected short excerpt, resumes one ID, no media or schedule")

    b=user.client("paper-test","自测","平板浏览器",False,768)
    unlock(b,key)
    goto(target)
    see(LABEL)
    one(b)
    expect(field("我的笔记")).to_have_value(before)
    hit("对照本机课件")
    b.get_by_role("button").filter(has_text="无穷级数与收敛区间").first.click()
    see("请对照两处文字")
    hit("核对后加入笔记草稿")
    hit("核对后加入笔记草稿")
    assert field("我的笔记").input_value().count("已核对讲义")==1
    expect(app.btn("打开讲义原章")).to_be_disabled()
    b.context.set_offline(True)
    field("我的笔记").fill(field("我的笔记").input_value()+"\n平板查了正端点")
    hit("保存笔记")
    see("笔记已保存")
    app.page=a
    goto(target)
    a.context.set_offline(True)
    field("我的笔记").fill(before+"\n手机补上负端点")
    hit("保存笔记")
    see("笔记已保存")
    commits(a,lambda:a.context.set_offline(False))
    app.page=b
    b.context.set_offline(False)
    expect(b.get_by_text("另一台设备也写了笔记",exact=True)).to_be_visible(timeout=33000)
    hit("把两端不同段落放入草稿")
    merged=field("我的笔记").input_value()
    assert "手机补上负端点" in merged and "平板查了正端点" in merged and merged.count(before)==1
    hit("保存笔记")
    expect(app.btn("确认采用已合并的本机笔记")).to_be_visible(timeout=26000)
    commits(b,lambda:hit("确认采用已合并的本机笔记"))
    expect(b.get_by_text("另一台设备也写了笔记",exact=True)).to_have_count(0,timeout=16000)
    one(b)
    checkpoint("Two offline note edits; confirmed review against a bundled chapter; user merges into one note after reconnect")

    c=user.client("paper-test","自测","电脑浏览器",False,1280)
    unlock(c,key)
    goto("library")
    field("搜索疑问和资料").fill("纸面接力")
    c.get_by_text(QUESTION,exact=True).first.click()
    expect(field("我的笔记")).to_have_value(merged)
    assert c.url.endswith(target)
    panel(b)
    hit("停止同步并上锁")
    expect(app.btn("解锁并开启自动同步")).to_be_visible()
    app.page=c
    field("我的笔记").fill(merged+"\n电脑写完收敛区间")
    commits(c,lambda:hit("保存笔记"))
    one(c)
    panel(a)
    hit("立即核对")
    goto(target)
    expect(field("我的笔记")).to_have_value(merged+"\n电脑写完收敛区间",timeout=21000)
    one(a)
    app.page=b
    goto(target)
    expect(field("我的笔记")).to_have_value(merged)
    one(b)
    checkpoint("A device that stopped sync before the new edit retains its earlier copy; another receives the edit")
    app.page=a
    for width in [320,390,768,1280]:
        a.set_viewport_size({"width":width,"height":844})
        assert a.evaluate("document.documentElement.scrollWidth <= innerWidth+1")
    assert packets and all(s not in packet for packet in packets for s in [key,QUESTION,QUOTE,PRIVATE,before])
    checkpoint("Desktop reopens and continues the same question, original device receives it; no cleartext excerpts in sync messages")
