"""Two independent attempts and two edits from one cloze card must yield one review."""
import re
import sys

from playwright.sync_api import expect

from studio_service import StudioUser, studio
from web_harness import checkpoint, scenario


resolver = ""
if "--pair" in sys.argv:
    pos = sys.argv.index("--pair")
    serial, resolver = sys.argv[pos+1:pos+3]
    del sys.argv[pos:pos+3]
    assert resolver in ("web","android")

SOURCE = "地理课野外观测，北坡量筒记录到雨量 127 毫米。"
DESK_NOTE = "书桌记录要先看量筒的最小刻度"
PHONE_NOTE = "手机补记要对照北坡而不是南坡"


def library_request(response, action):
    return (
        response.url.endswith("/studio/v1")
        and response.request.method == "POST"
        and response.request.post_data_json["action"] == "library" + action
        and response.status == 200
    )


def saved(page):
    # Read only the one synthetic card in this fresh, single-account browser profile.
    # A retry or duplicate sync must not invent another attempt identifier.
    return page.evaluate("""async source => {
      const prefix = 'shiwen-1:' + new URL('./',location.href).pathname + ':account-'
      const accounts = (await indexedDB.databases()).filter(x => x.name?.startsWith(prefix))
      if (accounts.length !== 1) throw Error('Expected a single disposable account')
      const read = req => new Promise((ok,no) => {
        req.onsuccess = () => ok(req.result)
        req.onerror = () => no(req.error)
      })
      const db = await read(indexedDB.open(accounts[0].name))
      try {
        const data = await read(db.transaction('state').objectStore('state').get('data'))
        return data.entries.filter(e => e.text === source).map(e => ({
          note: e.note,
          attempts: e.attempts.map(a => [a.id, a.response, a.help]),
        }))
      } finally { db.close() }
    }""", SOURCE)


