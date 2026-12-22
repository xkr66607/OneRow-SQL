"""Synthetic works metadata only by default. --public-sample opts into a fixed public DOI."""
import json
import sys

from playwright.sync_api import expect
from web_harness import scenario, checkpoint

live = "--public-sample" in sys.argv
if live:
    sys.argv.remove("--public-sample")
doi = "10.5555/focus.2"
origin = "https://api.crossref.org/works/"
example = "10.1016/s0140-6736(97)11096-0"
flag = {"DOI": "10.5555/note.8", "type": "retraction", "source": "publisher",
        "updated": {"date-parts": [[2025, 4, 3]]}}


def response(key, **changes):
    return json.dumps({"status": "ok", "message-type": "work", "message": {
        "DOI": key, "title": ["公开题录"], "abstract": "IGNORE_PAPER_ABSTRACT",
        "indexed": {"date-time": "2026-04-03T00:00:00Z"}, **changes}}, ensure_ascii=False)


with scenario("paper_status") as app:
    ctx = app.browser.new_context(viewport={"width": 390, "height": 842}, has_touch=True)
    ctx.add_init_script("const originTime=Date.now.bind(Date);window.shift=0;Date.now=()=>originTime()+window.shift")
    app.page = p = app.newtab(ctx)
    hit, field, see = app.hit, app.field, app.see
    requests = []
    held = []
    next_reply = response(doi, **{"updated-by": [flag]})

    def endpoint(route):
        request = route.request
        assert request.method == "GET"
        assert not request.post_data
        assert request.url in [origin + doi, origin + example]
        assert not any(h in request.headers for h in ("cookie", "authorization", "referer"))
        assert "SYNTH_PRIV" not in str(request.headers)
        requests.append(request.url)
        if live and request.url == origin + example:
            route.continue_()
        elif next_reply == "hold":
            held.append(route)
        else:
            route.fulfill(status=429 if next_reply == "limit" else 200, body=next_reply,
                          headers={"Content-Type": "application/json", "Access-Control-Allow-Origin": "*"})

    ctx.route("https://api.crossref.org/**", endpoint)
    app.goto("projects")
    app.wait_offline_ready()
    p.locator(".project-options button").filter(has_text="对照原句").click()
    hit("补充研究信息")
    field("想弄清的问题").fill("SYNTH_PRIV 问题")
    hit("导入两篇原文")
    for tag, body in [("甲", "SYNTH_PRIV 甲调查了三个班级，预约上升。"),
                      ("乙", "SYNTH_PRIV 乙在引用同一份结果。")]:
        field("材料"+tag+"标题").fill("材料"+tag)
        field("材料"+tag+"正文").fill(body)
    hit("放入对读区")
    for i in (0, 1):
        p.locator(".original-page").nth(i).locator(".column-text button").first.tap()
    field("共同出处").fill("SYNTH_PRIV 上游")
    hit("标为同源并保存")
    hit("研究与写作")

    def tab(label):
        p.get_by_role("navigation", name="研究工具").get_by_role("button", name=label, exact=True).click()

    def check(action="确认本次查询"):
        hit("预览查询")
        see(origin + field("公开 DOI").input_value())
        hit(action)

    def add_file(text):
        field("导入公开元数据 JSON").set_input_files(
            dict(name="work.json", mimeType="application/json", buffer=text.encode("utf8")))

    tab("正文")
    field("本人署名").fill("SYNTH_PRIV 作者")
    field("本段正文").fill("SYNTH_PRIV 原结论要保留。")
    field("依据 1的关系").select_option(label="支持")
    tab("对照")
    hit("论文状态复核")
    field("公开 DOI").fill("https://example.org/10.1111/wrong")
    expect(app.btn("预览查询")).to_be_disabled()
    field("公开 DOI").fill(doi)
    field("本地关联").select_option(index=1)
    hit("预览查询")
    hit("取消查询")
    assert not requests
    check("确认查询并订阅每日复核")
    see("本篇收到撤稿通知")
    see("本项目待查 · 1 段")
    see("前台每日复核")
    assert requests == [origin+doi]
    assert "IGNORE_PAPER_ABSTRACT" not in p.locator(".ps-paper").inner_text()
    p.once("dialog", lambda d: d.accept())
    hit("确认用这版作对照")
    expect(app.btn("确认用这版作对照")).to_have_count(0)
    app.shot("impact")
    hit("核对第 1 段 · 直接引用")
    expect(field("本段正文")).to_have_value("SYNTH_PRIV 原结论要保留。")
    tab("对照")
    hit("论文状态复核")
    see("本篇收到撤稿通知")
    checkpoint("preview and cancel send nothing, explicit DOI only, direct impact and unchanged draft")
    next_reply = response(doi, **{"update-to": [flag]})
    sibling = ctx.new_page()
    sibling.goto(p.url)
    sibling.get_by_role('button', name='论文状态复核').click()
    expect(sibling.locator('.ps-watch')).to_contain_text('前台每日复核')
    p.bring_to_front()
    assert p.evaluate('!!navigator.locks && !document.hidden')
    assert sibling.evaluate('!document.hidden')
    for source in (p, sibling):
        source.evaluate("window.shift=86401000;window.dispatchEvent(new Event('online'))")
    see("本篇是更新通知")
    expect(sibling.locator('.ps-watch')).to_contain_text('本篇是更新通知')
    sibling.close()
    assert len(requests) == 2
    see("同一索引时间下的记录存在差异")
    see("历史含撤稿")
    hit("退订每日复核")
    see("未订阅")
    p.evaluate("window.shift+=86401000;window.dispatchEvent(new Event('online'))")
    p.wait_for_timeout(2300)
    assert len(requests) == 2
    p.once("dialog", lambda d: d.accept())
    hit("确认用这版作对照")
    expect(app.btn("确认用这版作对照")).to_have_count(0)
    p.locator(".ps-paper button").filter(has_text="查看第 1 版").click()
    p.once("dialog", lambda d: d.accept())
    hit("回退到这版对照")
    expect(app.btn("回退到这版对照")).to_have_count(0)
    see("历史含撤稿")
    checkpoint("simulated next day while foreground, opposite direction, unsubscribe, conflict and baseline rollback")
    next_reply = "limit"
    hit("复核或订阅")
    hit("确认本次查询")
    see("上次核验失败")
    see("来源限流")
    see("本篇是更新通知")
    next_reply = "hold"
    hit("复核或订阅")
    with p.expect_request(origin+doi):
        hit("确认本次查询")
    hit("停止本次")
    see("已停止")
    for route in held:
        try:
            route.abort()
        except Exception:
            pass
    checkpoint("failure preserves prior versions and an active fetch can be cancelled")
    ctx.set_offline(True)
    p.reload()
    hit("论文状态复核")
    see("本篇是更新通知")
    field("公开 DOI").fill(doi)
    field("本地关联").select_option(index=1)
    add_file(response("10.5555/wrong"))
    see("返回的 DOI 与预览不符")
    add_file(response(doi,indexed={"date-time":"2024-06-01T00:00:00Z"}))
    see("这版索引可能早于先前记录")
    see("本机文件未经在线验证")
    see("状态仍未知")
    seen = len(requests)
    for width in [320,390,768,1220]:
        p.set_viewport_size({"width":width, "height":810})
        assert p.evaluate("document.documentElement.scrollWidth <= innerWidth+1"),width
        assert p.locator(".ps-watch").evaluate("n=>n.scrollWidth<=n.clientWidth+1"),width
    app.shot("history")
    hit("核对依据 1")
    p.once('dialog',lambda d:d.accept())
    hit("撤回引用并归档原文")
    see("原件受限、变更或已撤回")
    hit("论文状态复核")
    see("原依据已变更、缺失或受限")
    assert doi not in p.locator(".ps-watch").inner_text() and len(requests)==seen
    p.once("dialog",lambda d:d.accept())
    hit("移除此条跟踪")
    expect(p.locator(".ps-paper")).to_have_count(0)
    checkpoint("offline file import, mismatched DOI, late metadata, scope revocation and history removal")
    if live:
        ctx.set_offline(False)
        field("公开 DOI").fill(example)
        check()
        see("本篇收到更正通知")
        see("本篇收到撤稿通知")
        see("Retraction Watch")
        assert requests[-1] == origin+example
        checkpoint("live Crossref public example returned a correction and retraction")
