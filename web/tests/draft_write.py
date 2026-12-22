"""Controlled IndexedDB contention and a failed write in an empty test profile on loopback."""
from urllib.parse import urlparse
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

with scenario("draft-write") as app:
    assert urlparse(app.base).hostname in ("localhost","127.0.0.1","::1")
    ctx=app.browser.new_context(viewport={"width":360,"height":800},is_mobile=True,has_touch=True)
    app.page=p=app.newtab(ctx)
    app.goto("semester/accounting~2.11")
    app.wait_offline_ready()
    ctx.set_offline(True)
    app.hit("做随堂练习")
    choices=p.locator(".sw-options button")
    saved=p.locator(".sw-options button[aria-pressed=true]")
    draft=p.locator(".sw-options button[data-storing=true]")
    expect(choices).to_have_count(3)
    def guard():
        return p.evaluate("!window.dispatchEvent(new Event('beforeunload',{cancelable:true}))")

    p.evaluate("""async () => {
      const req=indexedDB.open('shiwen-1:'+ new URL('./',location.href).pathname)
      const db=await new Promise((y,n)=>{req.onsuccess=()=>y(req.result);req.onerror=n})
      const tx=db.transaction('state','readwrite')
      const store=tx.objectStore('state')
      const end=Date.now()+12000
      let running=true
      window.resumeSaves=()=>{running=false}
      const repeat=()=>{if(running&&Date.now()<end)store.get('test-read').onsuccess=repeat}
      repeat()
      tx.oncomplete=()=>db.close()
    }""")
    try:
        choices.nth(0).click()
        expect(saved).to_have_count(0)
        expect(draft).to_have_count(1)
        assert guard(), "pending write needs a departure warning"
        choices.nth(1).click()
        value=choices.nth(1).locator("span").last.inner_text()
        expect(draft).to_contain_text(value)
        expect(saved).to_have_count(0)
    finally:
        p.evaluate('window.resumeSaves()')
    expect(saved).to_contain_text(value)
    app.see("进度已存本机")
    assert not guard()
    p.reload()
    expect(saved).to_contain_text(value)
    checkpoint("the pending and committed states differ, last tap survives immediate reload")
    p.evaluate("""() => {
      const open=IDBDatabase.prototype.transaction
      window.restoreDb=()=>{IDBDatabase.prototype.transaction=open}
      IDBDatabase.prototype.transaction=function(stores,mode,...rest) {
        if(mode==='readwrite' && this.name.startsWith('shiwen-1:'))throw new DOMException('synthetic','QuotaExceededError')
        return open.call(this,stores,mode,...rest)
      }
    }""")
    try:
        app.hit("给我一个提示")
        app.see("尚未保存 · 请重试")
        expect(p.get_by_text("已用帮助",exact=True)).to_have_count(0)
        assert guard()
        app.shot("failed-write")
    finally:
        p.evaluate("window.restoreDb()")
    app.hit("重试保存")
    app.see("已用帮助")
    app.see("进度已存本机")
    assert not guard()
    p.reload()
    app.see("已用帮助")
    expect(saved).to_contain_text(value)
    app.hit("提交再看解析")
    p.wait_for_url("**/#/marked/*")
    checkpoint("a failed hint write cannot reveal an uncounted hint, retry and reopen keep the record")
