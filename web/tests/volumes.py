from web_harness import scenario, checkpoint
from playwright.sync_api import expect
from pathlib import Path
import json, re

data = json.loads(Path(__file__).with_name("volume-exercise.json").read_text("utf-8"))
with scenario("volumes") as app:
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844}, has_touch=True
    )
    p = app.page = app.newtab(ctx)
    posts = []
    p.on("request", lambda r: posts.append(r.url) if r.method == "POST" else None)
    p.on("dialog", lambda d: d.accept())
    field, hit, see = app.field, app.hit, app.see
    checks = 0

    def layout(tag):
        global checks
        for w in (320, 390, 768, 1280):
            p.set_viewport_size({"width": w, "height": 820})
            p.evaluate('document.documentElement.style.fontSize="20px"')
            assert p.evaluate("document.documentElement.scrollWidth") <= w, (
                tag,
                w,
                p.evaluate("document.documentElement.scrollWidth"),
            )
            checks += 1
        p.evaluate('document.documentElement.style.fontSize=""')
        p.set_viewport_size({"width": 390, "height": 844})
        app.shot(tag)

    app.goto("library")
    app.wait_offline_ready()
    ctx.set_offline(True)
    hit("长文书架")
    hit("放入长文")
    field("书名或论文标题").fill("训练时学习率的选择")
    field("版次或日期").fill("初稿")
    field("书页减文件页").fill("-1")
    raw = (
        data["before"]
        + "\n# 附录\n"
        + "\n".join("样本 " + str(i) + " 的重复权重尚需核实。" for i in range(12000))
    )
    sample = app.out / "extended.txt"
    sample.write_text(raw, encoding="utf-8")
    field("导入长文文件").set_input_files(sample)
    see("/ " + str(len(raw)) + " 字")
    assert len(field("长文正文").input_value()) <= 4800
    hit("下一段预览")
    hit("上一段预览")
    checkpoint("loaded long file with bounded editor")
    hit("存入并阅读")
    see("点句子查概念")
    p.locator(".ink-line").filter(has_text="Gradient descent").click()
    expect(app.btn("翻译这句")).to_be_disabled()
    expect(app.btn("本机朗读")).to_be_disabled()
    field("我的疑问").fill("能否固定步长")
    field("句旁批注").fill("一维时先核对导数")
    field("对照译文").fill("梯度下降调整参数")
    hit("保存本句")
    see("已保存")
    hit("梯度下降 · gradient descent")
    hit("先弄懂导数")
    hit("先弄懂函数")
    hit("收进本句术语表")
    see("从本句术语移除")
    p.reload()
    see("给定定义域")
    layout("prerequisite")
    hit("返回导数")
    hit("返回梯度下降")
    hit("回到这句原文")
    expect(p.locator(".ink-line[aria-pressed=true]")).to_contain_text(
        "Gradient descent"
    )
    expect(field("我的疑问")).to_have_value("能否固定步长")
    expect(field("对照译文")).to_have_value("梯度下降调整参数")
    anchor = p.locator(".ink-line[aria-pressed=true]").bounding_box()
    assert 0 <= anchor["y"] < 610, anchor
    layout("position")
    hit("目录与定位")
    field("在本版全文检索").fill("样本 11999")
    p.locator(".ink-result").filter(has_text="样本 11999").first.click()
    see("第 12006 句")
    p.reload()
    expect(p.locator(".ink-line[aria-pressed=true]")).to_contain_text("11999")
    checkpoint(
        "12006 sentences offline, reply tree persisted on third level, focused return, search and last position"
    )
    hit("加入新版")
    field("版次或日期").fill("修订")
    field("长文正文").fill(data["after"])
    hit("保存新版")
    hit("换版核对")
    p.locator("dialog .ink-result").first.click()
    hit("关联第 2 句")
    hit("关联第 4 句")
    layout("migration")
    hit("确认关联 2 处")
    hit("我的批注 · 1")
    p.locator("dialog .link").filter(has_text="第 4 句").first.click()
    see("关联的旧批注")
    expect(field("对照译文")).to_have_value("")
    hit("资料体检")
    see("无文字页　2")
    see("本版独有例题候选 · 1")
    see("疑似缺字 · 1")
    p.locator("dialog .ink-check-row").first.get_by_role("button",name="加入互补清单").click()
    see("互补章节 · 已选 1 节")
    p.locator("dialog .ink-check-row").filter(has_text="未标读完").first.get_by_role("button", name="我已读完本节").click()
    hit("对照版 · 初稿")
    p.locator("dialog .ink-check-row").filter(has_text="未标读完").first.get_by_role("button",name="加入互补清单").click()
    see("互补章节 · 已选 2 节")
    layout("complement")
    hit("关闭")
    p.reload(wait_until="networkidle")
    hit("资料体检")
    see("互补章节 · 已选 2 节")
    p.locator("dialog summary").filter(has_text="查看已选章节").click()
    expect(p.locator("dialog .ink-check")).to_contain_text(["印刷页码", "已读"])
    p.locator("dialog .ink-check").filter(has_text="互补章节").get_by_role("button",name="移出清单").last.click()
    see("互补章节 · 已选 1 节")
    hit("关闭")
    checkpoint("two editions, explicit read status and a removable pair of chapter pointers survive reload")
    hit("回旧版原句")
    expect(field("句旁批注")).to_have_value("一维时先核对导数")
    hit("换版核对")
    p.locator("dialog .ink-result").first.click()
    hit("撤销本版关联")
    hit("本书设置")
    p.get_by_role("checkbox", name=re.compile("允许朗读")).check()
    see("已保存权限")
    hit("关闭")
    hit("我的批注 · 1")
    expect(p.locator("dialog .link").filter(has_text="修订")).to_have_count(0)
    with p.expect_download() as d:
        hit("导出本书批注")
    doc = d.value.path().read_text("utf8")
    assert (
        "一维时先核对导数" in doc
        and "能否固定步长" in doc
        and "函数" in doc
        and "Gradient descent" not in doc
    )
    hit("关闭")
    checkpoint(
        "reviewed 1 to 2 mapping, old translation not transplanted, text health, undo, export excludes raw lines"
    )
    app.goto("volumes")
    hit("放入长文")
    field("版次或日期").fill("电子讲义")
    field("导入长文文件").set_input_files(app.out / "lecture.pdf")
    expect(field("长文正文")).to_have_value(re.compile("气孔关闭"))
    hit("存入并阅读")
    hit("目录与定位")
    field("在本版全文检索").fill("气孔关闭")
    see("文件页 2")
    p.locator("dialog .ink-result").first.click()
    expect(p.locator(".ink-line[aria-pressed=true]")).to_contain_text("水分散失")
    assert not posts, posts
    checkpoint(
        f"offline 2-page PDF text, ordered page location, {checks} width checks, no posts"
    )
