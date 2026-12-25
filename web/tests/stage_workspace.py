"""Run against a local, built site with an isolated Chromium profile. No gateways or API keys."""
import argparse
import json
import re
from pathlib import Path
from urllib.parse import urlparse
from playwright.sync_api import expect, sync_playwright

parser = argparse.ArgumentParser()
parser.add_argument("url")
parser.add_argument("--channel", default="chrome")
parser.add_argument("--out", type=Path)
parser.add_argument("--old", type=Path, help="Optional synthetic beta browser state on the same path")
args = parser.parse_args()
assert urlparse(args.url).hostname in ("localhost", "127.0.0.1")
if args.out:
    args.out.mkdir(parents=True, exist_ok=False)
passed = []
errors = []
outgoing = []


def check(item):
    passed.append(item)
    print("ok", item, flush=True)


def screenshot(page, name):
    if args.out:
        page.evaluate("document.fonts.ready")
        page.screenshot(path=args.out / (name + ".png"), animations="disabled")


def button(where, name):
    return where.get_by_role("button", name=name, exact=True).first


def route(page, name):
    expect(page).to_have_url(re.compile(r"#/" + name + r"(/|$)"))


def no_overflow(page, widths, label):
    toast = page.locator(".toast")
    if toast.is_visible() and not page.get_by_role("dialog").count():
        toast.click()
    for width in widths:
        page.set_viewport_size({"width": width, "height": 844 if width < 800 else 880})
        page.evaluate("document.fonts.ready")
        page.evaluate("() => new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)))")
        overflow = page.evaluate("""() => {
            const visible = Array.from(document.querySelectorAll('main .sw1-main,main .sw1-hero,dialog[open] .modalbody,.sw1-dock'))
              .filter(x=>x.clientWidth>0).map(x=>[x.className,x.scrollWidth - x.clientWidth])
            return [...visible,['page',document.documentElement.scrollWidth-innerWidth]].filter(x=>x[1]>1)
        }""")
        assert not overflow, (label, width, overflow)
        if label == "home" or width in (390, 1280):
            screenshot(page, f"{label}-{width}")
    page.set_viewport_size({"width": 390, "height": 844})
    check(label + " reflow " + ",".join(map(str, widths)))


