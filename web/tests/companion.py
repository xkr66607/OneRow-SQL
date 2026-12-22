"""No user data. Check reminders across tabs, revocation during preview and the exact simulated request."""
import os
import json
from playwright.sync_api import expect
from step_flow import gateway,QUESTION,ATTEMPT
from web_harness import checkpoint,scenario

os.environ.pop("SHIWEN_STEP_OLLAMA",None)
os.environ["SHIWEN_TEST_STYLE"]="contrast"
with scenario("companion") as app,gateway() as (port,code,model):
    assert not model
    ctx=app.browser.new_context(viewport={"width":390,"height":820},has_touch=True,is_mobile=True)
    app.base="http://127.0.0.1:"+port+"/"
    app.page=p=app.newtab(ctx)
    hit,field,see=app.hit,app.field,app.see
    calls=[]
    ctx.on("request",lambda r:calls.append(r.post_data_json) if r.url.endswith("/v1/help") else None)
    app.goto("settings")
    app.wait_offline_ready()
    hit("允许复用我的记忆")
    see("已开启")
    def record(src,q):
        app.goto("capture")
        field("材料原文").fill(src)
        field("我的疑问").fill(q)
        hit("保存并继续学习")
        p.wait_for_url("**/#/item/*")
        return p.url
    first=record("遇到累加量先区分方向。","我的旧材料 · 只在本机")
    note="先用生活类比，保密代号橙树不应出现。"
    field("只记住这一句").fill(note)
    hit("更新记忆")
    see("提醒已在本机更新")
    second=record("y=x 在 [−1,1] 的定积分为 0。分开负半轴和正半轴，两块直角三角形面积各为 1/2，总面积 1。",QUESTION)
    hit("问 AI")
    hit("本机分步辅导 · 不用配置")
    field("我试到哪一步").fill(ATTEMPT)
    hit("这次用生活类比")
    see("把横轴上下两块想成账本")
    hit("让 AI 看这一步")
    app.redact=True
    field("一次性连接码").fill(code)
    hit("连接本机")
    expect(field("我刚才试了这一步")).to_have_value(ATTEMPT)
    app.redact=False
    assert p.locator("dialog .quotes").evaluate("""area=>area.scrollWidth<=area.clientWidth+1&&
        [...area.querySelectorAll('.source-quote')].every(e=>e.getBoundingClientRect().width>100&&e.getBoundingClientRect().right<=area.getBoundingClientRect().right)""")
    p.get_by_role("dialog").get_by_role("button",name="这次用生活类比",exact=True).click()
    hit("预览发送范围")
    see("讲解方式 · 请用日常类比")
    assert "橙树" not in p.get_by_role("dialog").inner_text()
    q=app.newtab(ctx)
    q.goto(app.base+"#/settings")
    q.get_by_role("button",name="暂停复用",exact=True).click()
    see("记忆已修改、关闭或撤回")
    expect(app.btn("确认本次发送")).to_have_count(0)
    expect(app.btn("这次用生活类比")).to_have_count(0)
    assert not calls
    checkpoint("A second tab suspended usage, invalidated the open preview, and sent nothing")
    q.get_by_role("button",name="允许复用我的记忆",exact=True).click()
    q.get_by_role("button",name="查看与修改",exact=True).click()
    expect(q).to_have_url(first)
    q.get_by_label("只记住这一句",exact=True).fill("改成两种情况对比，橙树仍不应出现。")
    q.get_by_role("button",name="对照两种情况",exact=True).click()
    q.get_by_role("button",name="更新记忆",exact=True).click()
    p.get_by_role("dialog").get_by_role("button",name="这次用对照两种情况",exact=True).click()
    hit("预览发送范围")
    see("讲解方式 · 请用两个只改变一个条件的情况")
    assert "橙树" not in p.get_by_role("dialog").inner_text()
    p.bring_to_front()
    app.shot("preview")
    hit("确认本次发送")
    refresh=p.get_by_text("发送前复核失败",exact=False)
    expect(refresh.or_(app.btn("留到明天")).first).to_be_visible()
    if refresh.count():
        assert not calls
        hit("修改范围")
        hit("预览发送范围")
        see("讲解方式 · 请用两个只改变一个条件的情况")
        assert "橙树" not in p.get_by_role("dialog").inner_text()
        hit("确认本次发送")
        checkpoint("A newer library revision forced fresh confirmation before one request")
    see("留到明天")
    assert len(calls)==1
    assert calls[0]["question"]==QUESTION+"\n讲解方式 · 请用两个只改变一个条件的情况引导我比较。"
    assert "橙树" not in json.dumps(calls,ensure_ascii=False)
    checkpoint("Corrected the reminder, verified the exact public wording, sent no private reminder or source")
    q.reload(wait_until="networkidle")
    q.get_by_label("我的笔记",exact=True).fill("这条经验已经不适用")
    q.get_by_role("button",name="保存笔记",exact=True).click()
    expect(q.get_by_label("只记住这一句",exact=True)).to_have_value("")
    q.goto(app.base+"#/settings")
    expect(q.get_by_text("已开启 · 0 条",exact=True)).to_be_visible()
    stored=q.evaluate("""async()=>{
        const get=req=>new Promise((yes,no)=>{req.onsuccess=()=>yes(req.result);req.onerror=()=>no(req.error)})
        const db=await get(indexedDB.open('shiwen-1:'+new URL('./',location.href).pathname))
        try{return JSON.stringify(await get(db.transaction('state').objectStore('state').getAll()))}finally{db.close()}
    }""")
    assert "橙树" not in stored and "我的旧材料" in stored
    checkpoint("Changing the source note purged the reminder but retained the source and previous attempt")
