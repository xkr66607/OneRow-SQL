"""Offline replacement inputs for passage, reading quality and idea selection."""
from secrets import token_hex

from playwright.sync_api import expect

from web_harness import checkpoint, scenario

with scenario("source-variants") as app:
    ctx = app.browser.new_context(viewport={"width": 390, "height": 844}, has_touch=True)
    p = app.page = app.newtab(ctx)
    net = []
    p.on("request", lambda r: net.append(r.url) if r.method not in ("GET", "HEAD") else None)
    hit, field, see = app.hit, app.field, app.see
    app.goto("projects")
    app.wait_offline_ready()
    ctx.set_offline(True)
    tag = token_hex(3)

    stored = {}

    def compare(first, second, finding):
        app.goto("projects")
        p.locator(".project-options button").filter(has_text="对照原句").click()
        hit("导入两篇原文")
        for side, raw in (("甲", first), ("乙", second)):
            if raw in stored:
                field("材料" + side + "来源").select_option(label=stored[raw] + " · 第1版")
            else:
                stored[raw] = "对照" + side + tag + str(len(stored))
                field("材料" + side + "标题").fill(stored[raw])
                field("材料" + side + "正文").fill(raw)
        hit("放入对读区")
        note = p.locator(".read-observation")
        expect(note).to_contain_text(finding)
        return note

    named = "《东区通报" + tag + "》"
    first = "据" + named + "，2026年本科生预约人数同比上升。"
    second = "据" + named + "，2026年本科生预约率同比下降。"
    expect(compare(first, second, "分母")).to_contain_text("可能用了同一份数据")
    corrected = second.replace("预约率", "预约人数")
    expect(compare(first, corrected, "方向词")).not_to_contain_text("分母")
    expect(compare(first, corrected.replace("同比", "环比"), "基期不同")).not_to_contain_text("方向词")
    expect(compare(first, corrected.replace("东区", "西区"), "方向词")).not_to_contain_text("可能用了同一份数据")
    checkpoint("fresh bulletin, change one measure, base or source at a time")

    specific = "凭借阅证可进入图书馆。"
    broad = "图书馆向全体读者开放。"
    note = compare(specific, broad, "准入条件")
    expect(note).not_to_contain_text("工牌")
    hit("暂不确定")
    field("我的判断").fill("查当年的入馆办法")
    hit("存到笔记")
    expect(p.locator(".project-heading")).to_contain_text("已存本机")
    p.reload(wait_until="networkidle")
    expect(note).to_contain_text("准入条件")
    expect(field("我的判断")).to_have_value("查当年的入馆办法")
    compare(specific, broad.replace("图书馆", "体育馆"), "暂未发现可比结论")
    compare("员工工牌丢失。", "本次数据已开放。", "暂未发现可比结论")
    checkpoint("new access context survives reload, different site and unrelated words abstain")

    app.goto("volumes")
    hit("放入长文")
    field("书名或论文标题").fill("排练记录" + tag)
    field("版次或日期").fill("教室稿")
    definition = "换气前先保留一拍休止。"
    source = "# 打拍\n" + definition + "\n例1 保持四拍。\n第 7 页\f# 试奏\n录下演奏。\n第 9 页"
    field("长文正文").fill(source)
    hit("存入并阅读")
    hit("资料体检")
    see("印刷页码跳号 · 1 处待核对")
    see("印刷页 7 → 9")
    hit("查后一处")
    expect(p.locator(".ink-line[aria-pressed=true]")).to_contain_text("第 9 页")

    def add_edition(label, body):
        hit("加入新版")
        field("版次或日期").fill(label)
        field("长文正文").fill(body)
        hit("保存新版")
        expect(p.locator("dialog")).to_have_count(0)

    fixed = source.replace("第 9 页", "第 8 页")
    add_edition("改页码", fixed)
    add_edition("改例题", fixed.replace("四拍", "六拍"))
    hit("资料体检")
    see("本版独有例题候选 · 0")
    field("和哪版比较").select_option(label="改例题")
    see("本版独有例题候选 · 1")
    field("筛选阅读范围").select_option(label="有独有例题候选")
    rows = p.locator("dialog article.ink-check-row")
    expect(rows).to_have_count(1)
    expect(rows).to_contain_text("例1 保持四拍")
    rows.locator("summary").click()
    expect(rows).to_contain_text(definition)
    rows.get_by_role("button", name="加入互补清单").click()
    see("互补章节 · 已选 1 节")
    rows.get_by_role("button", name="我已读完本节").click()
    expect(rows.get_by_role("button", name="改回未读")).to_be_visible()
    hit("对照版 · 改例题")
    expect(rows).to_contain_text("例1 保持六拍")
    rows.get_by_role("button", name="加入互补清单").click()
    see("互补章节 · 已选 2 节")
    hit("继续读所选章节")
    expect(p.locator(".ink-line[aria-pressed=true]")).to_contain_text("打拍")
    p.reload(wait_until="networkidle")
    hit("资料体检")
    see("印刷页码跳号 · 0 处待核对")
    see("互补章节 · 已选 2 节")
    field("筛选阅读范围").select_option(label="只看未读")
    expect(rows).to_have_count(2)
    hit("对照版 · 教室稿")
    expect(rows).to_have_count(1)
    expect(rows).to_contain_text("试奏")
    hit("关闭")
    checkpoint("rehearsal notes, one printed page number fixed, then one exercise changed; separate reading state persisted")

    app.goto("projects")
    p.locator(".project-options button").filter(has_text="对照原句").click()
    hit("导入两篇原文")
    field("材料甲正文").fill("旧记录写着首排比末排更难看清。")
    field("材料乙正文").fill("实验记录提到投影字体偏小。")
    hit("放入对读区")
    hit("加入对照")
    hit("研究与写作")
    p.get_by_role("navigation", name="研究工具").get_by_role("button", name="想法", exact=True).click()
    hit("口述或手输想法")
    first_idea = "我想做字幕对比。末排更清楚。反例是强光。比较两次可读行数。"
    field("待整理的想法").fill(first_idea)
    expect(field("第 4 句放入")).to_have_value("最小验证")
    field("待整理的想法").fill(first_idea.replace("比较两次可读行数", "除非座位太远"))
    expect(field("第 4 句放入")).to_have_value("可能的反例")
    field("第 4 句放入").select_option(label="暂不采用")
    hit("写入选中内容")
    expect(field("可能的反例")).to_have_value("反例是强光。")
    expect(field("最小验证")).to_have_value("")
    field("想法作者").fill("组员")
    field("保留或淘汰理由").fill("待确认能否测量")
    field("当前选择").select_option(label="选为课题")
    expect(app.btn("保留并转入正文")).to_be_disabled()
    field("最小验证").fill("比较同一座位能读对的行数")
    expect(app.btn("保留并转入正文")).to_be_enabled()
    hit("保留并转入正文")
    expect(field("本段正文")).to_have_value("末排更清楚。")
    assert not net, net
    checkpoint("presentation accessibility idea, new counterexample stays out of method, manual verification required, no outgoing writes")
