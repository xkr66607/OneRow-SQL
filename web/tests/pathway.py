from web_harness import scenario, checkpoint
from playwright.sync_api import expect
import json

with scenario("pathway") as app:
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844}, has_touch=True
    )
    app.page = p = app.newtab(ctx)
    hit, field, goto, see = app.hit, app.field, app.goto, app.see
    net = []
    p.on(
        "request",
        lambda r: net.append(r.url) if r.method not in ("GET", "HEAD") else None,
    )
    goto("today")
    app.wait_offline_ready()
    ctx.set_offline(True)
    secret = "合成人物不公开的原件标题"
    field("随手记下疑问").fill(secret)
    hit("保存疑问")
    see("疑问详情")
    goto("paths")
    hit("从目标开始")
    field("我想做到").fill("一个月手机人像摄影")
    hit("匹配可用路线")
    expect(field("起步路线")).to_have_value("portrait")
    field("所属学期").fill("2026 春季")
    hit("建立这条路线")
    see("完成标准")
    address = p.url
    field("本步草稿与下一件事").fill("再测一次侧光")
    see("已存本机")
    hit("留一份成果")
    field("成果名称").fill("三份侧光记录")
    field("我做了什么").fill("我固定焦距与角度，控制环境光")
    field("不足与改进").fill("私人备注不进简历")
    field("署名").fill("私人小组代号")
    p.locator("select").filter(has_text=secret).select_option(index=1)
    hit("保存成果")
    see("本机有记录")
    hit("重排时间")
    field("目标日期").fill(field("起始日期").input_value())
    field("每天分钟").fill("30")
    see("差 90 分钟")
    hit("改为每天 120 分钟")
    see("时间足够")
    hit("确认新安排")
    see("每天 120 分钟")
    p.reload()
    see("每天 120 分钟")
    expect(p.locator(".route-line .checked")).to_have_count(1)
    p.locator(".route-line button").first.click()
    expect(field("本步草稿与下一件事")).to_have_value("再测一次侧光")
    hit("查看原始记录")
    see(secret)
    goto("paths/new-portrait")
    field("所属学期").fill("2026 秋季")
    hit("建立这条路线")
    hit("用已有作品")
    hit("符合本步标准，关联此项")
    see("本机有记录")
    app.shot("credited")
    checkpoint(
        "first-party note linked to two goals, dates and work retained when replanned and across reload"
    )
    hit("成长档案")
    p.get_by_label("选入", exact=True).check()
    hit("预览所选 1 条")
    expect(p.locator("pre")).not_to_contain_text("私人备注")
    expect(p.locator("pre")).not_to_contain_text("私人小组")
    p.get_by_label("简历节选", exact=False).uncheck()
    with p.expect_download() as dl:
        hit("下载个人档案")
    raw = dl.value.path().read_bytes()
    (app.out / "picked.swfolio").write_bytes(raw)
    assert secret.encode() not in raw and b'"ref"' not in raw
    assert json.loads(raw)["works"][0]["role"].startswith("我固定")
    hit("关闭")

    def load():
        field("选择档案文件").set_input_files(app.out / "picked.swfolio")

    load()
    see("已存在或已删 1 条")
    hit("关闭")
    hit("撤回展示")
    see("已撤回展示")
    p.goto(address)
    see("待补证")
    expect(p.locator(".route-line .checked")).to_have_count(0)
    p.locator(".route-line button").first.click()
    see("已撤回展示")
    goto("portfolio")
    hit("恢复展示")
    hit("删除证明")
    hit("确认删除证明")
    see("没有对应经历")
    load()
    see("已存在或已删 1 条")
    hit("关闭")
    checkpoint(
        "selected redaction, reimport, retract invalidates target count and deletion blocks old archive"
    )
    goto("agenda/notice")
    field("所属课程或项目").fill("高数讨论课")
    field("通知原文").fill("2030年5月1日9:00上课")
    hit("拆开核对")
    p.get_by_label("已核对第 1 项").check()
    hit("保存勾选的 1 项")
    p.locator(".day-slot").first.click()
    hit("五分钟预习")
    field("本节范围").select_option("rcal4")
    see("目录前一章")
    field("我的课前尝试").fill("中间必须连续")
    hit("核对课前题")
    hit("还要复习")
    see("历次预习")
    p.reload()
    expect(field("我的课前尝试")).to_have_value("中间必须连续")
    hit("去补这章")
    see("连续性与零点")
    assert not net, net
    checkpoint(
        "explicit chapter choice, recall response, refresh to prior chapter and no POST while offline"
    )
    for width in [320, 390, 768, 1280]:
        p.set_viewport_size({"width": width, "height": 760})
        for route in [
            "paths",
            "paths/new-portrait",
            "portfolio",
            address.split("#/")[1],
        ]:
            goto(route)
            p.evaluate('document.documentElement.style.fontSize="20px"')
            assert p.evaluate("document.documentElement.scrollWidth") <= width, (
                width,
                route,
            )
    checkpoint("16 layout checks")
