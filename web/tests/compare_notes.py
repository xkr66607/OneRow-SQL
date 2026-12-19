"""Two offline attempts and per-lesson note comparison, using the public UI.
Optional SHIWEN_TEST_EMULATOR is for an isolated debug emulator.
Optional SHIWEN_PRIOR_PREVIEW points to a locally served prior build.
"""

import datetime as dt
import os
from urllib.parse import urlparse

from course_fixture import android
from playwright.sync_api import expect
from web_harness import checkpoint, scenario

password = "两个设备·Study42"
device = os.environ.get("SHIWEN_TEST_EMULATOR", "")
prior = os.environ.get("SHIWEN_PRIOR_PREVIEW", "")
shared = "先消元，再看常数项。"
web = "网页记录，左边变成 0。"
phone = "手机记录，右边是 3。"
web_second = "复查第二步"
other_second = "先做右边的变换"
now = dt.datetime.now().astimezone()

with scenario("compare_notes") as app:
    uploads = []
    main_url = app.base
    hit, field, goto, see = app.hit, app.field, app.goto, app.see

    def select(page, base=main_url):
        app.page = page
        app.base = base

    def start(first, second, choice, base=main_url):
        ctx = app.browser.new_context(
            viewport={"width": 390, "height": 844},
            has_touch=True,
            is_mobile=True,
            accept_downloads=True,
        )
        ctx.on(
            "request",
            lambda r: (
                uploads.append(r.method) if r.method not in ("GET", "HEAD") else None
            ),
        )
        page = app.newtab(ctx)
        select(page, base)
        page.clock.set_fixed_time(now)
        goto("learn/lin1")
        app.wait_offline_ready()
        ctx.set_offline(True)
        field("本节笔记").fill(shared + "\n\n" + first)
        see("笔记已存到本机")
        hit("直接练习")
        hit("开始独立练习")
        page.locator(".answer-options button").nth(choice).tap()
        field("我的判断依据").fill(first)
        hit("提交答案")
        see("答卷回顾")
        goto("learn/lin2")
        field("本节笔记").fill(second)
        see("笔记已存到本机")
        return page

    def modal():
        goto("course/linear")
        app.page.locator("button").filter(has_text="换设备接着学").first.click()
        see("带走本课")

    def export():
        modal()
        field("附上笔记、自写理由和异议说明").check()
        field("文件口令").fill(password)
        field("再输一次口令").fill(password)
        with app.page.expect_download() as file:
            hit("下载加密文件")
        return file.value.path().read_bytes()

    def preview(data):
        modal()
        hit("从文件接续")
        app.page.locator("dialog input[type=file]").set_input_files(
            {
                "name": "practice.swc",
                "mimeType": "application/octet-stream",
                "buffer": data,
            }
        )
        field("文件口令").fill(password)
        hit("解密并预览")
        see("对照两端笔记")
        return app.page.locator(".carry-note")

    def verify(page, first, other, second):
        select(page)
        goto("learn/lin1")
        page.reload(wait_until="networkidle")
        expect(field("本节笔记")).to_have_value(f"{shared}\n\n{first}\n\n{other}")
        assert field("本节笔记").evaluate("n=>n.scrollHeight<=n.clientHeight+1")
        goto("learn/lin2")
        expect(field("本节笔记")).to_have_value(second)
        goto("history")
        reports = page.locator(".recap .queueitem")
        expect(reports).to_have_count(2)
        for n in range(2):
            expect(reports.nth(n)).to_contain_text("方程组何时无解")
        page.clock.set_fixed_time(now + dt.timedelta(days=2))
        page.reload(wait_until="networkidle")
        goto("review")
        expect(
            page.locator(".course-review").get_by_text("隔日复测", exact=True)
        ).to_have_count(1)

    a = start(web, web_second, 0)
    first = export()
    if prior:
        assert urlparse(prior).hostname in ("localhost", "127.0.0.1")
        b = start(phone, other_second, 1, prior.rstrip("/") + "/")
        peer = export()
        b.context.close()
        select(a)
        preview(peer)
        see("将新增 0 节、1 条作答")
        see("本机缺少的段落")
        hit("取消")
        checkpoint(
            "prior build exported two lesson notes and one actual answer. Current preview opened them and cancellation wrote nothing"
        )

    if device:
        assert urlparse(main_url).hostname in ("localhost", "127.0.0.1")
        peer = android(first, device, compare=True)
        checkpoint(
            "Android decoded the encrypted course and made a separate attempt, confirmed only the first note in Compose, and returned the two real attempts"
        )
    else:
        b = start(phone, other_second, 1)
        rows = preview(first)
        rows.first.locator("input[type=checkbox]").check()
        see("准备追加 1 节")
        hit("确认合并")
        see("已合并")
        peer = export()

    select(a)
    rows = preview(peer)
    expect(rows).to_have_count(2)
    see("将新增 0 节、1 条作答，跳过 1")
    expect(rows.first.locator(".carry-extra p")).to_have_text(phone)
    expect(rows.first.get_by_text("本机笔记", exact=True)).to_be_visible()
    expect(rows.first.get_by_text("文件笔记", exact=True)).to_be_visible()
    choose = rows.first.locator("input[type=checkbox]")
    expect(choose).not_to_be_checked()
    choose.check()
    hit("取消")
    goto("learn/lin1")
    expect(field("本节笔记")).to_have_value(shared + "\n\n" + web)
    rows = preview(peer)
    rows.last.locator(".carry-heading").click()
    expect(rows.last).to_contain_text(other_second)
    expect(rows.last.locator("input")).not_to_be_checked()
    expect(choose).not_to_be_checked()
    for zoom in ("20px", ""):
        a.locator("html").evaluate("(e,v)=>e.style.fontSize=v", zoom)
        for width in [320, 390, 768, 1280]:
            a.set_viewport_size({"width": width, "height": 670 if zoom else 844})
            assert a.locator("dialog").evaluate("d=>d.scrollWidth<=d.clientWidth+1")
            expect(app.btn("确认合并")).to_be_in_viewport(ratio=1)
            assert app.btn("确认合并").evaluate("""b=>{
              const r=b.getBoundingClientRect()
              return b.contains(document.elementFromPoint(r.x+r.width/2,r.y+r.height/2))
            }""")
    a.set_viewport_size({"width": 390, "height": 844})
    rows.last.locator(".carry-heading").click()
    choose.check()
    see("准备追加 1 节")
    rows.first.evaluate("e=>e.scrollIntoView({block:'start'})")
    expect(choose).to_be_in_viewport(ratio=1)
    a.screenshot(path=app.out / "compare.png", animations="disabled")
    hit("确认合并")
    see("已合并")
    second = export()
    rows = preview(peer)
    see("将新增 0 节、0 条作答，跳过 2")
    expect(rows.first).to_contain_text("整段内容都已存在")
    expect(rows.first.locator("input")).to_have_count(0)
    hit("确认合并")
    see("已合并")
    verify(a, web, phone, web_second)
    if not device:
        select(b)
        for _ in range(2):
            preview(second)
            see("将新增 0 节、0 条作答，跳过 2")
            hit("确认合并")
            see("已合并")
        verify(b, phone, web, other_second)
        # A long incoming note must not be truncated, even if the file offers another answer.
        c = start("mW" * 885, "复查第二步", 1)
        large = export()
        c.context.close()
        select(a)
        rows = preview(large)
        expect(rows.first).to_contain_text("超过 1800")
        expect(rows.first.locator("input")).to_have_count(0)
        a.keyboard.press("Escape")
        expect(a.locator("dialog")).to_have_count(0)
        goto("learn/lin1")
        expect(field("本节笔记")).to_have_value(f"{shared}\n\n{web}\n\n{phone}")
        checkpoint("oversized note remains unmodified after closing the preview")
    assert not uploads, uploads
    checkpoint(
        "independent submissions kept, optional per-lesson append, repeated import skipped two existing rows, a single due lesson, no uploads"
    )
