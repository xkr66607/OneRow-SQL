"""Browser walk-through using only bundled content and synthetic entries. Calendar is controlled."""

import json
from datetime import UTC, datetime
from pathlib import Path

from playwright.sync_api import expect
from web_harness import checkpoint, scenario

root = Path(__file__).resolve().parents[2]
data = json.loads((root / "courses/linear.json").read_text(encoding="utf8"))
bank = data["lessons"][0]["questions"]


def next_day(n, minute=0):
    return datetime(2026, 12, n, 1, minute, tzinfo=UTC)


def scroll_fit(p):
    assert p.evaluate(
        "document.documentElement.scrollWidth <= window.innerWidth + 1"
    ), p.url


with scenario("academy") as app:
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844},
        has_touch=True,
        is_mobile=True,
        timezone_id="Asia/Shanghai",
        accept_downloads=True,
        reduced_motion="reduce",
    )
    app.page = p = app.newtab(ctx)
    p.clock.set_fixed_time(next_day(18))
    sent = []
    p.on("request", lambda r: sent.append(r.url) if r.method == "POST" else None)
    app.goto()
    p.locator(".sw1-more > summary").click()
    app.see("方程组何时无解")
    app.shot("start")
    assert "今天没有到期任务" not in p.locator("body").inner_text()
    assert app.btn("开始这一课").evaluate(
        "e=>getComputedStyle(e).transitionDuration"
    ) in ("0s", "1e-05s", "0.00001s")
    p.evaluate("navigator.serviceWorker.ready.then(r=>r.scope)")
    p.reload(wait_until="networkidle")
    ctx.set_offline(True)
    p.reload(wait_until="networkidle")
    app.see("离线使用中")
    p.locator(".sw1-more > summary").click()
    app.btn("开始这一课").tap()
    app.see("相交 · 唯一解")
    app.btn("减小系数 a").tap()
    app.see("平行 · 无解")
    app.btn("减小常数 b").tap()
    app.see("重合 · 无穷多解")
    app.hit("一定无解")
    app.hit("试 a = 1，b = 3")
    app.hit("试 a = 1，b = 2")
    app.see("b = 2 是反例")
    note = "两行同时除以非零常数不改变解集"
    app.field("本节笔记").fill(note)
    app.see("笔记已存到本机")
    p.reload(wait_until="networkidle")
    app.see("重合 · 无穷多解")
    app.see("b = 2 是反例")
    expect(app.field("本节笔记")).to_have_value(note)
    app.hit("看分步讲义")
    app.see("对照两个例子")
    app.hit("自己做一道")
    app.hit("开始独立练习")
    app.see(bank[0]["prompt"])
    assert bank[0]["why"] not in p.locator("body").inner_text()
    app.hit("给我一步提示")
    app.see(bank[0]["hint"])
    app.field("我的判断依据").fill("同一个量无法同时等于 2 和 3。")
    p.locator(".answer-options button").nth(bank[0]["answer"]).tap()
    app.see("进度已存本机")
    p.reload(wait_until="networkidle")
    app.see(bank[0]["hint"])
    expect(app.field("我的判断依据")).to_have_value("同一个量无法同时等于 2 和 3。")
    expect(p.locator(".answer-options [aria-pressed=true]")).to_have_count(1)
    app.btn("提交答案").evaluate("(e)=>{e.click();e.click()}")
    app.see("提示后答对")
    app.see(bank[0]["why"])
    app.shot("explained")
    app.goto("history")
    expect(p.locator(".recap .queueitem")).to_have_count(1)
    checkpoint(
        "offline first lesson, three linear-system states, saved note, hint survives reload, double submit only one attempt"
    )
    p.clock.set_fixed_time(next_day(19))
    p.goto(app.base + "#/today")
    p.reload(wait_until="networkidle")
    app.see("隔日复测")
    assert not p.locator(".previewlab").count()
    p.locator(".queueitem").filter(has_text="隔日复测").first.click()
    item = bank[9]
    app.see(item["prompt"])
    assert bank[0]["why"] not in p.locator("body").inner_text()
    assert bank[0]["prompt"] not in p.locator("body").inner_text()
    expect(p.locator(".answer-options [aria-pressed=true]")).to_have_count(0)
    p.locator(".answer-options button").nth(item["answer"]).tap()
    app.see(item["basis"]["prompt"])
    p.locator(".basis-options button").nth(item["basis"]["answer"]).tap()
    app.hit("提交答案")
    app.see("隔日独立答对")
    app.see("对比上一次")
    app.hit("这题有疑问")
    app.field("待核实的原因").fill("需要重新检查两条线的方向")
    app.hit("保存待核实")
    app.see("已暂停判定")
    app.hit("处理待核实")
    app.hit("核对完成，恢复判定")
    app.see("隔日独立答对")
    checkpoint(
        "calendar simulation, new hidden transfer, challenged item suppressed and judgement restored"
    )
    app.goto("course/linear")
    app.hit("加入我的课程")
    app.hit("已加入 · 退出")
    app.see("保留个人笔记")
    app.hit("退出课程")
    app.goto("learn/lin1")
    expect(app.field("本节笔记")).to_have_value(note)
    app.goto("course/linear")
    with p.expect_download() as download:
        app.hit("下载速查表")
    content = download.value.path().read_text(encoding="utf8")
    assert all(t["title"] in content for t in data["lessons"]) and note not in content
    app.goto("today")
    p.locator(".sw1-more > summary").click()
    app.hit("考前练习")
    app.hit("短课组卷 5 科 · 15 节")
    app.hit("期中模拟")
    app.hit("B 卷")
    app.hit("清空选择")
    for i in (1, 4):
        p.locator(".checklesson input").nth(i).check()
    app.field("可用时间").select_option("1")
    app.field("目标题量").select_option("3")
    app.see("覆盖 2 / 2 节")
    p.locator(".save-scope summary").click()
    app.field("范围依据").fill("模拟通知 · 只考两章")
    app.hit("保存所选范围")
    app.see("已在本机记下")
    app.hit("开始计时练习")
    q = data["lessons"][1]["questions"][1]
    app.see(q["prompt"])
    expect(app.btn("给我一步提示")).to_have_count(0)
    assert q["why"] not in p.locator("body").inner_text()
    p.locator(".answer-options button").nth((q["answer"] + 1) % 3).tap()
    app.hit("下一题")
    app.see(data["lessons"][4]["questions"][1]["prompt"])
    app.see("进度已存本机")
    app.hit("稍后继续")
    p.reload(wait_until="networkidle")
    p.locator(".pendingone").first.click()
    app.see("已答 1/3")
    p.clock.set_fixed_time(next_day(19, 2))
    app.see("未答 2 题")
    expect(p.locator(".breakdown")).to_have_count(3)
    app.see(q["why"])
    app.hit("我的错题本")
    expect(p.locator(".miss-row")).to_have_count(1)
    app.hit("重做")
    app.see(q["prompt"])
    p.locator(".answer-options button").nth(q["answer"]).click()
    app.hit("提交试卷")
    app.see("未用提示答对")
    app.hit("我的错题本")
    app.see("目前没有待重练的错题")
    app.goto("exam/linear")
    expect(p.locator(".checklesson input:checked")).to_have_count(2)
    checkpoint(
        "leave preserves annotations, reference excludes private note, custom B paper, timer auto-finish, wrong-only retry"
    )
    app.goto()
    p.locator(".sw1-more > summary").click()
    app.field("随手记下疑问").fill("线程为什么还要独立的栈？")
    app.hit("保存疑问")
    app.hit("提示一步")
    app.see("共享虚拟地址空间")
    app.hit("问 AI")
    app.see("还没有连接模型")
    p.locator("dialog .match").click()
    app.see("局部")
    app.hit("动手试一试")
    app.see("B 调入 f(9)")
    app.btn("增大执行到第几步").tap()
    app.btn("增大执行到第几步").tap()
    app.see("A 的 g 仍在")
    app.shot("stacks")
    app.hit("搜索")
    app.field("输入搜索内容").fill("线代期中考不考特征值？")
    app.see("无法确认本班考试范围")
    app.see("特征方向与特征值")
    app.hit("关闭")
    app.goto("learn/soc2")
    app.field("本节笔记").fill("总量不能单独证明因果。")
    p.locator(".notebook summary").click()
    app.see("每项 1 分")
    app.see("笔记已存到本机")
    p.reload(wait_until="networkidle")
    expect(app.field("本节笔记")).to_have_value("总量不能单独证明因果。")
    assert not sent, sent
    checkpoint(
        "no course or AI POST, thread example, class scope refusal and open response self-check offline"
    )
    ctx.close()
    ctx = app.browser.new_context(
        viewport={"width": 1464, "height": 939}, has_touch=True
    )
    app.page = p = app.newtab(ctx)
    app.goto()
    btn = app.btn("直接找课")
    box = btn.bounding_box()
    p.mouse.move(box["x"] + 10, box["y"] + 12)
    p.mouse.down()
    assert btn.evaluate("e=>e.matches(':active')")
    p.mouse.move(18, 8, steps=4)
    p.mouse.up()
    assert "#/today" in p.url
    app.shot("course-first")
    p.locator(".sw1-more > summary").click()
    app.hit("其他待办 · 切换为任务优先")
    app.see("其他待办 · 切换为课程优先")
    app.shot("task-first")
    p.reload(wait_until="networkidle")
    p.locator(".sw1-more > summary").click()
    app.see("其他待办 · 切换为课程优先")
    app.hit("直接找课")
    app.hit("互动短课 5 科 · 15 节")
    p.locator(".booklist .course-line").first.click()
    app.hit("考前练习")
    app.see("期末模拟")
    app.shot("exam")
    checkpoint(
        "pointer press then slide off cancels, task-first saved and course-first path both reach exam"
    )
    courses = [
        json.loads(f.read_text(encoding="utf8"))
        for f in (root / "courses").glob("*.json")
    ]
    routes = (
        ["today", "courses", "shorts", "exam/linear", "history", "review"]
        + ["course/" + b["id"] for b in courses]
        + ["learn/" + t["id"] for b in courses for t in b["lessons"]]
    )
    total = 0
    for size in (320, 390, 768, 1024, 1440):
        p.set_viewport_size({"width": size, "height": 850})
        for dest in routes:
            p.evaluate("s=>location.hash='#/'+s", dest)
            p.locator(
                (
                    ".workbench"
                    if dest.startswith("learn/")
                    else ".planner"
                    if dest.startswith("exam/")
                    else ".sw-finder"
                    if dest == "courses"
                    else ".booklist"
                    if dest == "shorts"
                    else ".chapters"
                    if dest.startswith("course/")
                    else ".recap"
                    if dest == "history"
                    else ".sw1-head"
                    if dest == "today"
                    else ".study-tasks"
                )
            ).first.wait_for(state="attached")
            if dest.startswith("learn/"):
                title = next(
                    t["title"]
                    for b in courses
                    for t in b["lessons"]
                    if t["id"] == dest[6:]
                )
                expect(p.locator("h1")).to_have_text(title)
                expect(p.locator(".diagram")).to_have_count(1)
                assert "NaN" not in p.locator(".diagram").inner_html()
            elif dest.startswith("course/"):
                expect(p.locator("h1")).to_have_text(
                    next(b["name"] for b in courses if b["id"] == dest[7:])
                )
            scroll_fit(p)
            total += 1
    checkpoint(
        f"{total} responsive checks including all 15 experiments at 320 to 1440px"
    )
    ctx.close()
