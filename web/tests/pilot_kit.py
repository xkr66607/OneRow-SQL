"""Check the actual files created by node tools/build-pilot.mjs with a local build."""
import os
import re
from pathlib import Path

from playwright.sync_api import expect
from web_harness import scenario, checkpoint

# Run only against the synthetic, unmodified kit produced by the project.
root = Path(__file__).resolve().parents[2]
kit = Path(os.environ["SHIWEN_PILOT"]).resolve(strict=True)
assert kit.parent == root / "outputs" and kit.name.startswith("Shiwen-Pilot-")
board = kit / "practice-board.html"
assert board.read_bytes() == (root / "tools" / board.name).read_bytes()
assert all(not path.is_symlink() and path.is_file() for path in kit.iterdir())

with scenario("pilot-kit") as app:
    ctx = app.study_context(viewport={"width": 390, "height": 844}, has_touch=True)
    app.page = p = app.newtab(ctx)
    hit, field, see = app.hit, app.field, app.see
    writes = []
    p.on("request", lambda r: writes.append(r.method) if r.method not in ("GET", "HEAD") else None)
    app.goto("paths/works")
    app.wait_offline_ready()
    ctx.set_offline(True)

    def select(name):
        field("选择脱敏表").set_input_files(str(kit / name))
        expect(field("粘贴或修改表格")).to_have_value((kit / name).read_text(encoding="utf8"))
        hit("读取表格")

    def run(rule, amounts):
        field("Python 筛选条件").fill(rule)
        field("预测合计（元）").fill(amounts)
        hit("运行并保存")
        expect(p.locator(".pj-total")).to_have_text("¥ " + amounts)

    def hand_in(why):
        field("说明依据").fill(why)
        hit("提交本节作品")

    field("一句话学习目标").fill("我要学 Python 做费用月报")
    hit("现在开课 · Python 费用月报")
    select("october.csv")
    run("r['category'] == '交通'", "7.36")
    hand_in("交通凭证 T4 重复，保留一行。")
    hit("进入下一节")
    run("r['month'] == '2026-10' and r['cents'] > 0", "23.56")
    see("第 4 行漏算")
    run("r['month'] == '2026-10'", "21.03")
    see("差额 -2.53 元")
    hand_in("十月扣除印刷退款，排除 9 月。")
    hit("进入下一节")
    select("november.csv")
    run("r['month'] == '2026-11'", "19.56")
    hand_in("T08 重复，R31 两行待核，剔除不存在的日期。")
    hit("留在这里复查")
    hit("我的作品 3")
    p.locator("summary").filter(has_text="换表交一份月报").click()
    see("计入原表第 2、3、4 行")
    checkpoint("October refund and November exported kit with different headers and conflicting receipts")

    app.goto("labs")
    p.get_by_role("button", name=re.compile("^跑一段循环")).first.click()
    hit("推演我的 Python")
    program = (kit / "loop.txt").read_text(encoding="utf8")
    for code, prediction in [(program, "32 23 18"), (program.replace("1, 4", "1, 5"), "32 23 18 17")]:
        field("我的 Python 代码").fill(code)
        field("预测运行结果").fill(prediction)
        hit("提交预测并推演")
        see("逐轮累计值都相符")
        see("已存本机")
        if code == program:
            hit("改一个条件")
    see("改变了终点。最终值 18 → 17。")
    assert not writes, writes
    checkpoint("Subtraction with one changed upper bound, no network writes")

    b = app.page = app.newtab(ctx)
    net = []
    b.on("request", lambda r: net.append(r.method) if r.url.startswith(("http:", "https:")) else None)
    b.goto(board.as_uri())
    for width in (320, 390, 1366):
        b.set_viewport_size({"width": width, "height": 720})
        expect(b.locator("#board")).to_have_text("y = 2x − 1")
        b.get_by_text("只改常数项").click()
        expect(b.locator("#board")).to_have_text("y = 2x − 3")
        assert b.evaluate("document.documentElement.scrollWidth <= innerWidth")
        b.get_by_text("回到第一版").click()
    b.get_by_text("两句跟读").click()
    start = b.locator("#start")
    start.click()
    expect(b.locator("#board")).to_have_text("…")
    b.locator("#reset").click()
    expect(start).to_be_enabled()
    start.click()
    expect(b.locator("#board")).to_have_text("The lab opens at nine.", timeout=5000)
    expect(b.locator("#board")).to_have_text("Bring your blue notebook.", timeout=7500)
    expect(b.locator("#board")).to_have_text("完成", timeout=7500)
    assert "The lab opens at night." in (kit / "lab.vtt").read_text(encoding="utf8")
    assert not net, net
    checkpoint("Offline practice board, cancel, real timed twelve-second replay and mismatch cue")
