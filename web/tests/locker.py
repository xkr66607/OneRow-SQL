from web_harness import scenario, checkpoint
from playwright.sync_api import expect
from uuid import uuid4
import json

with scenario("locker") as app:
    app.redact = True
    ctx = app.browser.new_context(
        viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True
    )
    app.page = p = app.newtab(ctx)
    hit, see, goto, field = app.hit, app.see, app.goto, app.field
    writes = []
    ctx.on(
        "request",
        lambda r: writes.append(r.url) if r.method not in ("GET", "HEAD") else None,
    )
    p.clock.install()
    goto("settings")
    app.wait_offline_ready()
    ctx.set_offline(True)
    hit("本机保密夹 · 独立口令")
    passphrase = str(uuid4())
    cue = "北塔站点" + uuid4().hex[:10]
    body = "稀有的花粉" + uuid4().hex[:10]
    field("独立口令").fill(passphrase)
    field("再输一次口令").fill(passphrase)
    p.locator(".safe-check").click()
    hit("创建并打开")
    hit("新建私密卡")
    field("问题或标题").fill(cue)
    field("保密正文").fill(body)
    see("已加密保存")
    hit("遮住原文自测")
    field("先凭记忆写下回答").fill("这次先核对数目")
    expect(p.locator(".safe-cards")).not_to_contain_text(body)
    hit("对照原文")
    see(body)
    p.clock.fast_forward(92000)
    see("保密夹已锁定")
    expect(p.locator("body")).not_to_contain_text(body)
    expect(p.locator(".safe-cards textarea")).to_have_count(0)
    disk = json.dumps(ctx.storage_state(indexed_db=True), ensure_ascii=False)
    assert all(v not in disk for v in [cue, body, passphrase, "这次先核对数目"])
    assert "shiwen-private-1:" in disk
    checkpoint(
        "private self test, idle timeout with simulated clock, no cue, password or text in clear browser storage"
    )

    def unlock(tab):
        tab.get_by_label("独立口令", exact=True).fill(passphrase)
        tab.get_by_role("button", name="解锁保密夹").click()
        tab.locator(".safe-item").filter(has_text=cue).click()

    field("独立口令").fill(passphrase + "1")
    hit("解锁保密夹")
    see("口令不匹配")
    unlock(p)
    expect(field("保密正文")).to_have_value(body)
    for w in [320, 390, 768, 1280]:
        p.set_viewport_size({"width": w, "height": 844})
        p.evaluate('document.documentElement.style.fontSize="20px"')
        assert p.evaluate("document.documentElement.scrollWidth") <= w, w
    p.set_viewport_size({"width": 390, "height": 844})
    p.evaluate('document.documentElement.style.fontSize=""')
    cdp = ctx.new_cdp_session(p)
    p.evaluate("""() => {
        window.testTransitions=[]
        window.addEventListener("blur",()=>window.testTransitions.push(["blur",document.visibilityState]))
        ;['freeze','visibilitychange','resume'].forEach(k=>document.addEventListener(k,()=>window.testTransitions.push([k,document.visibilityState])))
    }""")
    cdp.send("Emulation.setFocusEmulationEnabled", {"enabled": False})
    cover = ctx.new_page()
    cover.bring_to_front()
    # Older headless builds keep both tabs focused. Verify the handler
    # independently and label that case so it cannot count as a real tab switch.
    simulated = p.evaluate("document.hasFocus()")
    if simulated:
        p.evaluate("window.dispatchEvent(new Event('blur'))")
    expect(p.locator(".safe-cards textarea")).to_have_count(0)
    p.bring_to_front()
    cover.close()
    if simulated:
        p.evaluate("window.dispatchEvent(new Event('focus'))")
    cdp.send("Emulation.setFocusEmulationEnabled", {"enabled": True})
    print("Observed", p.evaluate("window.testTransitions"))
    see("保密夹已锁定")
    p.reload(wait_until="networkidle")
    unlock(p)
    cdp.send("Emulation.setFocusEmulationEnabled", {"enabled": True})
    t = app.newtab(ctx)
    t.goto(app.base + "#/locker", wait_until="networkidle")
    unlock(t)
    t.get_by_label("保密正文").fill(body + "已补访")
    expect(t.locator(".safe-top")).to_contain_text("已加密保存")
    field("保密正文").fill(body + "旧稿")
    see("未写入")
    hit("立即上锁")
    unlock(p)
    expect(field("保密正文")).to_have_value(body + "已补访")
    checkpoint(
        "wrong pass, offline reload, "
        + ("synthetic blur" if simulated else "real tab defocus")
        + " autolock, two-window write conflict, 4 widths"
    )
    goto("recall")
    field("找回原句").fill(cue)
    hit("查找")
    see("未找到")
    goto("locker")
    unlock(p)
    hit("删除本张")
    hit("确认删除本张")
    see("私密卡片 · 0")
    expect(p.locator(".safe-top")).to_contain_text("已加密保存")
    p.reload(wait_until="networkidle")
    field("独立口令").fill(passphrase)
    hit("解锁保密夹")
    see("私密卡片 · 0")
    assert not writes
    checkpoint("global retrieval excluded, deletion rechecked, no POST")
    ctx.close()