def scenario(browser):
    def context(state=None):
        ctx = browser.new_context(storage_state=state, locale="zh-CN", timezone_id="Asia/Shanghai",
                                  viewport={"width": 390, "height": 844})
        ctx.set_default_timeout(7500)
        ctx.on("request", lambda r: outgoing.append((r.method, urlparse(r.url).netloc)) if
               r.method != "GET" or (r.url.startswith("http") and not r.url.startswith(args.url)) else None)
        return ctx

    if args.old:
        prior = json.loads(args.old.read_text(encoding="utf-8"))
        for record in prior["origins"]:
            record["origin"] = args.url.rstrip("/")
        old = context(prior)
        p = old.new_page()
        p.goto(args.url, wait_until="networkidle")
        expect(p.locator(".sw1-hero")).to_contain_text("二次引用能算作独立证据吗？")
        button(p.locator("main"), "继续这一步").click()
        expect(p.locator(".sw1-intro")).to_contain_text("二次引用能算作独立证据吗？")
        p.reload(wait_until="networkidle")
        expect(p.locator(".sw1-intro")).to_contain_text("二次引用能算作独立证据吗？")
        screenshot(p, "old-record")
        check("upgrade: beta record resumes after reload")
        old.close()

    ctx = context()
    page = ctx.new_page()
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.goto(args.url, wait_until="networkidle")
    main = page.locator("main")
    modal = page.get_by_role("dialog")
    nav = page.locator(".sw1-dock")
    main.locator(".sw1-hero").wait_for()
    widths = (320, 360, 390, 768, 1024, 1280)
    no_overflow(page, widths, "home")
    expect(nav.get_by_role("button")).to_have_text(["学习", "星图", "学习眼", "实验室", "我的"])

    def tap(name, where=main):
        button(where, name).click()

    def create(title, source, course, track="学知识"):
        tap("新建任务")
        tap(track, modal)
        modal.get_by_label("这次想完成什么？", exact=True).fill(title)
        modal.get_by_label("原文或材料（可选）", exact=True).fill(source)
        modal.get_by_label("所属课程（可选）", exact=True).fill(course)
        tap("开始学习", modal)
        main.locator(".sw1-paper").wait_for()
        route(page, "task")
        return page.url

    def saved(label, text):
        main.get_by_label(label, exact=True).fill(text)
        main.get_by_text("本机草稿已保存", exact=True).wait_for()
        expect(main.get_by_label(label, exact=True)).to_have_value(text)

    def resume():
        tap("回到学习任务")
        expect(page).to_have_url(owner)
        expect(main.get_by_label("我记得的内容", exact=True)).to_have_value(secret)
        expect(main.locator(".sw1-source")).to_contain_text("原文 S2")

    def tab_to(target, limit=35):
        for _ in range(limit):
            if target.evaluate("(el) => el === document.activeElement"):
                return
            page.keyboard.press("Tab")
        raise AssertionError("unreachable with Tab: " + target.inner_text()[:30])

    try:
        opener = button(main, "新建任务")
        tab_to(opener)
        page.keyboard.press("Enter")
        expect(modal).to_be_visible()
        tab_to(modal.get_by_label("这次想完成什么？", exact=True), 12)
        page.keyboard.insert_text("退出后不应保存临时任务")
        page.keyboard.press("Tab")
        expect(modal.get_by_label("原文或材料（可选）", exact=True)).to_be_focused()
        prompts = []
        page.once("dialog", lambda d: (prompts.append(d.message), d.dismiss()))
        page.keyboard.press("Escape")
        expect(modal.get_by_label("这次想完成什么？", exact=True)).to_have_value("退出后不应保存临时任务")
        page.once("dialog", lambda d: (prompts.append(d.message), d.accept()))
        page.keyboard.press("Escape")
        assert len(prompts) == 2 and all("放弃这次输入" in x for x in prompts)
        expect(modal).to_have_count(0)
        expect(opener).to_be_focused()
        expect(main).not_to_contain_text("退出后不应保存临时任务")
        check("Tab and Enter to open, Escape protects pending input and restores focus after explicit discard")
        tap("星图", nav)
        expect(main).to_contain_text("从自己的第一份材料开始")
        expect(main).not_to_contain_text("独立掌握")
        tap("学习", nav)
        tap("直接找课")
        route(page, "courses")
        tap("学习", nav)
        tap("拍题或导入")
        route(page, "capture")
        tap("学习", nav)
        check("five entrances, empty graph, course and capture routes")
        prior_title = "电容阻抗的大小由什么决定？"
        create(prior_title, "电容的容抗随频率增大而减小。", "大学物理")
        tap("学习", nav)
        topic = "低通电路为什么会削弱高频信号？"
        secret = "只留在草稿：输出取电容两端。"
        owner = create(topic, "电阻与电容串联。输出接在电容两端。频率增加时，电容阻抗会降低。", "信号与系统")
        expect(main).to_contain_text("合上原文复现")
        expect(main).to_contain_text("约 6 分钟")
        expect(main).not_to_contain_text("输出接在电容两端。")
        no_overflow(page, widths, "task")
        saved("我记得的内容", "先理清串联支路。")
        tap("查看原文")
        main.locator(".sw1-source select").select_option(index=1)
        expect(main.locator(".sw1-source")).to_contain_text("原文 S2")
        expect(main.get_by_label("我记得的内容",exact=True)).to_have_value("")
        saved("我记得的内容", secret)
        switch = button(main, "换个学法")
        tab_to(switch)
        page.keyboard.press("Enter")
        expect(modal).to_be_visible()
        tab_to(button(modal, "3 分钟"), 12)
        page.keyboard.press("Space")
        expect(button(modal, "3 分钟")).to_have_attribute("aria-pressed", "true")
        page.keyboard.press("Escape")
        expect(modal).to_have_count(0)
        expect(switch).to_be_focused()
        expect(main.get_by_label("我记得的内容", exact=True)).to_have_value(secret)
        check("keyboard switching, cancel preserves working draft and restores focus")
        tap("换个学法")
        no_overflow(page, widths, "choices")
        tap("3 分钟", modal)
        tap("练技能", modal)
        expect(modal).to_contain_text("记录一次初试和一个差异")
        tap("采用建议", modal)
        saved("初试、条件和对照标准", "保持电路和输入幅值不变。")
        tap("做研究")
        expect(main).to_contain_text("先核对一条证据的出处")
        tap("学知识")
        expect(main.get_by_label("我记得的内容",exact=True)).to_have_value(secret)
        page.reload(wait_until="networkidle")
        expect(main.get_by_label("我记得的内容",exact=True)).to_have_value(secret)
        expect(main.locator(".sw1-source")).to_contain_text("原文 S2")
        check("source and goal isolation, time, manual change, reload")
        tap("换个学法")
        tap("10 分钟", modal)
        tap("采用建议", modal)
        tap("换个学法")
        tap("今天跳过", modal)
        expect(main).to_contain_text("今天已跳过建议")
        tap("选择学法")
        tap("恢复今天的建议", modal)
        tap("换个学法")
        tap("关闭本任务推荐", modal)
        expect(main).to_contain_text("本任务已关闭推荐")
        tap("选择学法")
        tap("开启本任务推荐", modal)
        expect(main.get_by_label("我记得的内容",exact=True)).to_have_value(secret)
        check("skip, opt-out, opt-in preserve the draft")
        tap("星图")
        tap("添加关系")
        dialog_row = modal.locator(".sw1-row").filter(has_text=prior_title)
        dialog_row.click()
        expect(main.locator(".sw1-edge")).to_contain_text("先修")
        tap("移除")
        tap("撤销移除")
        expect(main.locator(".sw1-edge")).to_contain_text(prior_title)
        no_overflow(page, widths, "stars")
        main.locator(".sw1-edge .sw1-branch").first.click()
        expect(main.locator(".sw1-graph .sw1-node")).to_contain_text(prior_title)
        tap("添加关系")
        modal.locator(".sw1-row").filter(has_text=topic).click()
        expect(page.locator(".toast")).to_contain_text("循环先修")
        tap("关闭", modal)
        main.locator(".sw1-edge .sw1-branch").first.click()
        tap("继续这一步")
        expect(page).to_have_url(owner)
        check("two chapters, directed prerequisite, undo, cycle blocked, owner unchanged")
        for label, path in (("学习眼", "capture"), ("实验室", "labs"), ("我的", "settings")):
            tap(label, nav)
            route(page, path)
            resume()
        check("five entrances resume the active task without duplicating the entry")
        tap("问 AI 教师")
        expect(modal).to_contain_text("还没有连接模型")
        expect(modal).not_to_contain_text(secret)
        tap("本机分步辅导 · 不用配置", modal)
        route(page, "guide")
        expect(main).to_contain_text("本人选取 · S2")
        expect(main).not_to_contain_text(secret)
        resume()
        check("switching from the AI dialog to local help keeps S2")
        tap("分步辅导")
        route(page, "guide")
        expect(main).to_contain_text("本人选取 · S2")
        expect(main).not_to_contain_text(secret)
        resume()
        check("offline AI consent boundary and S2 in local tutor")
        tap("用原句改条件")
        route(page, "lab")
        expect(main).to_contain_text("来自第 2 句")
        expect(main).not_to_contain_text(secret)
        lab = page.url
        screenshot(page, "lab")
        resume()
        tap("继续原句实验")
        expect(page).to_have_url(lab)
        resume()
        check("same source and experiment after two open/return cycles")
        for new, again in (("对照原句", "继续原文对读"), ("对比两次尝试", "继续技能训练")):
            tap(new)
            route(page, "project")
            expect(main).not_to_contain_text(secret)
            project = page.url
            resume()
            tap(again)
            expect(page).to_have_url(project)
            resume()
            check(new + " same owner and existing project reused")
        tap("还有疑问")
        expect(main).to_contain_text("补一个前提")
        expect(main).to_contain_text("可以回查的先修关系")
        tap("星图")
        expect(main).to_contain_text("自己标记了疑问")
        expect(main).to_contain_text("0 次作答")
        expect(main).to_contain_text("关联实验")
        if page.locator(".toast").is_visible():
            page.locator(".toast").click()
        screenshot(page, "evidence")
        tap("学习", nav)
        expect(main.locator(".sw1-hero")).to_contain_text(topic)
        expect(main.locator(".sw1-hero")).to_contain_text("补一个前提")
        no_overflow(page, widths, "continue")
        check("remaining question changes next step, no independent credit")
        tap("继续这一步")
        saved("我缺少的前提", "容抗和频率的关系。")
        main.locator(".sw1-revisit").filter(has_text="去补先修").click()
        expect(main.locator(".sw1-intro")).to_contain_text(prior_title)
        saved("我记得的内容", "频率提高时，容抗减小。")
        page.reload(wait_until="networkidle")
        expect(main.get_by_label("我记得的内容",exact=True)).to_have_value("频率提高时，容抗减小。")
        screenshot(page, "prior")
        main.locator(".sw1-revisit").filter(has_text="回原任务").click()
        expect(page).to_have_url(owner)
        expect(main.locator(".sw1-source")).to_contain_text("原文 S2")
        expect(main.get_by_label("我缺少的前提",exact=True)).to_have_value("容抗和频率的关系。")
        check("study a prerequisite, reload and return to same task, source and draft")
        page.evaluate("navigator.serviceWorker.ready.then(reg => reg.active.state)")
        page.reload(wait_until="networkidle")
        assert page.evaluate("!!navigator.serviceWorker.controller")
        ctx.set_offline(True)
        page.reload(wait_until="domcontentloaded")
        expect(main.get_by_label("我缺少的前提",exact=True)).to_have_value("容抗和频率的关系。")
        saved("我缺少的前提", "断网时补充。")
        page.reload(wait_until="domcontentloaded")
        expect(main.get_by_label("我缺少的前提",exact=True)).to_have_value("断网时补充。")
        ctx.set_offline(False)
        check("service worker cold reload offline, edit and reopen")
        tap("学习", nav)
        create("这两则报道能相互印证吗？","甲报援引校方通报。乙报转载甲报。","新闻史","做研究")
        expect(main).to_contain_text("核对证据来源")
        saved("待核实的说法和出处","两则都回到同一则通报。")
        tap("记录这次尝试")
        expect(main).to_contain_text("改变条件再验证")
        tap("学习", nav)
        create("英文演讲如何减少停顿？","同一段文字，两次计时朗读。","英语表达","练技能")
        expect(main).to_contain_text("只重练一个动作")
        saved("初试、条件和对照标准","在相同的 60 秒里数停顿。")
        saved("重练后的差异或不可比之处","重练后多停了一次，不能下结论。")
        tap("记录这次尝试")
        tap("换个学法")
        tap("25 分钟",modal)
        expect(modal.locator(".sw1-suggestion")).to_contain_text("改变条件再验证")
        tap("采用建议",modal)
        check("humanities and skill tasks use distinct records and actions")

        # Use a dummy local endpoint only to inspect the consent screen. Never press send.
        tap("我的", nav)
        main.get_by_label("网关地址", exact=True).fill(args.url.rstrip("/"))
        main.get_by_label("网关口令", exact=True).fill("preview-only-local-fixture-123")
        tap("应用到本页")
        expect(main).to_contain_text("本页已配置")
        page.evaluate("hash => { location.hash = hash }", urlparse(owner).fragment)
        expect(page).to_have_url(owner)
        tap("问 AI 教师")
        expect(modal.locator(".quote input:checked")).to_have_count(1)
        expect(modal.locator(".quote:has(input:checked)")).to_contain_text("输出接在电容两端。")
        tap("预览发送范围", modal)
        expect(modal.locator("blockquote")).to_have_count(1)
        expect(modal.locator("blockquote")).to_have_text("S2 输出接在电容两端。")
        expect(modal).not_to_contain_text("电阻与电容串联")
        expect(modal).not_to_contain_text("阻抗会降低")
        expect(modal).not_to_contain_text(secret)
        expect(modal).not_to_contain_text("断网时补充")
        expect(button(modal, "确认本次发送")).to_be_visible()
        screenshot(page, "preview")
        tap("关闭", modal)
        check("configured AI preview contains only S2, no desk text, cancelled without sending")
        assert not outgoing, outgoing
        assert not errors, errors
        check("no network submissions or uncaught page errors")
    except BaseException:
        print("failure at", page.url.split("#")[-1], main.inner_text()[:330], flush=True)
        screenshot(page, "failure")
        raise
    finally:
        ctx.close()


with sync_playwright() as client:
    browser = client.chromium.launch(channel=args.channel, headless=True)
    try:
        scenario(browser)
        summary = dict(browser=browser.version, channel=args.channel, checks=passed, requests=outgoing, errors=errors)
        if args.out:
            (args.out / "check.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
        print(args.channel, browser.version, len(passed), "checks")
    finally:
        browser.close()
