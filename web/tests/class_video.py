"""Offline camera flow with Chromium's virtual camera only.

Set SW_CLASS_RECORD_SECONDS=2700 for a wall-clock 45 minute recording.
This test never grants a physical device access and cannot replace a phone trial.
"""
import json
import os
import re
import subprocess
import time
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

def check_media(app, part):
    """Use a temporary browser download of a virtual recording only."""
    app.hit("导出本段原始录像")
    app.see("导出未经处理的原片")
    with app.page.expect_download(timeout=90000) as ready:
        app.hit("已确认，导出原片")
    file = ready.value.path()
    assert file.stat().st_size == part["bytes"]
    base = ["ffprobe", "-v", "error", "-of", "json", "-show_entries", "stream=index,codec_type,codec_name"]
    info = subprocess.run([*base, str(file)], capture_output=True, check=True, timeout=60)
    tracks = json.loads(info.stdout)["streams"]
    assert sorted(t["codec_type"] for t in tracks) == ["audio", "video"], tracks
    edges = {str(t["index"]): [None, None] for t in tracks}
    rows = subprocess.run(
        ["ffprobe", "-v", "error", "-of", "csv=p=0", "-show_entries",
         "packet=stream_index,pts_time,duration_time", str(file)],
        capture_output=True, check=True, timeout=90,
    ).stdout.decode("ascii").splitlines()
    for row in rows:
        if not row:
            continue
        cols = row.split(",")
        if cols[0] not in edges or len(cols) < 3 or cols[1] == "N/A":
            continue
        ends = edges[cols[0]]
        pos = float(cols[1])
        ends[0] = pos if ends[0] is None else min(ends[0], pos)
        ends[1] = max(ends[1] or 0, pos + (0 if cols[2] == "N/A" else float(cols[2])))
    for track in tracks:
        start, end = edges[str(track["index"])]
        assert end and start is not None and end > start
        print("PACKETS", track["codec_name"], round(start, 3), round(end, 3), "s", flush=True)
        assert (end - start) * 1000 >= part["duration"] * 0.94 - 400
        if part["lastQuestion"] is not None:
            assert abs(end - part["lastQuestion"] / 1000) < 5
    checkpoint("exported bytes, real audio and video packet timestamps at both ends")


seconds = int(os.environ.get("SW_CLASS_RECORD_SECONDS", "10"))
probe = os.environ.get("SW_CLASS_MEDIA_PROBE") == "1"
assert 5 <= seconds <= 7000

