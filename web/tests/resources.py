"""From an empty personal library to a saved and independently verifiable result."""

from web_harness import checkpoint, scenario
from playwright.sync_api import expect

with scenario("resources") as app:
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844},
        has_touch=True,
        is_mobile=True,
        accept_downloads=True,
    )
    app.page = p = app.newtab(ctx)
    goto, field, see, hit = app.goto, app.field, app.see, app.hit
    goto("today")
    app.wait_offline_ready()
    ctx.set_offline(True)
    p.locator(".door-row button").first.tap()
    see("我的资料 · 0")
    expect(p.locator(".chapter-link")).to_have_count(76)
    hit("展开 12 个学科")
    p.locator(".subject-filter button").filter(has_text="学术写作").tap()
    expect(p.locator(".chapter-link")).to_have_count(4)
    hit("展开 12 个学科")
    p.locator(".subject-filter button").filter(has_text="全部学科").tap()
    field("搜索公共资料").fill("会计等式")
    p.locator(".chapter-link").first.tap()
    see("借入资金")
    hit("收藏这一章")
    field("本章笔记").fill("借入记录不能计入收入")
    p.locator(".paragraph").nth(2).click()
    see("已存本机")
    p.reload(wait_until="networkidle")
    expect(field("本章笔记")).to_have_value("借入记录不能计入收入")
    expect(p.locator(".paragraph").nth(2)).to_have_attribute("aria-pressed", "true")
    field("围绕所选段落提问").fill("为什么现金买设备不影响权益？")
    hit("转成我的疑问")
    see("疑问详情")
    see("现金减少")
    goto("resources")
    expect(field("搜索公共资料")).to_have_value("会计等式")
    hit("我的标注")
    see("借入记录不能计入收入")
    field("搜索公共资料").fill("线代")
    hit("公式与方法")
    expect(p.locator(".chapter-link")).to_have_count(8)
    see("正定矩阵")
    hit("复习提纲")
    see("主元数就是矩阵的秩")
    app.shot("outlines")
    checkpoint(
        "unprimed library, twelve subjects, all 76 chapters offline, notes, filter and per-paragraph handoff"
    )
    hit("期末模拟")
    hit("开始线性代数期末模拟")
    see("答题进度")
    field("本题作答").fill("9999")
    hit("下一题")
    field("本题作答").fill("16")
    see("已存本机")
    p.reload(wait_until="networkidle")
    expect(field("本题作答")).to_have_value("16")
    hit("查这章讲义")
    see("行列式与可逆性")
    hit("返回未交答卷")
    see("已借助讲义")
    hit("上一题")
    see("先自己试一遍")
    expect(field("本题作答")).to_have_value("9999")
    p.once("dialog", lambda d: d.accept())
    hit("提前交卷")
    see("数值相符 1")
    see("需重练 1")
    see("借助讲义")
    p.reload(wait_until="networkidle")
    with p.expect_download() as dl:
        hit("导出核对版")
    txt = dl.value.path().read_text(encoding="utf8")
    assert "9999" in txt and "16" in txt and "解析" in txt and "不能计入收入" not in txt
    pdf = p.pdf(format="A4")
    assert pdf.startswith(b"%PDF-") and len(pdf) > 20000
    goto("resources")
    p.get_by_role("button", name="只练这门课的错题", exact=False).first.click()
    see("薄弱点重练")
    see("01 / 1")
    expect(field("本题作答")).to_have_value("")
    field("本题作答").fill("4")
    hit("交卷看解析")
    see("数值相符 1")
    goto("resources")
    expect(p.get_by_role("button", name="只练这门课的错题", exact=False)).to_have_count(
        0
    )
    checkpoint(
        "unfinished paper restored, consulted chapters only, export isolates personal data, exact wrong-item retry"
    )
    for w in [320, 390, 768, 1280]:
        p.set_viewport_size({"width": w, "height": 860})
        for dest in [
            "resources",
            "reader/rcal4",
            "papers",
            "labs",
            "changes",
            "examples/python",
            "examples/ratio",
            "examples/history",
            "examples/fix",
        ]:
            goto(dest)
            p.locator(".boot").wait_for(state="hidden")
            p.evaluate("document.documentElement.style.fontSize='20px'")
            assert p.evaluate("document.documentElement.scrollWidth<=innerWidth+1"), (
                w,
                dest,
            )
    checkpoint("36 extra layout checks at 20px base text")
