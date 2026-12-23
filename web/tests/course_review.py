"""Offline reading of two Beta 5 snapshots, then one separate answer to the corrected item."""
import json
import subprocess
from pathlib import Path

from playwright.sync_api import expect
from web_harness import checkpoint, scenario

fixture = Path(__file__).resolve().parents[2] / "tools/fixtures/course-review-beta5.json"
before = json.loads(fixture.read_text(encoding="utf8"))
calculus, structures = before["sheets"]

with scenario("course_review") as app:
    ctx = app.study_context(viewport={"width": 375, "height": 812}, is_mobile=True, has_touch=True)
    app.page = p = app.newtab(ctx)
    sends = []
    p.on("request", lambda r: sends.append(r.method) if r.method == "POST" else None)
    app.goto("semester/calculus~12.3")
    app.wait_offline_ready()
    ctx.set_offline(True)

    def workbook(seed=None):
        return p.evaluate("""seed => new Promise((done, fail) => {
            const req = indexedDB.open("shiwen-1:" + new URL("./", location.href).pathname)
            req.onerror = () => fail(req.error)
            req.onsuccess = () => {
                const db = req.result
                const tx = db.transaction("state", seed ? "readwrite" : "readonly")
                const state = tx.objectStore("state")
                const get = state.get("data")
                let result
                get.onsuccess = () => {
                    const data = get.result
                    if (seed) {
                        if (data.workbook.sheets.length || data.workbook.drafts.length) return tx.abort()
                        data.workbook = seed
                        data.rev++
                        state.put(data, "data")
                    }
                    result = data.workbook
                }
                tx.onabort = () => fail("seed requires a fresh test profile")
                tx.oncomplete = () => { db.close(); done(result) }
            }
        })""", seed)

    workbook(before)
    p.reload(wait_until="networkidle")
    app.goto("workbook/calculus")
    app.see("错题回看 0")
    app.see("待核实与勘误 1")
    app.hit("复习安排 1")
    app.see("暂停中")
    app.hit("批注与收藏 1")
    app.see("注意两个端点")
    app.goto("marked/" + calculus["id"])
    app.see("旧题有歧义 · 暂不计分")
    app.see("包含全部点，也包含 1。")
    app.see("已暂停复习")
    app.see("未计入 1 题")
    expect(p.get_by_text("右端是调和级数", exact=False)).not_to_be_visible()
    p.get_by_text("查看当时的反馈与参考", exact=True).click()
    app.see("右端是调和级数")
    p.get_by_text("查看当时的反馈与参考", exact=True).click()
    assert p.evaluate("document.documentElement.scrollWidth <= innerWidth + 1")
    p.screenshot(path=app.out / "ambiguous.png", animations="disabled")
    checkpoint("Old sheet stays readable and neutral, only the learner's paused date remains")
    app.hit("用修订题重答")
    app.see("以下哪个区间恰好是")
    p.locator(".sw-options button").filter(has=p.get_by_text("[−1,1)", exact=True)).click()
    app.hit("提交再看解析")
    app.see("客观题 1 / 1 分")
    app.see("选择正确")
    p.screenshot(path=app.out / "retry.png", animations="disabled")
    p.reload(wait_until="networkidle")
    app.see("客观题 1 / 1 分")
    state = workbook()
    assert len(state["sheets"]) == 3
    assert state["sheets"][1:] == before["sheets"]
    assert state["notes"] == before["notes"] and state["dates"] == before["dates"]
    row = state["sheets"][0]["results"][0]
    assert row["status"] == "yes" and not row["help"] and "恰好是" in row["question"]
    app.goto("marked/" + calculus["id"])
    app.see("选择包含全部收敛点的区间")
    p.set_viewport_size({"width": 390, "height": 1096})
    p.evaluate("window.scrollTo({top: 0, behavior: 'instant'})")
    expect(app.btn("用修订题重答")).to_be_in_viewport()
    p.screenshot(path=app.out / "retained.png", animations="disabled")
    p.set_viewport_size({"width": 375, "height": 812})
    app.goto("marked/" + structures["id"])
    app.see("原解析缺少前提")
    app.see("还要说明是否保序")
    app.hit("符合要点")
    expect(app.btn("符合要点")).to_have_attribute("aria-pressed", "true")
    app.hit("用修订题重答")
    app.see("保持两侧内部的相对顺序")
    assert workbook()["sheets"][1:] == before["sheets"]
    assert not sends
    checkpoint("The retry is separate, history survives reload and the old open answer can be assessed afresh")
    ctx.close()

    # A second, independent profile starts at the home screen with a semester of prior work.
    semester = json.loads(subprocess.check_output(
        ["node", "--experimental-strip-types", str(Path(__file__).with_name("semester_seed.mjs"))]
    ))
    assert all(len(semester[key]) == 80 for key in ("sheets", "visits", "notes"))
    assert len({s["course"] for s in semester["sheets"]}) == 5
    draft, = semester["drafts"]
    ctx = app.study_context(viewport={"width": 375, "height": 812}, is_mobile=True, has_touch=True)
    app.page = p = app.newtab(ctx)
    p.on("request", lambda r: sends.append(r.method) if r.method == "POST" else None)
    app.goto("semester/calculus~12.3")
    app.wait_offline_ready()
    ctx.set_offline(True)
    workbook(semester)
    p.close()
    app.page = p = app.newtab(ctx)
    p.on("request", lambda r: sends.append(r.method) if r.method == "POST" else None)
    app.goto()
    resume = p.get_by_role("button").filter(has_text=draft["name"])
    expect(resume).to_contain_text("做到第 2 题")
    expect(resume).to_be_in_viewport()
    resume.click()
    response = p.locator(".sw-response textarea")
    expect(response).to_have_value(draft["items"][1]["answer"])
    app.hit("上一题")
    expect(response).to_have_value(draft["items"][0]["answer"])
    app.hit("下一题")
    response.fill("令 u = 2x，再求 x 的取值范围。")
    app.hit("保存退出")
    app.goto()
    resume.click()
    expect(response).to_have_value("令 u = 2x，再求 x 的取值范围。")
    app.hit("准备交卷")
    app.hit("确认交卷")
    app.see(draft["items"][0]["answer"])
    p.reload(wait_until="networkidle")
    app.see("令 u = 2x，再求 x 的取值范围。")
    after = workbook()
    assert not after["drafts"] and after["sheets"][0]["id"] == draft["id"]
    assert after["sheets"][1:] == semester["sheets"]
    for key in ("visits", "notes"):
        assert after[key] == semester[key]
    assert not sends
    checkpoint("16 synthetic weeks, 5 subjects: offline home to question 2, saved edit and a single graded sheet")
    ctx.close()
