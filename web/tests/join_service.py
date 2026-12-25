"""A pasted study URL is explicit, cancellable, and independent of a student's API key."""
import re
import secrets
from playwright.sync_api import expect
from web_harness import checkpoint, scenario


with scenario("join_service") as app:
    app.redact = True
    ctx = app.browser.new_context(viewport={"width": 320, "height": 700}, has_touch=True,
                                  is_mobile=True, reduced_motion="reduce", service_workers="block")
    app.page = p = app.newtab(ctx)
    hit, see, field = app.hit, app.see, app.field
    app.goto("today")
    see("今天，想学会什么？")
    p.locator(".sw1-more > summary").click()
    for height, width in [(700, 320), (750, 360), (790, 412), (820, 375), (770, 460), (960, 560)]:
        p.set_viewport_size({"width": width, "height": height})
        p.evaluate("document.fonts.ready")
        assert p.locator(".mobilebrand").evaluate("""header => {
            const visible = Array.from(header.querySelectorAll('button')).filter(x => x.clientWidth)
            const controls = visible.map(x => x.getBoundingClientRect())
            const inline = controls.every((r,i) => !i || r.left >= controls[i-1].right-1)
            const area = document.querySelector('.quick textarea')
            return innerWidth >= document.documentElement.scrollWidth-1 &&
               area && area.scrollHeight <= area.clientHeight+2 && inline &&
               visible.every(el => el.scrollWidth <= el.clientWidth+1 && el.clientHeight>=42)
        }"""), (width,height)
        assert p.locator('.mobilebrand [aria-label="搜索"]:visible, .sw1-search:visible').count() == 1
    checkpoint("Six narrow screens, one home search, inline touch targets and an unclipped quick note")
    p.set_viewport_size({"width": 360, "height": 800})
    app.goto("studio")
    hit("先不登录，去找课")
    expect(field("查找公共课程")).to_be_visible()
    app.goto("studio")
    address = field("共读服务地址")
    trust = p.get_by_role("checkbox", name=re.compile("我信任"))
    expect(trust).to_be_disabled()
    requests = []
    p.route("**/studio/v1", lambda route: requests.append(route))
    for invalid in ["https://example.org/?code=not-a-key", "http://example.org", "https://example.org/#/other"]:
        address.fill(invalid)
        see("地址里不能有")
        expect(trust).to_be_disabled()
    assert not requests
    checkpoint("Guest can find a course. Extra paths and parameters do not become trusted endpoints")
    root = app.base.rstrip("/")
    address.fill(root + "/#/studio")
    expect(p.get_by_text(root, exact=True).last).to_be_visible()
    field("个人账号").fill("field-trip")
    field("独立密码").fill(secrets.token_urlsafe(22))
    trust.check()
    hit("登录服务")
    expect(app.btn("取消等待")).to_be_visible()
    expect(address).to_be_disabled()
    expect(trust).to_be_disabled()
    expect(app.btn("注册")).to_be_disabled()
    assert len(requests) == 1 and requests[0].request.url==root + "/studio/v1"
    hit("取消等待")
    see("已停止等待")
    expect(field("独立密码")).to_have_value("")
    expect(trust).not_to_be_checked()
    expect(address).to_be_enabled()
    requests[0].abort()
    address.fill("https://teaching.example.org")
    field("独立密码").fill(secrets.token_urlsafe(22))
    trust.check()
    address.fill(root)
    expect(field("独立密码")).to_have_value("")
    expect(trust).not_to_be_checked()
    assert len(requests) == 1
    checkpoint("Controlled delay, explicit cancel, no late login, password and consent cleared on server change")
    ctx.close()
