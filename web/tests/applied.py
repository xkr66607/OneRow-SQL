"""Real phone-sized local tasks. Do not prime storage or invoke an internal save API."""

from playwright.sync_api import expect
from web_harness import checkpoint, scenario

with scenario("applied") as app:
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844},
        is_mobile=True,
        has_touch=True,
        accept_downloads=True,
    )
    app.page = p = app.newtab(ctx)
    uploads = []
    p.on(
        "request",
        lambda req: uploads.append(req.url) if req.method in ("POST", "PUT") else None,
    )
    hit, field, goto, see = app.hit, app.field, app.goto, app.see
    goto("projects")
    app.wait_offline_ready()
    ctx.set_offline(True)

    def reload():
        p.reload(wait_until="networkidle")
        assert p.evaluate("document.documentElement.scrollWidth<=innerWidth+1")

    def check_return(n, quote, issue):
        see("已存本机")
        hit("补一下基础")
        field("补学内容").select_option(label="读懂公报中的百分点")
        hit("去补学")
        see("回到对照原句")
        reload()
        hit("回到对照原句")
        row = p.locator("#current-evidence")
        expect(row).to_contain_text("材料 " + str(n))
        expect(row).to_contain_text(quote)
        expect(field("尚未解决的问题")).to_have_value(issue)
        expect(field("尚未解决的问题")).to_be_focused()
        loc = row.locator("blockquote").first.bounding_box()
        lim = row.locator(".constraint").bounding_box()
        assert 0 < loc["y"] < lim["y"] < 690
        print("return", n, round(loc["y"]), round(lim["y"]), flush=True)

    p.locator(".project-options button").filter(has_text="对照原句").click()
    hit("补充研究信息")
    field("想弄清的问题").fill("光照对落叶有影响吗")
    for i in range(3):
        field("上游来源").fill("实验基地" + str(i))
        field("证据摘记").fill("园内夜间照明时落叶更晚" + str(i))
        field("局限").fill("缺对照组数据" + str(i))
        hit("加入证据表")
        see("证据表 · " + str(i + 1))
        if i == 0:
            field("尚未解决的问题").fill("补测暗区")
            check_return(1, "园内夜间照明时落叶更晚0", "补测暗区")
            hit("补充研究信息")
    hit("材料 2")
    field("尚未解决的问题").fill("补测暗区并记录气温")
    field("尚未解决的问题").evaluate("t=>t.setSelectionRange(3,5)")
    field("尚未解决的问题").blur()
    check_return(2, "园内夜间照明时落叶更晚1", "补测暗区并记录气温")
    assert field("尚未解决的问题").evaluate("t=>[t.selectionStart,t.selectionEnd]") == [
        3,
        5,
    ]
    app.shot("midpoint")
    checkpoint(
        "390x844: exact single and middle of three, saved note, caret and focus after course refresh"
    )
    goto("projects")
    p.locator(".project-options button").filter(has_text="对照原句").click()
    hit("补充研究信息")
    field("想弄清的问题").fill("实验室能对外开放了吗？")
    hit("导入两篇原文")
    field("材料甲标题").fill("园区新闻")
    field("材料甲正文").fill("周报称仪器可供使用。下月或对外开放。")
    field("材料乙文件").set_input_files(
        {
            "name": "院系通讯.txt",
            "mimeType": "text/plain",
            "buffer": "据周报，设备正式启用。技术员称已接待两位学生。".encode(),
        }
    )
    expect(field("材料乙正文")).to_have_value(
        "据周报，设备正式启用。技术员称已接待两位学生。"
    )
    hit("放入对读区")
    left, right = [
        p.locator(".original-page").nth(i).locator(".column-text button")
        for i in range(2)
    ]
    left.first.tap()
    right.first.tap()
    field("共同出处").fill("周报18号")
    see("已存本机")
    reload()
    expect(field("共同出处")).to_have_value("周报18号")
    hit("标为同源并保存")
    see("同源转述")
    right.last.tap()
    hit("单独采访")
    field("出处或受访者").fill("现场小方")
    hit("单独列为证据")
    see("3 条依据 · 2 个已标出处")
    right.first.tap()
    field("尚未解决的问题").fill("哪天公开？")
    check_return(2, "据周报，设备正式启用。", "哪天公开？")
    hit("回到原资料")
    hit("管理")
    hit("设为仅本机，禁止发送给 AI")
    hit("回到对照原句")
    see("暂停展示原句")
    expect(p.locator("body")).not_to_contain_text("据周报，设备正式启用。")
    expect(field("尚未解决的问题")).to_have_value("哪天公开？")
    checkpoint(
        "paste and TXT input, grouped upstream, separate interview, stale quote cut off without losing question"
    )
    goto("examples/python")
    hit("下一步")
    hit("下一步")
    see("3 + 5 → 8")
    hit("上一步")
    see("0 + 3 → 3")
    hit("拆开取值和累加")
    hit("下一步")
    see("total 仍为 3")
    see("km = 5")
    expect(p.locator('.code-pane [aria-current="step"]')).to_contain_text("for")
    hit("下一步")
    see("3 + 5 → 8")
    hit("上一步")
    see("total 仍为 3")
    hit("切回整轮")
    checkpoint(
        "inspect binding before addition, reversible state total 3, km 5 and total 8"
    )
    field("每次跑步公里数").fill("2.5 1 4.5 7")
    hit("用我的数据")
    p.wait_for_url("**/#/lab/*")
    field("预测累计值").fill("2.5")
    hit("验证并前进")
    field("预测累计值").fill("1")
    hit("验证并前进")
    see("2.5 + 1 → 3.5")
    field("我算的每轮累计").fill("2.5 3.5 7 14")
    hit("找偏差")
    see("第 3 轮开始不同")
    field("复盘一行").fill("第二轮丢掉上次的累计")
    see("已存本机")
    reload()
    see("首次偏差在第 2 轮")
    expect(field("复盘一行")).to_have_value("第二轮丢掉上次的累计")
    app.shot("trace")
    goto("examples/ratio")
    hit("选今年 2 月作基数")
    field("我的答案").fill("10")
    hit("提交作答")
    see("无需追加追问")
    hit("只有同比")
    hit("去年改为 100")
    see("预测相符")
    hit("换一道题再试")
    field("我的答案").fill("15%")
    hit("选去年 5 月作基数")
    hit("提交作答")
    see("依据和时间跨度没有对上")
    goto("examples")
    p.get_by_text("两个 120，该用哪个？", exact=True).click()
    hit("换成我的数据")
    field("去年 3 月数量").fill("40")
    field("今年 2 月数量").fill("80")
    field("今年 3 月数量").fill("60")
    hit("保存为个人实验")
    p.wait_for_url("**/#/lab/*")
    field("我的答案").fill("-25")
    hit("选今年 2 月作基数")
    hit("提交作答")
    see("无需追加追问")
    hit("换一道题再试")
    see("已存本机")
    reload()
    goto("labs")
    see("实验记录 · 3")
    checkpoint(
        "personal prediction vs rewind, independent worksheet, percentage disambiguation, negative growth, custom data and saved transfer"
    )
    goto("capture")
    hit("挖空")
    field("材料原文").fill("青禾小组有32台仪器。")
    field("想遮住的原词").fill("32")
    hit("保存并继续学习")
    hit("先自己试试")
    field("我的答案").fill("37")
    hit("提交作答")
    hit("回到疑问")
    hit("收藏")
    hit("加入明天")
    hit("老师更正了答案？核对影响")
    field("更正后的参考").fill("37")
    field("更正依据").fill("找到了外借5台的编号")
    hit("预览影响")
    see("将撤销")
    hit("确认更正")
    hit("查看原答和更正前后")
    reload()
    see("已撤销")
    see("手动收藏")
    see("手动安排")
    p.locator("summary").filter(has_text="对照原始作答").click()
    see("我答了")
    see("与原词不同 → 原词一致")
    expect(p.locator(".changes-nav button")).to_have_count(1)
    assert not uploads, uploads
    checkpoint(
        "changed only affected quiz and task, manual date, favorite and submitted original preserved; zero uploads"
    )
