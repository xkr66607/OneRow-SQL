"""Self-authored temporary sheet shared by the local browser and paired emulator tests."""
from playwright.sync_api import expect

QUOTE = "幂级数求出收敛半径后还要单独查两个端点。"
QUESTION = "幂级数如何求收敛区间"
PAGE = "14"
LABEL = "纸面接力 · 第 14 页"
PRIVATE = "旁边没圈的个人备注 3617"

def paper(app, *, check=False):
    hit,field,see,p=app.hit,app.field,app.see,app.page
    card = app.browser.new_page(viewport={"width": 1220, "height": 610})
    card.set_content(f'''<body style="font: 38px 'Microsoft YaHei';padding:22px 52px">
      <p style="height:110px">分析课手写练习</p><p style="font-size:42px">{QUOTE}</p>
      <p style="margin-top:120px">{PRIVATE}</p></body>''')
    image=app.out / "private-margin-3617.png"
    card.screenshot(path=image)
    card.close()
    app.goto("capture")
    app.inputfile(image)
    app.drag(.022,.296,.926,.499)
    button=app.btn("仅用圈内文字接力")
    expect(button).to_be_visible()
    if check:
        p.get_by_label("仅在本机学习，禁止发送给 AI",exact=True).check()
        expect(button).to_have_count(0)
        p.get_by_label("仅在本机学习，禁止发送给 AI",exact=True).uncheck()
        field("材料原文").fill(PRIVATE)
        hit("仅用圈内文字接力")
        expect(field("圈内原句")).to_have_value("")
        hit("取消接力")
    hit("仅用圈内文字接力")
    if check:
        hit("试读圈内文字")
        expect(field("圈内原句")).not_to_have_value("",timeout=60000)
        assert "3617" not in field("圈内原句").input_value()
    field("圈内原句").fill(QUOTE if not check else "临时误识别的原句")
    field("纸面页码").fill(PAGE)
    field("接力课程").fill("高等数学")
    field("接力问题").fill(QUESTION)
    hit("预览接力范围")
    expect(app.btn("确认保存接力")).to_be_disabled()
    if check:
        p.locator("dialog input[type=checkbox]").check()
        hit("返回改字")
        field("圈内原句").fill(QUOTE)
        hit("预览接力范围")
        expect(app.btn("确认保存接力")).to_be_disabled()
    preview=p.locator("dialog").inner_text()
    assert QUOTE in preview and PRIVATE not in preview and "3617" not in preview
    p.locator("dialog input[type=checkbox]").check()
    hit("确认保存接力")
    see("疑问详情")
    expect(p.get_by_role("heading",name=LABEL,exact=True)).to_be_visible()
    return p.url.split("#/")[-1]

def checked_state(p):
    return p.evaluate("""async()=>{
        const read=req=>new Promise((ok,no)=>{req.onsuccess=()=>ok(req.result);req.onerror=()=>no(req.error)})
        const base='shiwen-1:'+new URL('./',location.href).pathname
        const scoped=(await indexedDB.databases()).filter(d=>d.name.startsWith(base+':account-'))
        if(scoped.length>1)throw Error('not a fresh profile')
        const db=await read(indexedDB.open(scoped[0]?.name??base))
        try{
            const tx=db.transaction(['state','media'])
            const [s,bytes]=await Promise.all([read(tx.objectStore('state').get('data')),read(tx.objectStore('media').count())])
            const e=s.entries.filter(x=>x.sourceName.startsWith('纸面接力 · '))
            return {records:e.length,media:bytes,plans:e.some(x=>Object.values(x.due).some(Boolean)),
                attempts:e.reduce((n,x)=>n+x.attempts.length,0),leak:e.some(x=>[x.text,x.course,x.prompt,x.sourceName,x.note].some(s=>s.includes('3617')))}
        }finally{db.close()}
    }""")
