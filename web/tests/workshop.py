"""Project changes must survive navigation and offline restart without uploading originals."""

from playwright.sync_api import expect
from web_harness import checkpoint, scenario

with scenario("workshop") as app:
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844},
        has_touch=True,
        is_mobile=True,
        accept_downloads=True,
    )
    app.page = p = app.newtab(ctx)
    sent = []
    p.on("request", lambda r: sent.append(r.url) if r.method == "POST" else None)
    app.goto("projects")
    p.evaluate("navigator.serviceWorker.ready.then(r=>r.scope)")
    p.reload(wait_until="networkidle")
    ctx.set_offline(True)
    p.reload(wait_until="networkidle")

    def persisted():
        expect(p.locator(".project-heading")).to_contain_text("已存本机")
        assert p.evaluate("document.documentElement.scrollWidth<=innerWidth+1")

    p.locator(".project-options button").nth(0).tap()
    app.see("空间记忆")
    app.shot("first-room")
    app.hit("藏起名称")
    p.locator(".answer-options button").filter(has_text="网络层").tap()
    app.see("只练门口")
    app.hit("换成卡片")
    app.see("只练门口")
    persisted()
    p.reload(wait_until="networkidle")
    app.see("0/1")
    app.hit("只练门口")
    expect(p.locator(".memory-question")).not_to_contain_text("物理层")
    p.locator(".answer-options button").filter(has_text="物理层").tap()
    app.see("选择正确")
    app.hit("试试应用题")
    expect(p.locator(".room")).to_have_count(0)
    expect(p.locator(".answer-options button").first).to_be_disabled()
    app.field("先写出判断理由").fill("目的网络地址用于选择下一跳")
    p.locator(".answer-options button").filter(has_text="网络层").tap()
    app.see("只核对选项")
    expect(p.locator(".recordstats")).to_contain_text("1/2")
    expect(p.locator(".recordstats")).to_contain_text("1/1")
    persisted()
    app.shot("memory-independent")
    checkpoint(
        "2D room to cards, missed place reappears, explanation required, separate application result after offline reload"
    )
    app.goto("projects")
    p.locator(".project-options button").nth(1).tap()
    app.field("这次只想改进什么").fill("把第 6 小节节奏弹稳")

    def perform(cond, text, review, noisy=False):
        app.field("本次条件").fill(cond)
        app.field("本次作品或观察").fill(text)
        app.field("本次自评").fill(review)
        if noisy:
            p.get_by_label("有噪声、遮挡或记录不完整").check()
        app.hit("保存这次尝试")
        expect(app.field("本次自评")).to_have_value("")
        persisted()

    perform("80 拍", "1 2 3\n第 6 小节较快", "疑似抢拍")
    perform("50 拍", "1 2 3\n第 6 小节稳定", "放慢速度观察")
    app.see("两次条件不同")
    app.see("有 1 行不同")
    app.hit("按第一次条件再试")
    expect(app.field("本次条件")).to_have_value("80 拍")
    perform("80 拍", "有风声", "听不清", True)
    app.see("无法判断差异")
    perform("80 拍", "1 2 3\n第 6 小节平稳", "回到原速")
    app.see("未做专业评分")
    app.field("只改哪一处").fill("练第六小节")
    persisted()
    p.reload(wait_until="networkidle")
    expect(app.field("只改哪一处")).to_have_value("练第六小节")
    app.shot("versions")
    app.hit("把差异变成研究问题")
    app.see("回到两次尝试")
    expect(p.locator(".linked-attempt")).to_have_count(2)
    expect(p.locator(".linked-attempt").first).to_contain_text("疑似抢拍")
    expect(p.locator(".linked-attempt").last).to_contain_text("回到原速")
    expect(p.locator("body")).not_to_contain_text("有风声")
    app.hit("回到两次尝试")
    app.see("第 5 次尝试")
    checkpoint(
        "tempo mismatch, noise and same-condition self assessment, retained four versions, referenced follow-up investigation"
    )
    app.goto("capture")
    original = "只在原文中出现的标记873"
    app.field("材料原文").fill("论文摘要。" + original + "。末段不要复制。")
    app.field("我的疑问").fill("论文的两个结论是否矛盾？")
    app.hit("保存并继续学习")
    app.field("我的笔记").fill("未完成的批注674")
    app.hit("用这份资料继续")
    app.field("选择原句").select_option("1")
    p.locator("dialog .queueitem").filter(has_text="对照原句").click()
    app.hit("补充研究信息")
    app.field("想弄清的问题").fill("同一封信还是两份证据？")
    app.field("上游来源").fill("原信甲")
    app.field("这条材料能说明什么").fill("材料尚缺对照")
    app.hit("加入证据表")
    app.see("证据表 · 1")
    app.field("上游来源").fill("原信甲")
    app.field("证据摘记").fill("第二份材料的内部摘记426")
    app.hit("加入证据表")
    app.see("同源转述")
    p.locator('.research-notes summary').click()
    app.field("我的解释").fill("转述次数不等于独立来源数")
    app.field("怎么验证").fill("比较出处和日期")
    app.field("结果和修订理由").fill("撤回两份独立来源的判断")
    app.field("当前判断").select_option("假设被推翻")
    app.hit("保存验证记录")
    expect(app.field("结果和修订理由")).to_have_value("")
    app.field("尚未解决的问题").fill("独立采访还有哪些")
    persisted()
    app.hit("补一下基础")
    app.field("补学内容").select_option("cal1")
    app.hit("去补学")
    app.see("从割线到切线")
    p.reload(wait_until="networkidle")
    p.locator(".returnpoint").get_by_role(
        "button", name="回到原句", exact=False
    ).click()
    expect(p.locator("mark.origin-line")).to_contain_text(original)
    expect(app.field("我的笔记")).to_have_value("未完成的批注674")
    app.shot("origin")
    app.hit("回到对照原句")
    expect(app.field("尚未解决的问题")).to_have_value("独立采访还有哪些")
    p.locator('.research-notes summary').click()
    app.hit("预览研究提纲")
    expect(app.btn("下载已核对的提纲")).to_be_disabled()
    p.locator("dialog input[type=checkbox]").check()
    with p.expect_download() as dl:
        app.hit("下载已核对的提纲")
    txt = dl.value.path().read_text(encoding="utf8")
    assert "假设被推翻" in txt
    assert all(
        s not in txt
        for s in [original, "未完成的批注674", "内部摘记426", "原信甲", "第 6 小节"]
    )
    app.shot("study")
    app.hit("回到原资料")
    app.hit("管理")
    app.hit("设为仅本机，禁止发送给 AI")
    app.hit("回到对照原句")
    app.see("暂停判断关联")
    assert original not in p.locator("body").inner_text()
    expect(app.field("尚未解决的问题")).to_have_value("独立采访还有哪些")
    assert not sent, sent
    checkpoint(
        "research ledger, source overlap, negative finding, course detour to S2 and unsaved comment, redacted export and source protection, zero POST"
    )
    p.on("dialog", lambda d: d.accept())
    app.hit("删除项目")
    expect(p.locator("h1")).to_have_text("学习项目")
    assert "同一封信还是两份证据" not in p.locator("body").inner_text()
    app.goto("settings")
    p.locator(".trust-open").click()
    app.see("本机暂无记录")
    app.hit("关闭")
    checkpoint("project deletion and local send ledger")
    ctx.close()
