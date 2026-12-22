"""User-supplied Python text and a single changed bound, no external code execution."""
import re
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

original = """daily = [9, 4, 7, 3, 8, 5]
current = 20
for pos in range(1, 3):
    current += daily[pos]
print(current)"""
different = """losses = [4, 3, 7, -4]
stock = 10
for q in range(-1, -4, -1):
    stock -= losses[q]"""

with scenario("loop_program") as app:
    ctx=app.browser.new_context(viewport={"width":360,"height":800},has_touch=True)
    app.page=p=app.newtab(ctx)
    sends=[]
    dialogs=[]
    def dismissed(dialog):
        dialogs.append(dialog.message)
        dialog.dismiss()
    p.on('dialog',dismissed)
    p.on("request",lambda r: sends.append(r.url) if r.method not in ("GET","HEAD") else None)
    field,hit,see=app.field,app.hit,app.see
    def shot(name):
        for width in [320,390,768,1280]:
            p.set_viewport_size({"width":width,"height":840})
            assert p.evaluate("document.documentElement.scrollWidth<=innerWidth+1"),(name,width)
        p.set_viewport_size({"width":390,"height":844})
        app.shot(name)

    app.goto("labs")
    app.wait_offline_ready()
    ctx.set_offline(True)
    p.get_by_role("button", name=re.compile("^跑一段循环")).first.click()
    hit("推演我的 Python")
    field("我的 Python 代码").fill(original.replace("1, 3","4, 9"))
    see("第 3 轮在第 4 行越界")
    expect(app.btn("提交预测并推演")).to_be_disabled()
    field("我的 Python 代码").fill(original)
    see("步长 1，不含 3")
    expect(p.get_by_text("最终值 31",exact=True)).to_have_count(0)
    hit("提交预测并推演")
    see("请先预测结果")
    field("预测运行结果").fill("24 28")
    hit("提交预测并推演")
    see("第 2 轮开始不同")
    hit("下一步")
    see("current　20 → 24")
    field("直接停在第几轮").select_option("2")
    see("pos = 2")
    see("最终值 31")
    hit("上一步")
    see("pos = 1")
    see("已存本机")
    p.reload()
    see("current　20 → 24")
    shot("steps")
    checkpoint("invalid index, guarded prediction, pause at 2 and return to 1 after offline reload")
    hit("改一个条件")
    field("我的 Python 代码").fill(original.replace("1, 3","1, 4"))
    field("预测运行结果").fill("24 31 34")
    hit("提交预测并推演")
    see("改变了终点。最终值 31 → 34。")
    see("从第 3 轮起不同")
    see("逐轮累计值都相符")
    field("这次为什么不同").fill("上界右移多读了下标 3。")
    see("已存本机")
    p.reload()
    expect(field("这次为什么不同")).to_have_value("上界右移多读了下标 3。")
    shot("comparison")
    field("回放已保存的代码").select_option("1")
    see("current　20 → 24")
    checkpoint("new exclusive bound, comparison persists and past turn replays")
    hit("改一个条件")
    field("我的 Python 代码").fill(original.replace("daily","visits"))
    field("预测运行结果").fill("34")
    hit("提交预测并推演")
    see("终点从 3 改成 4")
    see("多读 visits[3] = 3")
    hit("改一个条件")
    field("我的 Python 代码").fill(original.replace("daily","visits").replace("1, 3","1, 4"))
    field("预测运行结果").fill("24 31 34")
    hit("提交预测并推演")
    see("逐轮累计值都相符")
    see("改变了终点。最终值 31 → 34。")
    checkpoint("checked a competing explanation against a re-predicted program")
    hit("改一个条件")
    field("我的 Python 代码").fill(different)
    field("预测运行结果").fill("4")
    hit("提交预测并推演")
    field("直接停在第几轮").select_option("3")
    see("最终值 4")
    see("q = -3")
    p.get_by_text("从这次差异继续提问",exact=True).click()
    field("准备追问").fill("为何第三轮读取的是第二个数？")
    hit("确认存为本机疑问")
    p.wait_for_url("**/#/guide/*")
    assert not dialogs,dialogs
    see("为何第三轮读取的是第二个数")
    expect(p.get_by_text("losses = [",exact=False)).to_have_count(0)
    assert not sends
    checkpoint("new negative-index subtraction, local follow-up, no submission to server")
