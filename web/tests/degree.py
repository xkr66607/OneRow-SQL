from web_harness import scenario, checkpoint
from playwright.sync_api import expect
from pathlib import Path
import json

data = json.loads(Path(__file__).with_name("degree-exercise.json").read_text("utf8"))
with scenario("degree") as app:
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
    goto("agenda")
    app.wait_offline_ready()
    ctx.set_offline(True)
    hit("选课与学分")
    hit("添加个人方案")
    for key, name in zip(
        ["school", "alias", "cohort", "major", "campus", "term"],
        ["学校", "校名别称", "入学届别", "专业与方向", "校区", "目标学期"],
    ):
        field(name).fill(data[key])
    field("培养要求数据").fill("缺一列,2")
    see("要求第 1 行")
    expect(app.btn("保存个人方案")).to_be_disabled()
    field("培养要求数据").fill(data["rules"])
    hit("已修成绩")
    file = app.out / "score.tsv"
    file.write_text(data["earned"].replace(",", "\t"), encoding="utf-8")
    field("从文件追加到已修成绩").set_input_files(file)
    expect(field("已修成绩数据")).to_have_value(data["earned"].replace(",", "\t"))
    hit("学期开课")
    field("学期开课数据").fill(data["offers"])
    hit("保存个人方案")
    see("必修 · 3 / 5.5")
    see("列入计算 1 条")
    see("与第 1 行重复")
    see("同一认定代码")
    app.shot("verified")
    hit("选课推演")
    hit("固定统计学 甲")
    see("时间冲突 · 统计学")
    see("先修待确认 EC")
    field("兴趣或目标").fill("写作")
    hit("重新排序")
    expect(app.btn("松开统计学 甲")).to_be_visible()
    hit("试排组合")
    see("新建议 1 门")
    hit("存为拟选组合")
    see("仅看固定 2 门")
    p.reload()
    hit("选课推演")
    see("仅看固定 2 门")
    expect(app.btn("松开写作 丁")).to_be_visible()
    app.shot("elective")
    checkpoint(
        "TSV, transfer pending, dedup, conflict, odd/even, alternative, saved locks unaffected by interest"
    )
    hit("另一届或方向")
    field("学校").fill("北岭学院")
    field("入学届别").fill("2027")
    field("目标学期").fill("2028 春季")
    hit("已修成绩")
    expect(field("已修成绩数据")).to_have_value("")
    hit("学期开课")
    field("学期开课数据").fill(
        data["offers"].splitlines()[1].replace("抽样", "抽样+访谈")
    )
    hit("保存个人方案")
    see("没有培养方案")
    hit("跨校对照")
    see("独有　访谈")
    see("独有　编程实验")
    goto("degree")
    field("按校名、简称或方向查找").fill("明湖")
    p.locator(".degree-link").filter(has_text="明湖学院").first.click()
    see("必修 · 3 / 5.5")
    hit("选课推演")
    see("仅看固定 2 门")
    for w in [320, 390, 768, 1280]:
        p.set_viewport_size({"width": w, "height": 780})
        p.evaluate('document.documentElement.style.fontSize="20px"')
        assert p.evaluate("document.documentElement.scrollWidth") <= w, w
    assert not net, net
    checkpoint(
        "two independent cohorts, alias search and topic overlap never replaced credit or enrollment; offline"
    )
