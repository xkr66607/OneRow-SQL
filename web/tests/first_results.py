"""Cold context, loopback, pre-written inputs. Timings do not measure a student's reading speed."""
import json
import re
import statistics
import time
from pathlib import Path
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

source = """daily = [9, 4, 7, 3, 8, 5]
current = 20
for pos in range(1, 3):
    current += daily[pos]
print(current)"""
data = json.loads((Path(__file__).resolve().parents[2] / "curriculum/calculus.json").read_text(encoding="utf8"))
lesson = next(l for ch in data["chapters"] for l in ch["lessons"] if l["id"] == "12.3")


with scenario("first-results") as app:
    rows = []
    for i in range(3):
        for task in ("section", "program"):
            ctx = app.study_context(viewport={"width":390,"height":844}, is_mobile=True, has_touch=True,
                                    timezone_id="Asia/Shanghai", reduced_motion="reduce")
            app.page = p = app.newtab(ctx)
            calls = []
            p.on("request", lambda r: calls.append(r.method) if r.method not in ("HEAD", "GET") else None)
            begin = time.perf_counter()
            p.goto(app.base, wait_until="domcontentloaded")
            expect(app.btn("找课程学").first).to_be_visible()
            home = time.perf_counter()
            if task == "section":
                app.hit("找课程学")
                app.field("查找公共课程").fill("高数幂级数")
                p.locator(".sw-matches button").filter(has_text="12.3").first.click()
                expect(p.locator(".sw-section-index")).to_have_text("第 12.3 节")
                app.see(lesson["question"])
                first = time.perf_counter()
                app.hit("例题推演")
                expect(app.btn("例题推演")).to_have_attribute("aria-pressed","true")
                app.hit("推演 · 第 1 步")
                steps = 5
            else:
                p.get_by_role("button",name=re.compile("^我的实验")).first.click()
                p.get_by_role("button", name=re.compile("^跑一段循环")).first.click()
                app.hit("推演我的 Python")
                app.field("我的 Python 代码").fill(source)
                app.field("预测运行结果").fill("24 31")
                app.hit("提交预测并推演")
                app.see("逐轮累计值都相符")
                first = time.perf_counter()
                app.field("直接停在第几轮").select_option("2")
                app.see("最终值 31")
                steps = 7
            end = time.perf_counter()
            assert not calls, calls
            assert p.evaluate("document.documentElement.scrollWidth<=innerWidth+1")
            row = {"task":task, "round":i+1, "actions":steps, "homeMs":round((home-begin)*1000),
                   "resultMs":round((first-begin)*1000), "finishMs":round((end-begin)*1000)}
            rows.append(row)
            print(json.dumps(row), flush=True)
            ctx.close()

    (app.out / "times.json").write_text(json.dumps(rows, indent=2), encoding="utf8")
    for task in ("section", "program"):
        trio = [r for r in rows if r["task"] == task]
        checkpoint(task + " median " + str([statistics.median(r[k] for r in trio)
                                           for k in ("homeMs","resultMs","finishMs")]))
