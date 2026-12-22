"""A deliberately misgraded fixture from an older, synthetic first edition."""
from web_harness import scenario, checkpoint
from playwright.sync_api import expect

with scenario("course_updates") as app:
    ctx = app.browser.new_context(viewport={"width":380,"height":832},is_mobile=True,has_touch=True)
    app.page=p=app.newtab(ctx)
    hit,see,goto=app.hit,app.see,app.goto
    goto("semester/calculus~1.2")
    app.wait_offline_ready()
    ctx.set_offline(True)
    hit("例题推演")
    hit("这处有疑问")
    app.field("疑点说明").fill("本例辅助条件还没有核对")
    hit("保存勘误")
    see("已存入本机勘误")
    goto("workbook/calculus")
    hit("待核实与勘误 1")
    hit("撤回反馈")
    hit("确认撤回反馈")
    see("待核实与勘误 0")
    p.reload(wait_until="networkidle")
    see("待核实与勘误 0")
    checkpoint("Withdraw saved local feedback and reopen")
    await_name=p.evaluate("""()=>new Promise((yes,no)=>{
        const req=indexedDB.open("shiwen-1:"+new URL("./",location.href).pathname)
        req.onsuccess=()=>{
          const db=req.result, tx=db.transaction("state","readwrite"),store=tx.objectStore("state")
          const read=store.get("data")
          const name=crypto.randomUUID()
          tx.oncomplete=()=>{db.close();yes(name)}
          tx.onabort=()=>no("aborted")
          read.onsuccess=()=>{
            const state=read.result,w=state.workbook,old=w.visits.find(x=>x.course==="calculus"&&x.lesson==="1.2")
            if(!old?.opened?.example||!old.opened.concept){tx.abort();return}
            old.version="fixture-1"
            old.opened.example="旧例的中间一行"
            w.visits.push({...old,course:"physics",id:crypto.randomUUID()})
            w.sheets.push({id:name,lesson:"1.1",course:"calculus",version:"fixture-1",name:"试验版勘误卷",at:old.at,started:old.at,form:"one",minutes:0,spent:0,index:0,results:[
             {key:"t:1.1",pick:2,answer:"别忘记零。",help:true,lesson:"1.1",status:"no",question:"先计算 3−x，再取平方根，实数输入允许哪些 x？",points:1,chosen:"x≤3",right:"x<3",explain:"旧稿忽略零。",why:"旧稿误判。",rubric:[]}
            ]})
            state.rev++
            store.put(state,"data")
          }
        }
    })""")
    p.reload(wait_until='networkidle')
    goto('semester/calculus')
    panel=p.locator('.sw-updates')
    panel.locator('summary').click()
    see('2 处，可恢复 1 题')
    see('旧例的中间一行')
    see('旧稿忽略零')
    app.shot('review')
    hit('确认恢复计分')
    see('已按本版恢复原题分值')
    hit('查原答卷')
    p.wait_for_url('**/#/marked/'+await_name)
    see('客观题 1 / 1 分')
    see('借助帮助 · 选择正确')
    see('别忘记零')
    p.reload(wait_until='networkidle')
    see('客观题 1 / 1 分')
    goto('semester/calculus')
    panel.locator('summary').click()
    hit('撤销这次更正')
    see('可恢复 1 题')
    hit('查原答卷')
    see('客观题 0 / 1 分')
    see('旧稿忽略零')
    assert not app.errors
    checkpoint('Synthetic old lesson and misgraded selection in same profile, restore and undo, original help and text')
    ctx.close()
