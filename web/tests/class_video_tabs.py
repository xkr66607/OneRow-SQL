"""Two offline tabs, synthetic camera tracks and delayed microphone permission."""
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

with scenario("class-permission") as app:
    ctx = app.browser.new_context(viewport={"width": 375, "height": 760}, has_touch=True)
    ctx.grant_permissions(["camera", "microphone"])
    app.page = p = app.newtab(ctx)
    field, hit, see = app.field, app.hit, app.see
    posts = []
    ctx.on("request", lambda r: posts.append(r.url) if r.method != "GET" else None)
    ctx.add_init_script("""
      window.testTracks = [];
      window.captureLog = [];
      const acquire = navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);
      navigator.mediaDevices.getUserMedia = async opts => {
        window.captureLog.push(opts.video ? 'camera' : 'audio');
        if(opts.audio && window.deny) throw new DOMException('Denied','NotAllowedError');
        if(opts.audio && window.hold) await new Promise(r => window.resolveMic = r);
        const stream=await acquire(opts);
        window.testTracks.push(...stream.getTracks());
        return stream;
      }
    """)
    app.goto("record")
    app.wait_offline_ready()
    ctx.set_offline(True)
    field("课程或主题").fill("并行窗口测试")
    hit("录视频")
    field("同时录音").check()
    field("我已确认课堂允许，且相关人员同意本次录像和录音").check()
    p.evaluate("window.deny=true")
    hit("预览取景")
    see("麦克风不可用")
    assert p.evaluate("testTracks.length===1 && testTracks.every(t=>t.readyState==='ended')")
    p.evaluate("()=>{window.deny=false;window.hold=true}")
    hit("预览取景")
    p.wait_for_function("()=>!!window.resolveMic")
    hit("取消预览")
    p.evaluate("resolveMic()")
    p.wait_for_function("()=>testTracks.length===3 && testTracks.every(t=>t.readyState==='ended')")
    assert p.evaluate("captureLog") == ["camera", "audio"] * 2
    expect(app.btn("开始录像")).to_have_count(0)
    checkpoint("denied microphone and cancelled prompt close both camera and late microphone")
    field("同时录音").uncheck()
    expect(app.btn("预览取景")).to_be_disabled()
    field("我已确认课堂允许，且相关人员同意本次无声录像").check()
    hit("预览取景")
    hit("开始录像")
    p.wait_for_timeout(1400)
    hit("这里没听懂")
    see("已保留画面和时间点")
    p.evaluate("testTracks.at(-1).dispatchEvent(new Event('mute'))")
    see("相机中断")
    see("重新预览，准备继续")
    assert p.evaluate("testTracks.every(t=>t.readyState==='ended')")
    other = app.newtab(ctx)
    other.goto(p.url, wait_until="networkidle")
    other.locator(".cv-shelf .cv-card").first.click()
    other.get_by_label("这一刻的疑问或笔记", exact=True).fill("已保留的校对")
    other.get_by_role("button", name="保存校对", exact=True).click()
    expect(other.get_by_text("已保存本处校对")).to_be_visible()
    before = p.evaluate("captureLog.length")
    hit("重新预览，准备继续")
    see("录像已在其他窗口更新")
    assert p.evaluate("captureLog.length") == before
    checkpoint("camera interruption, saved partial clip, stale resume rejected before camera request")
    p.reload(wait_until="networkidle")
    p.locator(".cv-shelf .cv-card").first.click()
    expect(field("这一刻的疑问或笔记")).to_have_value("已保留的校对")
    hit("接着录")
    field("我已确认课堂允许，且相关人员同意本次无声录像").check()
    hit("重新预览，准备继续")
    expect(app.btn("继续录像")).to_be_enabled()
    other.get_by_label("这一刻的疑问或笔记", exact=True).fill("不应覆盖录制")
    other.get_by_role("button", name="保存校对", exact=True).click()
    expect(other.get_by_text("已有其他窗口正在录制。")).to_be_visible()
    hit("继续录像")
    p.wait_for_timeout(1500)
    hit("重点")
    see("已保留画面和时间点")
    hit("结束录像")
    see("这节课标了 2 处")
    other.get_by_role("button", name="保存校对", exact=True).click()
    expect(other.get_by_text("另一窗口修改了录像，请重新打开。")).to_be_visible()
    other.close()
    expect(p.locator(".cv-part")).to_have_count(2)
    p.locator(".cv-index .cv-card").filter(has_text="疑问").first.click()
    expect(field("这一刻的疑问或笔记")).to_have_value("已保留的校对")
    hit("删除这节录像")
    hit("确认删除录像")
    see("不录音，只记问题")
    assert not posts, posts
    checkpoint("other tab cannot interrupt a recorder or overwrite its newer marks")