with scenario("class-video") as app:
    ctx = app.study_context(
        viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True
    )
    app.page = p = app.newtab(ctx)
    hit, field, see, goto = app.hit, app.field, app.see, app.goto
    posts = []
    p.on("request", lambda r: posts.append(r.url) if r.method != "GET" else None)
    p.add_init_script("""
        window.requests = [];
        const realCapture = navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);
        navigator.mediaDevices.getUserMedia = async options => {
          window.requests.push([!!options.video, !!options.audio]);
          return realCapture(options);
        };
    """)
    goto("record")
    app.wait_offline_ready()
    ctx.set_offline(True)
    ctx.grant_permissions([])
    field("课程或主题").fill("高数 · 换元")
    hit("录视频")
    expect(app.btn("预览取景")).to_be_disabled()
    assert p.evaluate("requests") == []
    field("同时录音").check()
    field("我已确认课堂允许，且相关人员同意本次录像和录音").check()
    hit("预览取景")
    see("没有申请麦克风")
    assert p.evaluate("requests") == [[True, False]]
    checkpoint("camera denial never requests audio")
    ctx.grant_permissions(["camera", "microphone"])
    hit("预览取景")
    expect(app.btn("开始录像")).to_be_enabled()
    assert p.evaluate("requests") == [[True, False], [True, False], [False, True]]
    field("课件页").fill("6")
    app.shot("preview")
    hit("开始录像")
    see("正在录像")
    begin = time.monotonic()
    field("随手记").fill("为什么要换成 t")
    p.wait_for_timeout(1300)
    hit("这里没听懂")
    see("已保留画面和时间点")
    expect(p.locator(".cv-image")).to_have_count(1)
    app.shot("record")
    assert p.evaluate("document.documentElement.scrollWidth <= innerWidth + 1")
    checkpoint("camera + microphone, local frame and page mark")
    p.wait_for_timeout(900)
    hit("暂停录像")
    see("主动暂停")
    expect(p.locator("video")).to_have_count(0)
    left = time.monotonic() - begin
    p.wait_for_timeout(1000)
    hit("重新预览，准备继续")
    expect(app.btn("继续录像")).to_be_enabled()
    if not app.record:
        p.set_viewport_size({"width": 844, "height": 390})
    hit("继续录像")
    see("正在录像")
    start = time.monotonic()
    p.wait_for_timeout(1700)
    field("课件页").fill("7")
    hit("重点")
    see("第 7 页")
    field("随手记").fill("明天18:00交分组反思原稿")
    hit("作业")
    see("已保留画面和时间点")
    app.shot("resumed" if app.record else "landscape")
    assert p.evaluate("document.documentElement.scrollWidth <= innerWidth + 1")
    while time.monotonic() - start + left < seconds:
        p.wait_for_timeout(min(60000, (seconds - time.monotonic() + start - left) * 1000 + 400))
        see("正在录像")
        if seconds >= 60:
            print("ACTIVE", p.locator(".cv-live").inner_text(), flush=True)
    if seconds >= 60:
        hit("这里没听懂")
        p.wait_for_timeout(800)
    hit("结束录像")
    see("分段回看")
    assert not posts, posts
    if not app.record:
        p.set_viewport_size({"width": 390, "height": 844})
    app.shot("review")
    checkpoint(f"elapsed >= {seconds} s, pause, resume and offline stop")
    p.reload(wait_until="networkidle")
    see("本机录像")
    p.locator(".cv-shelf .cv-card").first.click()
    see("分段回看")
    assert p.locator(".cv-part").count() == 2
    expect(p.locator(".cv-index .cv-card").filter(has_text="作业")).to_have_count(1)
    parts = p.evaluate("""async () => {
      const db = await new Promise((ok, no) => {
        const req = indexedDB.open('shiwen-camera-v1:' + new URL('./', location.href).pathname, 1);
        req.onsuccess = () => ok(req.result);
        req.onerror = () => no(req.error);
      });
      try {
        const rows = await new Promise((ok, no) => {
          const req = db.transaction('sessions').objectStore('sessions').getAll();
          req.onsuccess = () => ok(req.result);
          req.onerror = () => no(req.error);
        });
        return rows[0].parts.map(({id, duration, bytes, audio, reason}) => ({
          duration, bytes, audio, reason,
          lastQuestion: rows[0].marks.filter(m=>m.part===id&&m.topic==='疑问').at(-1)?.at ?? null
        }));
      } finally {
        db.close();
      }
    }""")
    print("STORED", parts, flush=True)
    assert [s["reason"] for s in parts] == ["主动暂停", "结束"]
    assert all(s["audio"] and s["bytes"] > 0 for s in parts)
    assert sum(s["duration"] for s in parts) >= seconds * 950
    if probe:
        for index, page in enumerate([6,7]):
            p.locator(".cv-index .cv-card").filter(has_text=f"第 {page} 页").first.click()
            check_media(app, parts[index])
    if seconds >= 60:
        print("PARTS", p.locator(".cv-part").all_text_contents(), flush=True)
        p.locator(".cv-index .cv-card").filter(has_text="疑问").last.click()
        hit("从标记前 3 秒播放")
        for _ in range(360):
            pos = p.evaluate("""() => {
                const v=document.querySelector('video')
                return v && !v.seeking && v.readyState >= 2 && v.videoWidth ? v.currentTime : -1
            }""")
            if pos > seconds - 16:
                print("DECODED", round(pos, 3), "s at last question", flush=True)
                break
            p.wait_for_timeout(140)
        else:
            raise AssertionError("late mark could not be replayed")
        checkpoint("last question seeks to the final seconds of the class")
    p.locator(".cv-index .cv-card").filter(has_text="第 7 页").first.click()
    hit("回放选段")
    for _ in range(230):
        if p.evaluate("document.querySelector('video').currentTime>0.35"):
            break
        p.wait_for_timeout(90)
    else:
        raise AssertionError("playback failed to advance")
    assert p.evaluate("document.querySelector('video').videoWidth>0")
    hit("用回放当前帧")
    see("已更新关键帧")
    p.locator(".cv-details summary").filter(has_text="调整回看范围").click()
    field("此处回放静音").check()
    assert p.evaluate("document.querySelector('video').muted")
    field("录像起点").focus()
    p.keyboard.press("ArrowRight")
    app.drag(0.18, 0.20, 0.66, 0.70)
    hit("遮挡框内")
    expect(app.btn("取消选区")).to_have_count(0)
    app.drag(0.27, 0.30, 0.56, 0.61)
    hit("识别选区")
    see("选区对比度不足")
    hit("取消选区")
    app.drag(0.03, 0.04, 0.52, 0.17)
    field("板书原文").fill("先令 t = x²，再将 x dx 换成 dt / 2。")
    field("本段字幕").fill("这一步使用换元。")
    field("这一刻的疑问或笔记").fill("怎样确定这个微分？")
    hit("保存校对")
    see("已保存本处校对")
    p.reload(wait_until="networkidle")
    p.locator(".cv-shelf .cv-card").first.click()
    p.locator(".cv-index .cv-card").filter(has_text="第 7 页").first.click()
    expect(field("本段字幕")).to_have_value("这一步使用换元。")
    expect(app.btn("识别选区")).to_be_visible()
    hit("取消选区")
    hit("放弃修改")
    expect(app.btn("识别选区")).to_be_visible()
    expect(app.btn("用这一步提问和练习")).to_be_disabled()
    field("我已对照画面或声音，确认上述原文无误").check()
    hit("用这一步提问和练习")
    hit("仅本机保存并继续")
    expect(p.locator(".cv-review")).to_have_count(0)
    expect(p).to_have_url(re.compile(r"#/item/[^/]+$"))
    see("怎样确定这个微分？")
    checkpoint("recover after reload, seek, mute, redact, correct, protected notebook handoff")
    if seconds < 60:
        original = p.url
        hit("在原页标注与推导")
        hit("第2行")
        hit("推导")
        field("这步算式").fill("y=x")
        hit("确认这行文字")
        field("指着这里想问什么").fill("为什么定积分与面积不同？")
        see("已存本机")
        p.reload(wait_until="networkidle")
        expect(field("这步算式")).to_have_value("y=x")
        p.once("dialog", lambda d: d.accept())
        hit("另存并用本机提示")
        see("本人选取 · S1")
        question = p.url
        field("我试到哪一步").fill("两个部分都当正面积加起来了。")
        hit("只给一步提示")
        hit("手填条件做本机实验")
        see("请手动填写条件")
        expect(app.btn("核对后采用这些条件")).to_have_count(0)
        expect(field("函数 f(x)")).to_have_value("")
        field("函数 f(x)").fill("x")
        field("积分起点").fill("-1")
        field("切点横坐标").fill("0")
        for end, predicted, expected in [
            ("1", "正负抵消", "定积分 0 · 几何面积 1"),
            ("2", "多出一段正面积", "定积分 1.5 · 几何面积 2.5"),
        ]:
            field("积分终点").fill(end)
            field("预测这次的变化").fill(predicted)
            hit("计算并核对")
            see(expected)
            see("已存本机")
        see("只改了 积分终点")
        experiment = p.url
        hit("留一道明天练")
        see("提前打开会留下记录")
        see("已存本机")
        p.reload(wait_until="networkidle")
        see("第 2 / 2 轮")
        hit("回到原题")
        expect(field("我试到哪一步")).to_have_value("两个部分都当正面积加起来了。")
        hit("新问题")
        field("辅导问题").fill("我另开一轮，旧实验应回到原来的问题。")
        see("已存本机")
        p.goto(experiment, wait_until="networkidle")
        hit("回到原题")
        expect(field("我试到哪一步")).to_have_value("两个部分都当正面积加起来了。")
        hit("继续本机实验")
        see("第 2 / 2 轮")
        expect(app.btn("提前开题")).to_have_count(1)
        # Simulate the next local calendar day in this browser context only.
        p.clock.set_fixed_time(int(time.time() + 86400))
        goto()
        p.reload(wait_until="networkidle")
        see("实验换题 · 第 2 轮")
        p.get_by_role("button").filter(has_text="只换一个条件").first.click()
        hit("开始换题")
        see("2 → 3")
        expect(p.get_by_text("定积分 4 · 几何面积 5")).to_have_count(0)
        app.shot("lab-fresh")
        field("定积分").fill("8/2")
        see("已存本机")
        p.reload(wait_until="networkidle")
        hit("继续换题")
        expect(field("定积分")).to_have_value("8/2")
        field("几何面积").fill("5")
        field("这次怎么算的").fill("负半块要取绝对值。")
        hit("我没用帮助")
        hit("交卷并复算")
        see("两项数值都对 · 跨日首次打开 · 自报独立")
        see("参考 5")
        see("已存本机")
        app.shot("lab-proof")
        hit("回到实验")
        hit("回到原题")
        hit("回到原稿这一步")
        expect(field("这步算式")).to_have_value("y=x")
        field("这步算式").fill("y=2*x")
        hit("确认这行文字")
        see("已存本机")
        p.goto(question, wait_until="networkidle")
        see("原稿已变更或不可用")
        expect(app.btn("回到原稿这一步")).to_have_count(0)
        p.goto(experiment, wait_until="networkidle")
        see("原材料有变，暂停这次换题")
        expect(app.btn("回看换题")).to_have_count(0)
        expect(app.btn("回到原题")).to_have_count(0)
        p.clock.set_fixed_time(int(time.time()))
        p.goto(original, wait_until="networkidle")
        checkpoint("Private ink, two conditions, simulated next day, recovered fraction, independent result, changed source blocks return and recheck")
        linked = "从「换元」找讲义和练习"
        expect(app.btn(linked)).to_have_attribute("aria-expanded", "false")
        hit(linked)
        see("高等数学 4.2 · 换元积分法")
        see("高等数学 5.3 · 定积分的换元法和分部积分法")
        hit("不相关，收起")
        expect(app.btn("练 4.2")).to_have_count(0)
        hit(linked)
        hit("看 4.2 讲义")
        expect(p).to_have_url(re.compile(r"#/semester/calculus~4\.2$"))
        see("一眼看出分母里有平方和")
        p.go_back()
        hit(linked)
        hit("练 4.2")
        expect(p).to_have_url(re.compile(r"#/trial/calculus~4\.2$"))
        hit("独立试一次")
        see("通过 x=2sin t 求")
        expect(p.locator(".sw-exposition")).to_have_count(0)
        p.locator(".sw-response textarea").fill(
            "取 −π/2<t<π/2，cos t>0，dx=2cos t dt，分母为 2cos t。"
            "积分为 arcsin(x/2)+C，求导回到 1/√(4−x²)。"
        )
        hit("提交再看解析")
        see("核对依据 · 4.2")
        see("同时换微分和根式")
        for _ in range(4):
            p.go_back()
            if "#/item/" in p.url:
                break
        expect(app.btn(linked)).to_have_attribute("aria-expanded", "false")
        assert not posts, posts
        checkpoint("confirmed cue, dismiss, read syllabus, submit independently and return offline")
    hit("回到课堂画面")
    expect(app.btn("识别选区")).to_be_visible()
    expect(field("本段字幕")).to_have_value("这一步使用换元。")
    expect(p.locator(".cv-index [aria-current='true']")).to_contain_text("第 7 页")
    if seconds < 60:
        # Deleting the notebook entry first must release the now orphaned mark.
        hit("回到第 1 次提问与练习")
        hit("管理")
        hit("删除这条记录")
        hit("确认删除")
        expect(p).to_have_url(re.compile(r"#/library$"))
        p.goto(question, wait_until="networkidle")
        see("原稿已变更或不可用")
        expect(app.btn("回到原稿这一步")).to_have_count(0)
        goto("record")
        p.locator(".cv-shelf .cv-card").first.click()
        p.locator(".cv-index .cv-card").filter(has_text="第 7 页").first.click()
        hit("删除这处标记")
        hit("确认删除标记")
        see("这节课标了 2 处")
        expect(p.locator(".cv-index .cv-card").filter(has_text="作业")).to_have_count(1)
        p.locator(".cv-index .cv-card").filter(has_text="第 6 页").first.click()
        field("板书原文").fill("先令 t = x²。")
        field("我已对照画面或声音，确认上述原文无误").check()
        hit("用这一步提问和练习")
        hit("仅本机保存并继续")
        expect(p).to_have_url(re.compile(r"#/item/[^/]+$"))
        expect(app.btn("从「换元」找讲义和练习")).to_have_count(0)
        hit("回到课堂画面")
        expect(p.locator(".cv-index [aria-current='true']")).to_contain_text("第 6 页")
        checkpoint("delete a derived note first; remove only its former mark; retain second mark")
    p.locator(".cv-index .cv-card").filter(has_text="作业").first.click()
    hit("把作业加入日程")
    see("按录课当天推测日期")
    expect(field("截止时刻")).to_have_value("18:00")
    hit("确认加入日程")
    hit("查看作业日程")
    see("回到本机作业片段")
    agenda=p.url
    assert "分组反思原稿" not in p.locator("body").inner_text()
    hit("回到本机作业片段")
    expect(p.locator(".cv-index [aria-current='true']")).to_contain_text("作业")
    expect(app.btn("把作业加入日程")).to_have_count(0)
    checkpoint("homework to confirmed schedule without quote, one task and exact local mark on return")
    hit("删除这节录像")
    field("同时删除资料库中由录像生成的 1 条记录及其答卷").check()
    hit("确认删除录像")
    see("不录音，只记问题")
    expect(p.locator(".cv-shelf .cv-card")).to_have_count(0)
    counts = p.evaluate("""async () => {
      const db=await new Promise((ok,no)=>{
        const req=indexedDB.open('shiwen-camera-v1:' + new URL('./',location.href).pathname,1);
        req.onsuccess=()=>ok(req.result);req.onerror=()=>no(req.error);
      });
      return Promise.all(Array.from(db.objectStoreNames).map(name => new Promise(resolve=>{
        const req=db.transaction(name).objectStore(name).count();
        req.onsuccess=()=>resolve(req.result);
      })));
    }""")
    assert counts == [0, 0, 0], counts
    p.goto(agenda,wait_until="networkidle")
    hit("回到本机作业片段")
    see("本机已找不到这节录像")
    assert not posts, posts
    checkpoint("erase originals, thumbnails, notes and generated entry; no POST")
