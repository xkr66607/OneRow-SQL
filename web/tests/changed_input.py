"""Keep the same mistake through an open response and an offline restart in two subjects."""
from decimal import Decimal
import json
from pathlib import Path

from playwright.sync_api import expect

from web_harness import checkpoint, scenario


def check_numbers():
    # Expected values are calculated from the two problems, never from the answer keys.
    freight = Decimal("250") / (200 + 300)
    assert (200 * freight, 300 * freight) == (100, 150)
    unit_cost = Decimal("360") / (2 + 7)
    assert (2 * unit_cost, 7 * unit_cost) == (80, 280)
    meter = Decimal("3.00") / Decimal("10.0")  # volts per kilohm, in mA
    assert Decimal("0.80") - meter == Decimal("0.50")
    assert Decimal("0.20") - meter == Decimal("-0.10")


cases = [
    ("accounting", "2.6", ["500 千克", "125 元、125 元", "33.33 元、66.67 元", "21000"],
     "100 元、150 元",
     "运单按空间计费。360÷9=40 元/立方米，甲 80 元，乙 280 元。两笔明细合计 360 元，与总账应付及运单相符。"),
    ("physics-lab", "7.2", ["0.30 mA", "0.80 mA、3.75 kΩ", "下降到 0.65 mA", "偏小"],
     "0.50 mA、6.0 kΩ",
     "表支路 3.00÷10.0=0.30 mA，元件 0.20−0.30=−0.10 mA，与无源正电阻矛盾。保留原读数，查接线、单位、量程内阻和零位，另记重测时间和示数。"),
]


def try_subject(app, course, section, picks, fixed, explanation):
    data = json.loads((Path(__file__).resolve().parents[2] / "curriculum" / (course + ".json")).read_text("utf8"))
    lesson = next(l for ch in data["chapters"] for l in ch["lessons"] if l["id"] == section)
    ctx = app.study_context(viewport={"width": 320, "height": 740}, reduced_motion="reduce",
                            timezone_id="Asia/Shanghai")
    app.page = p = app.newtab(ctx)
    writes = []
    p.on("request", lambda req: writes.append(req.method) if req.method not in {"GET", "HEAD"} else None)

    def fit():
        assert p.evaluate("document.documentElement.scrollWidth <= innerWidth + 1")

    def pick(value):
        node = p.locator(".sw-options button").filter(has=p.get_by_text(value, exact=True))
        node.press("Enter")
        expect(node).to_have_attribute("aria-pressed", "true")

    app.goto()
    app.wait_offline_ready()
    ctx.set_offline(True)
    app.goto("semester/" + course + "~" + section)
    app.hit("例题推演")
    app.hit("推演 · 第 1 步")
    for i, (task, value) in enumerate(zip(lesson["steps"] + [lesson["training"]], picks, strict=True)):
        app.see(task["question"])
        assert task["explain"] not in p.locator("body").inner_text()
        pick(value)
        fit()
        app.hit("提交再看解析")
        app.see("客观题 0 / 1 分" if i == 1 else "客观题 1 / 1 分")
        if i == 1:
            original = p.url
            app.see(fixed)
        if i >= 2:
            app.see("本题独立答对 · 同节还有 1 题待巩固")
        fit()
        app.hit("接着推演" if i < 3 else "换个情境试试")

    transfer = lesson["transfer"]
    app.see(transfer["question"])
    field = p.get_by_role("textbox", name="我的回答", exact=True)
    field.fill(explanation)
    app.hit("保存退出")
    p.wait_for_url("**/#/workbook/" + course)
    p.reload()
    p.get_by_role("button").filter(has_text="继续未交卷").first.click()
    expect(field).to_have_value(explanation)
    assert transfer["explain"] not in p.locator("body").inner_text()
    app.hit("提交再看解析")
    app.see("自评只记录")
    app.see(explanation)
    assert "客观题 1 / 1 分" not in p.locator("body").inner_text()
    for point in transfer["rubric"]:
        app.see(point)
    app.hit("符合要点")
    app.see("自评 · 符合要点")
    rated = p.url
    fit()
    checkpoint(course + " held the wrong step through an offline draft, restart and an open self-rating")

    def schedule(count):
        app.goto("workbook/" + course)
        app.hit("复习安排 1")
        row = p.locator(".sw-task .sw-line button")
        expect(row).to_have_count(1)
        if count:
            expect(row).to_contain_text("待巩固 1 题")
        else:
            expect(row).not_to_contain_text("待巩固")
        return row

    schedule(1).click()
    app.see(lesson["steps"][1]["question"])
    app.hit("重做这题 · 推演 · 第 2 步")
    pick(fixed)
    app.hit("提交再看解析")
    app.see("客观题 1 / 1 分")
    schedule(0)
    p.goto(original)
    app.see("客观题 0 / 1 分")
    expect(p.locator(".sw-mine")).to_contain_text(picks[1])
    p.goto(rated)
    app.see("自评 · 符合要点")
    expect(p.locator(".sw-mine")).to_contain_text(explanation)
    assert not writes, writes
    assert not p.evaluate("navigator.onLine")
    checkpoint(course + " only the targeted retry resolved the issue, retained the original and the separate self-rating")
    ctx.close()


check_numbers()
with scenario("changed-input") as app:
    for case in cases:
        try_subject(app, *case)
