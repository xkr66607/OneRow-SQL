"""Two guest libraries, real course submissions, changed ratings and offline portability."""
import json
import re
from pathlib import Path

from playwright.sync_api import expect

from web_harness import scenario, checkpoint

catalog = Path(__file__).resolve().parents[2] / "curriculum"


with scenario("portfolio") as app:
    sent = []
    hit, see, field, goto = app.hit, app.see, app.field, app.goto

    def offline_tab():
        context = app.browser.new_context(
            viewport={"width": 390, "height": 844},
            is_mobile=True, has_touch=True, reduced_motion="reduce",
        )
        app.page = page = app.newtab(context)
        page.on("request", lambda r: sent.append(r.url) if r.method not in ("GET", "HEAD") else None)
        goto()
        app.wait_offline_ready()
        context.set_offline(True)
        return page

    p = offline_tab()
    alternate = "Edg/" in p.evaluate("navigator.userAgent")
    tag = "乙组联系人" if alternate else "未公开导师"
    labels = ["春季复盘" + tag, "秋季作业" + tag, "线下协作" + tag, "个人自评" + tag]

    def submit(course, lesson, assisted):
        raw = json.loads((catalog / (course + ".json")).read_text(encoding="utf8"))
        unit = next(l for c in raw["chapters"] for l in c["lessons"] if l["id"] == lesson)
        goto("semester/" + course + "~" + lesson)
        hit("做随堂练习")
        task = unit["training"]
        expect(p.locator("#sw-prompt")).to_have_text(task["question"])
        if assisted:
            hit("给我一个提示")
            see("已用帮助")
        choice = task["options"][task["correct"]]
        p.locator(".sw-options button").filter(has=p.get_by_text(choice, exact=True)).click()
        hit("提交再看解析")
        see("借助帮助 · 选择正确" if assisted else "选择正确")
        p.wait_for_url("**/#/marked/*")
        return p.url.split("#/marked/")[-1], task["question"]

    first, stem = submit("calculus", "2.4" if alternate else "2.1", False)
    second, other_stem = submit("accounting", "2.5" if alternate else "2.1", True)
    checkpoint("two distinct course submissions using public lessons, explicit help only on the second")

    goto("portfolio")

    def record(i, skill, item=None):
        hit("补录成果")
        field("成果名称").fill(labels[i])
        field("能力").fill(skill)
        field("学期").fill("2026 春季" if i == 0 else "2026 秋季")
        field("我做了什么").fill("本人逐行核对。" + tag + "邮箱 private@example.invalid")
        field("署名").fill("私下署名" + tag)
        field("不足与改进").fill("不公开的教师意见" + tag)
        if item:
            src = field("关联本机记录")
            opt = src.locator("option[value^='" + item + ":答卷:course/']")
            value = opt.get_attribute("value")
            src.select_option(value)
            if i == 1:
                expect(field("参与方式")).to_have_value("有提示")
                expect(field("参与方式").locator("option").filter(has_text="独立完成")).to_be_disabled()
            else:
                see("未用提示答对 1 / 1")
        else:
            p.get_by_label("我在线下保留了本人有权使用的证明").check()
            if i == 2:
                field("参与方式").select_option("同伴协作")
        hit("保存成果")
        expect(p.get_by_role("dialog")).to_have_count(0)

    def card(i):
        return app.page.locator(".folio-leaf").filter(has_text=labels[i])

    def tap(i, label):
        card(i).get_by_role("button", name=label, exact=True).click()

    record(0, "增长比较", first)
    record(1, "核对成本", second)
    record(2, "整理访谈")
    record(3, "独立练习")
    for i, kind in enumerate(("独立记录", "有辅助", "团队贡献", "自评记录")):
        expect(card(i)).to_contain_text(kind)
    field("查能力或贡献").fill("高等数学")
    expect(p.locator(".folio-leaf")).to_have_count(1)
    expect(card(0)).to_be_visible()
    field("查能力或贡献").fill("")

    goto("paths/new-analysis")
    field("我想做到").fill("独立复现数据趋势")
    hit("建立这条路线")
    hit("用已有作品")
    field("按学期、能力或标题找作品").fill("基础会计")
    hit("只记录练习，不抵扣本步")
    see("还缺独立复测")
    expect(p.locator(".route-line .checked")).to_have_count(0)
    hit("用已有作品")
    field("按学期、能力或标题找作品").fill("高等数学")
    hit("符合本步标准，关联此项")
    expect(p.locator(".route-line .checked")).to_have_count(1)
    hit("成长档案")
    card(0).locator(".folio-steps button").click()
    see("春季复盘" + tag)
    hit("成长档案")
    checkpoint("four modes stay distinct, course lookup, independent-only target, explicit association and back-link")

    field("查看学期").select_option("2026 春季")
    card(0).get_by_role("checkbox").check()
    field("查看学期").select_option("2026 秋季")
    see("已选中 1 条不在当前筛选范围")
    card(1).get_by_role("checkbox").check()
    hit("预览公开版")
    dialog = p.get_by_role("dialog")
    expect(dialog).not_to_contain_text(tag)
    expect(p.locator("body")).not_to_contain_text(tag)
    assert dialog.locator("pre").evaluate(r"""e => {
        const css=getComputedStyle(e), L=s=>s.match(/\d+/g).slice(0,3).map(x=>x/255)
          .map(c=>c<=.04045?c/12.92:((c+.055)/1.055)**2.4)
          .reduce((a,b,i)=>a+b*[.2126,.7152,.0722][i],0)
        const a=L(css.color), b=L(css.backgroundColor)
        return (Math.max(a,b)+.05)/(Math.min(a,b)+.05)>=4.5
    }""")
    expect(app.btn("导出公开版文字")).to_be_disabled()
    field("公开分工 1").select_option("整理错题")
    p.get_by_label("已核对本人分工与公开范围", exact=False).check()
    field("公开分工 2").select_option("完成课程练习")
    expect(app.btn("导出公开版文字")).to_be_disabled()
    p.get_by_label("已核对本人分工与公开范围", exact=False).check()
    with p.expect_download() as download:
        hit("导出公开版文字")
    text = download.value.path().read_text(encoding="utf8")
    assert "有提示" in text and "未用提示答对 1 / 1" in text and "整理错题" in text
    for forbidden in (tag, "private@", "教师意见", "2026", "基础会计", "高等数学", first,
                      second, stem, other_stem, "整理访谈", "独立练习"):
        assert forbidden not in text, forbidden
    app.shot("public")
    hit("关闭")
    hit("预览所选 2 条")
    p.get_by_label("简历节选", exact=False).uncheck()
    with p.expect_download() as backup:
        hit("下载个人档案")
    path = app.out / "private-synthetic.swfolio"
    backup.value.save_as(path)
    raw = path.read_text(encoding="utf8")
    assert tag in raw and "教师意见" in raw and first not in raw and second not in raw
    assert len(json.loads(raw)["works"]) == 2 and labels[2] not in raw
    hit("关闭")
    field("查看学期").select_option("")
    checkpoint("two semesters explicitly selected, checked actual public and personal downloads, source and unselected material absent")

    tap(1, "撤回展示")
    tap(1, "通知旧副本")
    hit("生成本条核对码")
    code = p.locator(".folio-code").inner_text()
    assert re.fullmatch(r"SW1-[0-9a-z]+-[0-9a-f]{20}", code)
    hit("关闭")
    field("选择档案文件").set_input_files(path)
    see("可添加 0 条")
    hit("关闭")
    expect(card(1)).to_contain_text("已撤回展示")

    card(0).get_by_role("button", name=re.compile("高等数学")).click()
    see(stem)
    p.locator("summary").filter(has_text="标记错因或暂停计分").click()
    hit("待核实，暂停判定")
    see("待核实")
    goto("portfolio")
    expect(card(0).get_by_role("checkbox")).to_be_disabled()
    expect(card(0)).to_contain_text("待补证")
    tap(0, "核对与更正")
    see("原件失效后不能直接转为线下证明")
    expect(app.btn("保存成果")).to_be_disabled()
    hit("关闭")
    goto("marked/" + first)
    p.locator("summary").filter(has_text="标记错因或暂停计分").click()
    hit("恢复原判定")
    see("选择正确")
    goto("portfolio")
    expect(card(0)).to_contain_text("原件已更新")
    expect(card(0).get_by_role("checkbox")).to_be_disabled()
    app.shot("review")
    for width in (320, 390, 768, 1280):
        p.set_viewport_size({"width": width, "height": 760})
        p.evaluate('document.documentElement.style.fontSize="20px"')
        assert p.evaluate("document.documentElement.scrollWidth<=window.innerWidth+1"), width
    checkpoint("changing a real course rating removes the credit, undo requires a new check, no direct offline self-retention")

    b = offline_tab()
    goto("portfolio")
    field("选择档案文件").set_input_files(path)
    hit("确认导入档案")
    expect(b.locator(".folio-leaf")).to_have_count(2)
    expect(card(0).get_by_role("checkbox")).to_be_disabled()
    for i in (0, 1):
        tap(i, "核对撤回")
        field("原作者提供的撤回核对码").fill(code)
        expect(app.btn("核对并移除这份副本")).to_be_disabled()
        b.get_by_label("我已向原作者核实", exact=False).check()
        hit("核对并移除这份副本")
        if i == 0:
            see("核对码与本条来源")
            hit("关闭")
            expect(b.locator(".folio-leaf")).to_have_count(2)
    expect(b.locator(".folio-leaf")).to_have_count(1)
    b.reload()
    expect(card(0)).to_be_visible()
    field("选择档案文件").set_input_files(path)
    see("可添加 0 条")
    see("已存在或已删 2 条")
    hit("关闭")
    expect(card(1)).to_have_count(0)
    assert not sent, sent
    checkpoint("isolated recipient, wrong record retained, per-record confirmation, hard reload and stale reimport leave only the unrelated record; no POST")
    b.context.close()
    p.context.close()
