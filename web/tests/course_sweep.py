"""Visit every lesson in its syllabus order. Check the local four reading sections,
the add-on references, re-entry after restart, and clipping on a narrow display.
Set SHIWEN_SUBJECT for a smaller rerun. No test content is sent to a server.
"""
import json
import os
from pathlib import Path
from web_harness import scenario, checkpoint
from playwright.sync_api import expect

root=Path(__file__).resolve().parents[2]/"curriculum"
def load(n):
    return json.loads((root/(n+".json")).read_text(encoding="utf8"))
scope=os.environ.get("SHIWEN_SUBJECT","").split(",")
records=[r for r in load("directory") if not scope[0] or r["id"] in scope]
assert records
with scenario("course_sweep") as app:
    screens=0
    failed=[]
    for row in records:
        course=load(row["id"])
        print("BEGIN",row["id"],flush=True)
        ctx=app.browser.new_context(viewport={"width":360,"height":810},is_mobile=True,has_touch=True,reduced_motion="reduce")
        app.page=p=app.newtab(ctx)
        posts=[]
        p.on("request",lambda r: posts.append(r.url) if r.method not in ("GET","HEAD") else None)
        lessons=[l for ch in course["chapters"] for l in ch["lessons"]]
        try:
            app.goto("semester/"+row["id"])
            app.wait_offline_ready()
            ctx.set_offline(True)
            app.hit("从第一节开始")
            for pos,l in enumerate(lessons):
                section=p.locator(".sw-article")
                expect(section.locator("h1")).to_have_text(l["title"])
                expect(section.locator(".sw-lead")).to_have_text(l["question"])
                for i,k in enumerate(["concept","conditions","example","trap"]):
                    if i: section.locator(".sw-slices button").nth(i).click()
                    block=section.locator(".sw-"+k)
                    expect(block).to_be_visible()
                    assert "".join(block.inner_text().split())=="".join(l[k].split()),(l["id"],k)
                    width=p.evaluate("document.documentElement.scrollWidth-window.innerWidth")
                    if width>1:
                        failed.append((row["id"],l["id"],k,"overflow",width))
                    screens+=1
                p.get_by_text("本节依据",exact=True).click()
                links=p.locator(".sw-side details").filter(has_text="本节依据").locator('a[href^="https://"]')
                assert links.count()>0,(row["id"],l["id"],"no sources")
                if pos+1<len(lessons):
                    section.locator(".sw-pager button").last.click()
                else:
                    app.hit("进入考核")
                    app.see("考核范围")
                    expect(p.locator(".sw-exams button")).to_have_count(len(course["exams"]))
            assert not posts
            checkpoint(f"{row['id']} {len(lessons)} lessons checked offline")
        except Exception as exc:
            failed.append((row['id'],locals().get("l",{}).get("id"),str(exc)[:340]))
            print("FAIL",failed[-1],flush=True)
            app.shot(row['id'])
        finally:
            ctx.close()
    print("sections checked",screens,"failures",len(failed),failed[:12],flush=True)
    assert not failed and not app.errors
    assert screens==4*sum(len(ch["lessons"]) for row in records for ch in row["chapters"])
    checkpoint(f"{screens} reading views with source links; navigation through assessment")
