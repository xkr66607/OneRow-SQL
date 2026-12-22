"""Thirty guest flows against real built assets, with different middle lessons per browser.
Uses generated answers for UI checks only. This is not a learning-effect study.
"""
from pathlib import Path
from time import monotonic
import json
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

catalogue = Path(__file__).resolve().parents[2] / "curriculum"
def data(key):
    return json.loads((catalogue / (key + ".json")).read_text(encoding="utf8"))

with scenario("all_courses") as app:
    ctx = app.browser.new_context(viewport={"width":380,"height":840},is_mobile=True,has_touch=True,reduced_motion="reduce")
    app.page=p=app.newtab(ctx)
    other="Edg/" in p.evaluate("navigator.userAgent")
    sent = []
    p.on("request", lambda r: sent.append(r.url) if r.method not in ("GET","HEAD") else None)
    app.goto()
    app.wait_offline_ready()
    ctx.set_offline(True)
    fit=lambda: p.evaluate("document.documentElement.scrollWidth<=window.innerWidth+1")
    def response(t,i):
        expect(p.locator("#sw-prompt")).to_have_text(t["question"])
        assert t["explain"] not in p.locator(".sw-quiz").inner_text()
        if "options" in t:
            pick=(t["correct"]+i)%len(t["options"])
            expect(p.locator(".sw-options button")).to_have_count(len(t["options"]))
            p.locator(".sw-options button").filter(has=p.get_by_text(t["options"][pick],exact=True)).click()
            return t["options"][pick]
        answer=f"自动化验收第{i}项，请按量规人工判断。"
        p.locator(".sw-response textarea").fill(answer)
        return answer
    for n,c in enumerate(data('directory')):
        key=c["id"]
        raw=data(key)
        middle=[l for ch in raw["chapters"][1:] for l in ch["lessons"] if 'options' in l["training"] and not l.get("steps")]
        assert len(middle)>=2
        l=middle[(len(middle)//2+n*7+int(other))%len(middle)]
        t0=monotonic()
        print("OPEN",key,l["id"],flush=True)
        app.goto("semester/"+key+"~"+l["id"])
        app.see(l["question"])
        app.hit("例题推演")
        app.see(l["example"].splitlines()[0][:43])
        assert fit(),(key,"lesson")
        app.hit("做随堂练习")
        t=l["training"]
        chosen=response(t,n%2)
        if n%5==0:
            expect(p.locator(".sw-options button[aria-pressed=true]")).to_have_count(1)
            p.reload()
            expect(p.locator(".sw-options button[aria-pressed=true]")).to_contain_text(chosen)
        app.hit("提交再看解析")
        expect(p.locator(".sw-exposition").first).to_contain_text(t["explain"])
        app.see("选择正确" if n%2==0 else "选择有误")
        app.hit("换个情境试试")
        another=l["transfer"]
        chosen=response(another,n+1)
        app.hit("提交再看解析")
        expect(p.locator(".sw-exposition").first).to_contain_text(another["explain"])
        expect(p.locator(".sw-mine").first).to_contain_text(chosen)
        assert fit(),(key,"transfer")
        app.hit("再练一组")
        app.see("考核范围")
        i=0 if other else -1
        exam=raw["exams"][i]
        p.locator(".sw-exams button").nth(i).click()
        app.hit("开始作答")
        items=exam["tasks"]
        titles=[]
        for pos,it in enumerate(items):
            titles.append(response(it,pos+1))
            if pos==0 and n%7==0:
                app.hit("保存退出")
                p.locator(".sw-work button").filter(has_text="继续未交卷").first.click()
                expect(p.locator("#sw-prompt")).to_have_text(it["question"])
                if "options" in it:
                    expect(p.locator(".sw-options button[aria-pressed=true]")).to_contain_text(titles[-1])
                else: expect(p.locator(".sw-response textarea")).to_have_value(titles[-1])
            if pos+1<len(items):app.hit("下一题")
        app.hit("准备交卷")
        app.hit("确认交卷")
        expect(p.locator(".sw-marked")).to_have_count(len(items))
        for j,t in enumerate(items):
            row=p.locator(".sw-marked").nth(j)
            expect(row.locator(".sw-mine")).to_contain_text(titles[j])
            expect(row.locator(".sw-exposition")).to_contain_text(t["explain"])
        assert fit(),(key,"sheet")
        checkpoint(f"{key} {l['id']} -> {exam['title']} -> {len(items)} answers in {monotonic()-t0:.1f}s")
    assert not sent and not app.errors
    checkpoint("30 local guest lesson + practice + transfer + full exam runs without POST")
    ctx.close()
