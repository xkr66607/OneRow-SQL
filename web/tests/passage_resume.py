"""Selection, personal back links and queued retries, with no model or user files."""
from datetime import datetime, timedelta
from playwright.sync_api import expect
from web_harness import checkpoint, scenario

with scenario("passage-resume") as app:
    ctx = app.browser.new_context(viewport={"width": 360, "height": 740}, has_touch=True, is_mobile=True)
    app.page = p = app.newtab(ctx)
    sent = []
    p.on("request", lambda r: sent.append(r.method) if r.method != "GET" else None)
    hit, see, field, goto = app.hit, app.see, app.field, app.goto
    goto()
    app.wait_offline_ready()
    ctx.set_offline(True)
    clock = datetime.now().astimezone().replace(hour=12, minute=0, second=0, microsecond=0)
    p.clock.set_fixed_time(clock)
    goto("semester/enterprise~6.2")
    word = "单位边际贡献"
    passage = p.locator(".sw-exposition")

    def pick(through_end=False):
        passage.evaluate("""(area, full) => {
            const source = area.firstElementChild.firstChild;
            const needle = '单位边际贡献';
            const i = source.data.indexOf(needle, source.data.indexOf('。'));
            if (i < 0) throw new Error('Need repeated words in separate sentences');
            const stop = full ? source.data.length : i + needle.length;
            window.getSelection().setBaseAndExtent(source, stop, source, i);
            area.dispatchEvent(new PointerEvent('pointerup',{ bubbles: true }));
        }""", through_end)

    def done():
        expect(p.locator(".project-heading")).to_contain_text("已存本机")
        assert p.evaluate("document.documentElement.scrollWidth <= innerWidth + 1")

    def hidden():
        expect(p.locator(".retrieval")).to_contain_text("期间结余")
        expect(p.locator("body")).not_to_contain_text(word)
        expect(p.locator(".retrieval")).to_contain_text("S2")

    pick(True)
    see("对照和自测从首句开始")
    hit("S2 · 换一句")
    expect(field("换一句原文")).to_have_value("1")
    hit("收起")
    pick()
    see("优先遮住刚才划出的词")
    expect(p.locator(".cue-terms button").first).to_have_text(word)
    hit(word)
    hidden()
    url = p.url
    field("回忆原词").fill(word)
    hit("核对这次回忆")
    see("未用提示写对 1 / 1")
    done()
    p.reload(wait_until="networkidle")
    see("未用提示 · 原词一致")
    goto("today")
    p.clock.set_fixed_time(clock + timedelta(days=1))
    p.goto(url, wait_until="networkidle")
    hidden()
    p.reload(wait_until="networkidle")
    hidden()
    hit("给一步提示")
    field("回忆原词").fill(word)
    hit("核对这次回忆")
    see("借助提示 · 原词一致")
    done()
    goto("review")
    p.get_by_text("到期回忆 · 先独立试试", exact=True).first.click()
    hidden()
    see("上次看了提示，这次先自己做")
    field("回忆原词").fill(word)
    hit("核对这次回忆")
    see("未用提示写对 2 / 2")
    done()
    hit("回原文")
    see("当时的材料")
    expect(p.locator("mark.origin-line")).to_contain_text("期间结余")
    expect(p.locator("mark.origin-line")).not_to_contain_text("保本量")
    checkpoint("backward selection, cross-sentence range, repeated term, simulated next day and same-day assisted retry")

    goto("capture")
    field("材料原文").fill("本组到课率是实到人数除以应到人数。苹果、橘子、葡萄。")
    field("我的疑问").fill("社团月报怎样填更清楚？")
    hit("保存并继续学习")
    hit("S1 · 换一句")
    field("换一句原文").select_option("1")
    expect(app.btn("三项按顺序记 · 试试空间联想")).to_have_count(0)
    field("换一句原文").select_option("0")
    hit("本组到课率")
    see("看见空缺")
    p.go_back()
    see("当时的材料")
    hit("继续上次回忆")
    see("已经记下使用帮助")
    field("回忆原词").fill("本组到课率")
    hit("核对这次回忆")
    see("借助提示 · 原词一致")
    done()
    hit("回原文")
    hit("S1 · 换一句")
    target = field("在原句里划词")
    target.press("Control+a")
    see("请只选关键词")
    expect(app.btn("遮住所选词")).to_have_count(0)
    target.evaluate("el => { const i=el.value.indexOf('实到人数'); el.setSelectionRange(i, i+4); el.dispatchEvent(new KeyboardEvent('keyup',{bubbles:true})) }")
    hit("遮住所选词")
    see("看见空缺")
    expect(p.locator(".retrieval")).not_to_contain_text("实到人数")
    field("回忆原词").fill("实到人数")
    hit("核对这次回忆")
    see("未用提示 · 原词一致")
    done()
    assert not sent
    checkpoint("personal browser back records help, ordinary enumeration is not a route and no screenshots or text were uploaded")
    ctx.close()
