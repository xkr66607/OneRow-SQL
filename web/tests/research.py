from playwright.sync_api import expect
from web_harness import scenario, checkpoint

with scenario("research") as app:
    ctx = app.study_context(
        viewport={"width": 390, "height": 844}, has_touch=True, accept_downloads=True
    )
    app.page = p = app.newtab(ctx)
    hit, field, goto, see = app.hit, app.field, app.goto, app.see
    import json
    from pathlib import Path

    data = json.loads(
        Path(__file__).with_name("inquiry-example.json").read_text(encoding="utf8")
    )
    posts = []
    p.on(
        "request",
        lambda r: posts.append(r.url) if r.method in ["POST", "PUT"] else None,
    )
    p.on("dialog", lambda d: d.accept())
    goto("projects")
    app.wait_offline_ready()
    ctx.set_offline(True)
    p.locator(".project-options button").filter(has_text="对照原句").click()
    hit("补充研究信息")
    field("想弄清的问题").fill(data["goal"])
    hit("导入两篇原文")
    for tag, x in zip("甲乙", data["sources"][:2]):
        field("材料" + tag + "标题").fill(x["title"])
        field("材料" + tag + "正文").fill(x["body"])
    hit("放入对读区")

    def quote(i):
        p.locator(".original-page").nth(i).locator(".column-text button").first.tap()

    quote(0)
    quote(1)
    field("共同出处").fill(data["sources"][0]["family"])
    hit("标为同源并保存")
    see("同源转述")
    hit("加原文")
    row = data["sources"][2]
    field("材料甲标题").fill(row["title"])
    field("材料甲正文").fill(row["body"])
    hit("放入对读区")
    quote(2)
    hit("实测记录")
    field("出处或受访者").fill(row["family"])
    hit("单独列为证据")
    see("3 条依据 · 2 个已标出处")
    hit("研究与写作")
    see("材料对照")

    def tab(name):
        p.get_by_role("navigation", name="研究工具").get_by_role(
            "button", name=name, exact=True
        ).click()

    def layout(name):
        if not app.record:
            for w in (320, 390, 768, 1280):
                p.set_viewport_size({"width": w, "height": 850})
                p.evaluate('document.documentElement.style.fontSize="20px"')
                assert p.evaluate("document.documentElement.scrollWidth") <= w, (name, w)
            p.evaluate('document.documentElement.style.fontSize=""')
            p.set_viewport_size({"width": 390, "height": 844})
        p.screenshot(path=app.out / (name + ".png"))

    for i, x in enumerate(data["sources"]):
        hit("核对依据 " + str(i + 1))
        field("作者或机构").fill("图书馆" if i < 2 else "记录者")
        field("发表年份").fill(x["year"])
        field("披露样本数").fill(x["n"])
        field("页码或表号").fill("表" + str(i + 1))
        field("观察条件").fill(x["conditions"])
        if i == 1:
            field("可读范围").select_option(label="仅摘要")
        hit("保存题录")
        expect(p.get_by_role("dialog")).to_have_count(0)
    expect(p.locator(".ms-study strong")).to_have_text(["100", "未披露", "未披露"])
    layout("matrix")
    checkpoint(
        "three personal documents, linked quotes, one upstream pair and unknown sample sizes remain blank"
    )
    tab("实测")
    field("测量名称").fill("北门计时")
    field("测量条件").fill("三号阅览室")
    field("测量单位").fill("分钟")
    field("原始数据").fill(data["data"])
    for j in data["omit"]:
        p.get_by_role("checkbox", name="排除第 " + str(j + 1) + " 行").check()
    expect(app.btn("保留这次实验")).to_be_disabled()
    field("排除原因").fill("重复记录与设备故障")
    field("失败原因").fill("秒表在第六行卡住")
    field("下次补测").fill("更换计时设备再做一轮")
    see("2.25")
    see("离群候选 1")
    hit("保留这次实验")
    see("已存档的记录只读")
    layout("experiment")
    tab("正文")
    field("本人署名").fill("林同学")
    field("目标听众").fill("书院课题组")
    field("本段正文").fill("这次记录证明了所有情况都有帮助。")
    for i, x in enumerate(data["sources"]):
        field("依据 " + str(i + 1) + "的关系").select_option(label=x["role"])
    field("插入实测摘要").select_option(index=1)
    see("有反例，先说明条件")
    field("条件差异与局限").fill("预约区与晚课后的入口拥堵程度不同。")
    field("口头讲解").fill("需要控制人流。")
    see("已存本机")
    tab("想法")
    field("候选方向").fill("让大家在前台登记")
    field("想法作者").fill("林同学")
    field("当前选择").select_option(label="暂时淘汰")
    field("保留或淘汰理由").fill("会直接增加等候时间")
    hit("记录这次判断")
    see("暂时淘汰 · 让大家在前台登记")
    field("候选方向").fill("用同一人流量再比较")
    field("差异假设").fill("入口的的指示牌可以缩短用时。")
    field("可能的反例").fill("入口已有多种指示时可能无效")
    field("最小验证").fill("在同一楼层交叉计时")
    field("当前选择").select_option(label="选为课题")
    field("保留或淘汰理由").fill("确认观察指标与原假设一致")
    hit("保留并转入正文")
    expect(field("段落标题")).to_have_value("用同一人流量再比较")
    tab("版本")
    field("这次改动").fill("加入可验证的新方案")
    hit("保留为第 1 版")
    see("与当前草稿对照")
    tab("正文")
    hit("编辑第 1 段")
    hit("保留原话")
    hit("编辑第 2 段")
    hit("接受替换")
    expect(field("本段正文")).to_have_value("入口的指示牌可以缩短用时。")
    see("已存本机")
    p.reload(wait_until="networkidle")
    expect(field("本段正文")).to_have_value("入口的指示牌可以缩短用时。")
    layout("editing")
    tab("答辩")
    own_answer = "先控制人流量，再比较用时。"
    field("我的回答").fill(own_answer)
    hit("回看本段与依据")
    scope = p.get_by_role("region", name="作答时核对依据")
    expect(scope).to_contain_text("表3")
    expect(scope).to_contain_text("未观察到变化")
    hit("收起依据，继续作答")
    field("提问者").select_option(label="跨专业同学")
    expect(field("我的回答")).to_have_value("")
    field("练习段落").select_option(index=1)
    field("我的回答").fill("另一段未答完的观点")
    see("已存本机")
    p.reload(wait_until="networkidle")
    expect(field("我的回答")).to_have_value("另一段未答完的观点")
    field("练习段落").select_option(index=0)
    expect(field("我的回答")).to_have_value("")
    field("提问者").select_option(label="方法评委")
    expect(field("我的回答")).to_have_value(own_answer)
    see("未答完 · 已回看依据")
    p.get_by_role("checkbox", name="下次再练").check()
    layout("defense")
    hit("记录这一轮")
    see("待重练")
    expect(field("我的回答")).to_have_value("")
    checkpoint("per-role and per-paragraph answers resume after offline reload, direct lookup carries a consulted flag")
    tab("对照")
    field("模拟拿走来源").select_option(index=1)
    see("第 1 段 · 发现")
    see("还有其他依据，需重核")
    field("模拟拿走来源").select_option(index=3)
    see("反例将不再可见")
    layout("removed")
    checkpoint(
        "immutable filtering, retired idea, alternative, selective editing, rehearsal and group removal survived offline reload"
    )
    tab("检查与导出")
    see("同源引用")
    see("本人待证判断")
    layout("checks")
    for view, action, filename in (
        ("预览报告", "下载报告", "mywork.txt"),
        ("预览演示", "下载离线演示", "presentation.html"),
    ):
        hit(view)
        expect(app.btn(action)).to_be_disabled()
        p.get_by_role("checkbox", name="我已核实内容、引用权限和署名").check()
        with p.expect_download() as dl:
            hit(action)
        name = app.out / filename
        dl.value.save_as(name)
        body = name.read_text(encoding="utf-8")
        assert "样本 未披露" in body and "样本 100" in body and "的的指示" not in body
        for word in (
            "林同学",
            "入口的指示牌",
            "证明了",
            "n=4",
            "2.25",
            "秒表在第六行卡住",
            "部分支持",
            "反例",
        ):
            assert word in body, word
        assert "S05" not in body and "本周观察了100名学生" not in body
        assert own_answer not in body and "另一段未答完" not in body
    def export_ppt(name):
        hit("预览可编辑 PPT")
        expect(app.btn("下载可编辑 PPT")).to_be_disabled()
        p.get_by_role("checkbox", name="我已核实内容、引用权限和署名").check()
        with p.expect_download(timeout=35000) as transfer:
            hit("下载可编辑 PPT")
        assert transfer.value.suggested_filename.endswith(".pptx")
        file = app.out / name
        transfer.value.save_as(file)
        assert file.stat().st_size > 4096 and file.read_bytes().startswith(b"PK")

    export_ppt("presentation.pptx")
    slides = app.newtab(ctx)
    slides.goto((app.out / "presentation.html").resolve().as_uri())
    expect(slides.locator("section")).to_have_count(4)
    assert slides.locator("section").nth(1).get_by_text("需要控制人流。").count() == 1
    expect(slides.locator("script,img,object")).to_have_count(0)
    slides.close()
    tab("版本")
    expect(p.locator(".ms-diff")).to_have_count(1)
    hit("从第 1 版恢复")
    see("保留为第 4 版")
    tab("对照")
    hit("核对依据 3")
    see("未观察到变化")
    hit("撤回引用并归档原文")
    see("原件受限、变更或已撤回")
    p.reload(wait_until="networkidle")
    tab("版本")
    see("第 1 段需重核")
    tab("检查与导出")
    expect(app.btn("预览报告")).to_be_disabled()
    expect(app.btn("预览演示")).to_be_disabled()
    expect(app.btn("预览可编辑 PPT")).to_be_disabled()
    see("原件受限、变更或已撤回")
    see("第 1 段及对应演示页须复核")
    p.get_by_role("checkbox", name="导出第 1 段").uncheck()
    expect(app.btn("预览可编辑 PPT")).to_be_enabled()
    hit("预览报告")
    expect(p.locator(".ms-proof")).not_to_contain_text("这次记录证明了")
    expect(p.locator(".ms-proof")).not_to_contain_text("夜间记录")
    expect(p.locator(".ms-proof")).to_contain_text("入口的的指示牌")
    p.keyboard.press("Escape")
    export_ppt("remaining.pptx")
    checkpoint("live withdrawal blocked the affected paragraph and deck, approved second paragraph exported separately")
    expect(p.get_by_text("下课高峰的入口拥堵", exact=False)).to_have_count(0)
    tab("答辩")
    expect(field("我的回答")).to_have_value("另一段未答完的观点")
    field("练习段落").select_option(index=0)
    hit("回看本段与依据")
    expect(scope).to_contain_text("原件受限、变更或已撤回")
    expect(scope).not_to_contain_text("未观察到变化")
    expect(scope).not_to_contain_text("表3")
    tab("正文")
    hit("编辑第 1 段")
    expect(field("本段正文")).to_have_value("这次记录证明了所有情况都有帮助。")
    field("依据 3的关系").select_option(value="")
    see("已存本机")
    tab("检查与导出")
    hit("预览报告")
    expect(p.locator(".ms-proof")).not_to_contain_text("夜间记录")
    assert not posts, posts
    checkpoint(
        "five forms x four widths, report and slide bytes, restored revision preserves edits, archive blocks old links until explicit correction, no POST"
    )