with scenario("review-reconnect") as app, studio(app.base) as (endpoint, code):
    app.redact = True
    user = StudioUser(app, endpoint, code)
    hit, see, field = app.hit, app.see, app.field

    def panel(page):
        app.page = page
        if not page.url.endswith("#/studio"):
            app.goto("studio")
        toggle = page.locator(".sync-toggle")
        expect(toggle).to_be_visible()
        if toggle.get_attribute("aria-expanded") == "false":
            toggle.click()

    def synced(page):
        expect(page.locator(".sync-state")).to_contain_text(
            re.compile("^已同步"), timeout=22000
        )

    def join(page, phrase=None):
        panel(page)
        if phrase is None:
            hit("生成学习恢复码")
            phrase = page.locator(".sync-phrase").inner_text()
            field("输入已另存的学习恢复码").fill(phrase)
        else:
            field("学习恢复码").fill(phrase)
        page.locator(".sync-consent input").check()
        hit("解锁并开启自动同步")
        synced(page)
        return phrase

    def offline_answer(page, reply, note, *, hint):
        app.page = page
        hit("先自己试试")
        field("我的答案").fill(reply)
        if hint:
            hit("提示一步")
            see("本机提示")
        hit("提交作答")
        see("与原词不同")
        hit("回到疑问")
        field("我的笔记").fill(note)
        hit("保存笔记")
        see("笔记已保存")
        rows = saved(page)
        assert len(rows) == 1 and rows[0]["note"] == note
        assert len(rows[0]["attempts"]) == 1
        identity, answer, help_used = rows[0]["attempts"][0]
        assert (answer, help_used) == (reply, "hint" if hint else "none")
        return identity

    def disconnect(page):
        panel(page)
        page.context.set_offline(True)
        hit("立即核对")
        expect(page.locator(".sync-state")).to_contain_text("已离线")

    def compare():
        see("同一张挖空卡")
        see("提交内容　117")
        see("提交内容　172")
        see("未用提示")
        see("用过提示")

    def inspect(page):
        app.page = page
        rows = saved(page)
        attempts = [tuple(a) for row in rows for a in row["attempts"]]
        assert len(attempts) == 2 and set(attempts) == expected
        assert all(any(note in r["note"] for r in rows) for note in (DESK_NOTE, PHONE_NOTE))
        app.goto("review")
        later = page.get_by_role("button", name=re.compile(r"^之后再练\s*\d+$"))
        later.click()
        reviews = page.locator(".reviewrow")
        expect(reviews.first).to_be_visible()
        return reviews.count()

    desk = user.client("replicate-test" if resolver else "rainnotes", "林同学", "书桌", width=1280)
    phrase = join(desk)
    app.goto("capture")
    hit("挖空")
    field("材料原文").fill(SOURCE)
    field("想遮住的原词").fill("127")
    field("课程或主题").fill("地理观测")
    with desk.expect_response(lambda r: library_request(r, "Commit"), timeout=22000):
        hit("保存并继续学习")
        see("疑问详情")
    route = desk.url.split("#/")[-1]
    if resolver:
        from review_pair import peer
        desk.context.set_offline(True)
        first = offline_answer(desk, "117", DESK_NOTE, hint=False)
        panel(desk)
        with peer(serial, endpoint, user.phrase, phrase, route.split("/")[-1], resolver) as second:
            expected = {(first, "117", "none"), (second, "172", "hint")}
            assert first != second
            checkpoint("independent web and native answers, one with a hint, one without")
            if resolver == "web":
                desk.context.set_offline(False)
                conflict = desk.get_by_role("button", name=re.compile("^核对版本"))
                expect(conflict).to_have_count(1, timeout=22000)
                conflict.click()
                see(DESK_NOTE)
                see(PHONE_NOTE)
                compare()
                with desk.expect_response(lambda r: library_request(r, "Commit"), timeout=22000):
                    hit("两份都留")
            else:
                with desk.expect_response(lambda r: library_request(r, "Commit"), timeout=22000):
                    desk.context.set_offline(False)
            synced(desk)
        checkpoint("emulator kept both answers and one review through two unlocks, resolver "+resolver)
        for run in range(2):
            disconnect(desk)
            with desk.expect_response(lambda r: library_request(r, "Head"), timeout=22000):
                desk.context.set_offline(False)
            synced(desk)
            assert len(saved(desk)) == 1
            assert inspect(desk) == 1
            assert all(len(values)==2 for values in (saved(desk)[0]["attempts"],expected))
        checkpoint("browser reconnected twice without dropping either submission or duplicating reminders")
    else:
        phone = user.client("rainnotes", "林同学", "手机", False)
        join(phone, phrase)
        app.goto(route)
        see("疑问详情")
        for tab in (desk, phone):
            assert len(saved(tab)) == 1
            tab.context.set_offline(True)

        first = offline_answer(desk, "117", DESK_NOTE, hint=False)
        second = offline_answer(phone, "172", PHONE_NOTE, hint=True)
        assert first != second
        expected = {(first, "117", "none"), (second, "172", "hint")}
        checkpoint("both devices saved an offline attempt with distinct help and note")

        panel(desk)
        with desk.expect_response(lambda r: library_request(r, "Commit"), timeout=22000):
            desk.context.set_offline(False)
        synced(desk)
        panel(phone)
        phone.context.set_offline(False)
        conflict = phone.get_by_role("button", name=re.compile("^核对版本"))
        expect(conflict).to_have_count(1, timeout=22000)
        conflict.click()
        see(DESK_NOTE)
        see(PHONE_NOTE)
        compare()
        with phone.expect_response(lambda r: library_request(r, "Commit"), timeout=22000):
            hit("两份都留")
        synced(phone)
        published = phone.locator(".sync-state small").inner_text().split(" · ")[0]
        panel(desk)
        hit("立即核对")
        expect(desk.locator(".sync-state small")).to_contain_text(
            published + " · ", timeout=22000
        )
        synced(desk)
        first_counts = [inspect(tab) for tab in (desk, phone)]
        checkpoint("first reconciliation kept both edits and both original answers")
        for tab in (desk, phone):
            disconnect(tab)
        for tab in (desk, phone):
            with tab.expect_response(lambda r: library_request(r, "Head"), timeout=22000):
                tab.context.set_offline(False)
            synced(tab)
            expect(tab.locator(".sync-state small")).to_contain_text(published + " · ")
            expect(tab.get_by_role("button", name=re.compile("^核对版本"))).to_have_count(0)
        second_counts = [inspect(tab) for tab in (desk, phone)]
        checkpoint("second reconnect retained both attempt IDs without another conflict")
        assert first_counts == second_counts == [1, 1], (
            "Expected one upcoming review per device after each connection. "
            f"Observed desk/phone first={first_counts}, second={second_counts}."
        )
        checkpoint("one upcoming review per device on both connections")
