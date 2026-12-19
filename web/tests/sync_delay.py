from web_harness import scenario, checkpoint
from studio_service import studio, StudioUser
from playwright.sync_api import expect

with scenario("sync_delay") as app, studio(app.base) as (endpoint, regcode):
    user = StudioUser(app, endpoint, regcode)
    app.redact = True
    hit, field, see = app.hit, app.field, app.see
    p = user.client("tundra", "简", "手机")
    hit("私人接力")
    hit("生成个人恢复码")
    key = p.locator(".studio-code").inner_text()
    field("再次输入已保存的恢复码").fill(key)
    hit("验证并启用")
    hit("新建接力稿")
    field("接力稿标题").fill("无响应时继续写")
    field("我的接力笔记").fill("先写第一句")
    p.evaluate("""() => {
       const original=window.fetch.bind(window)
       window.started=new Promise(r=>window.acknowledged=r)
       window.fetch=async(...a)=>{
         const reply=await original(...a)
         if(String(a[0]).endsWith('/studio/v1')&&JSON.parse(a[1].body).action==='upload'&&!window.once){
            window.once=true
            window.acknowledged()
            await new Promise(r=>window.finishResponse=r)
         }
         return reply
       }
    }""")
    hit("同步此稿")
    p.evaluate(
        "()=>Promise.race([window.started,new Promise((_,no)=>setTimeout(()=>no(Error('no response')),8500))])"
    )
    field("我的接力笔记").fill("先写第一句，继续写第二句")
    p.evaluate("window.finishResponse()")
    see("新输入仍在本机")
    expect(field("我的接力笔记")).to_have_value("先写第一句，继续写第二句")
    see("本机草稿已加密保存")
    hit("同步此稿")
    see("已同步第 2 版")
    hit("接力稿列表")
    p.locator(".studio-entry").filter(has_text="无响应时继续写").click()
    expect(field("我的接力笔记")).to_have_value("先写第一句，继续写第二句")
    checkpoint(
        "late acknowledgement did not discard a second sentence typed before it arrived"
    )
