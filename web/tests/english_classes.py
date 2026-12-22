"""Use two tracks of one published English schedule, excluding orientation and review."""
from playwright.sync_api import expect
from web_harness import checkpoint, scenario

with scenario("english_classes") as app:
    ctx = app.browser.new_context(viewport={"width": 360, "height": 790}, is_mobile=True,
                                  has_touch=True, reduced_motion="reduce")
    app.page = p = app.newtab(ctx)
    hit, see, field = app.hit, app.see, app.field
    posts = []
    p.on("request", lambda req: posts.append(req.url) if req.method == "POST" else None)
    app.goto()
    app.wait_offline_ready()
    ctx.set_offline(True)

    for cohort, units in (("A", [1, 2, 3, 4, 5, 6, 7]), ("B", [1, 2, 3, 4, 5, 7])):
        app.goto("semester/english")
        p.locator(".sw-range .sw-settings-line").click()
        if cohort == "B":
            hit("另存新学期")
        field("教学班").fill(cohort + " 班")
        field("学期").fill("2026 秋")
        field("本校课程名").fill("大学英语综合英语")
        field("按课次对照").fill("\n".join(f"单元 {u}：第{u}章" for u in units))
        field("依据与日期").fill(f"杉达第一学期 {cohort} 班教学主线，个人换算")
        hit("保存本班范围")
        see(f"本班已匹配 {3*len(units)} 节")
        p.reload()
        p.locator(".sw-local-range input").check()
        expect(p.locator(".sw-chapter")).to_have_count(len(units))
        expect(p.locator(".sw-chapter").filter(has_text="从误会到澄清")).to_have_count(1)
        expect(p.locator(".sw-chapter").filter(has_text="标签、家庭")).to_have_count(int(cohort == "A"))
        app.goto("assess/english")
        hit("章节组卷")
        see(f"只从本班匹配的 {3*len(units)} 节中选题")
        field("目标题量").fill("100")
        # Units 1 and 3 each contain an additional practice item.
        total = 7 * len(units) + 2
        see(f"覆盖 {len(units)} / {len(units)} 个所选章")
        see(f"{total} 题 · {51 if cohort == 'A' else 0} 题无入卷记录")
        if cohort == "B":
            p.get_by_role("checkbox", name="排除原题和旧版同号待核题").check()
            expect(p.get_by_role("button", name="开始作答")).to_be_disabled()
            p.get_by_role("checkbox", name="排除原题和旧版同号待核题").uncheck()
        assert p.evaluate("document.documentElement.scrollWidth<=innerWidth+1")
        p.screenshot(path=app.out/(cohort+".png"), animations="disabled")
        hit("开始作答")
        see("1.1")
        checkpoint(f"{cohort}: {len(units)} units, {total} tasks, no repeated prompt considered new")
    app.goto("semester/english~7.2")
    see("区分本人所见、转述与动机")
    assert not posts
    checkpoint("Offline after reloading, Unit 7 accessible in B, no POST")
    ctx.close()
