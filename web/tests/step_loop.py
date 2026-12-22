"""Own code in two languages, no gateway. Compare hints and recompute subscript and total."""
import re
from playwright.sync_api import expect
from web_harness import checkpoint, scenario

with scenario("step_loop") as app:
    ctx = app.browser.new_context(viewport={"width":360,"height":780}, is_mobile=True, has_touch=True)
    app.page = p = app.newtab(ctx)
    calls = []
    p.on("request", lambda r: calls.append(r.url) if r.method == "POST" else None)
    field, hit, see = app.field, app.hit, app.see
    app.goto("capture")
    app.wait_offline_ready()
    ctx.set_offline(True)
    for j,(src,attempt,cue) in enumerate([
        ("月报只计第二区间。for (int k = 1; k < 6; k++) { paid += rent[k]; }", "下标跟着第一个月就是 0。","第一次进入循环体"),
        ("for t in range(2,8):\n    count += late[t]", "每次只保留了当天的迟到人数。", "更新前的值换成另一个数")
    ]):
        app.goto("capture")
        field("材料原文").fill(src)
        field("我的疑问").fill("这段循环怎么算？")
        hit("保存并继续学习")
        p.wait_for_url("**/#/item/*")
        hit("问 AI")
        hit("本机分步辅导 · 不用配置")
        field("我试到哪一步").fill(attempt)
        hit("只给一步提示")
        see(cue)
        hit("换个情境试试")
        see("本机出题 · 未调用模型")
        hit("现在试一道")
        see("六个托盘")
        prompt = p.locator(".step-try .prose").first.inner_text()
        assert "第一轮读下标" not in prompt
        tray = [int(n) for n in re.search(r"\[([^\]]+)\]",prompt).group(1).split(",")]
        n, start = map(int, re.search(r"已有 (\d+) 件，从下标 (\d+)",prompt).groups())
        for i in range(start,start+2):
            n += tray[i]
        field("第二轮读取的下标").fill(str(i))
        field("第二轮结束时的累计值").fill(str(n+j))
        field("这一次我会怎么做").fill("每轮只移动一行，从上轮小计继续加。")
        hit("我没用帮助")
        hit("提交再看参考")
        see("第二轮读取的下标 · 数值相符")
        see("第二轮结束时的累计值 · " + ("再核对" if j else "数值相符"))
        see("第一轮读下标")
        app.shot("check-" + str(j))
        hit("回到今日")
        checkpoint("Changed code and attempt, subscript independent of total " + str(j))
    assert not calls
    checkpoint("No POST during offline practice")
