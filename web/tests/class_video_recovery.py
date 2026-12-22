"""Camera interruptions, quota and OCR/ASR checks using only synthetic media.

Run tools/test-video.ps1 to create the Mandarin test sound beforehand.
"""
from pathlib import Path
import os
import re
import tempfile
from difflib import SequenceMatcher
import wave
from playwright.sync_api import expect
from web_harness import scenario, checkpoint


fixtures = Path(os.environ.get("SHIWEN_MEDIA", "work/clip-fixture"))
with tempfile.TemporaryDirectory(prefix="class-recording-", dir=fixtures) as work:
    sound = Path(work) / "speech.wav"
    with wave.open(str(sound), "wb") as stream:
        stream.setparams((1, 2, 16000, 0, "NONE", ""))
        stream.writeframes((fixtures / "discuss.pcm").read_bytes())
    with scenario("class-video-recovery", audio=sound) as app:
        ctx = app.browser.new_context(viewport={"width": 1240, "height": 900})
        ctx.grant_permissions(["camera", "microphone"])
        app.page = p = app.newtab(ctx)
        hit, field, see, goto = app.hit, app.field, app.see, app.goto
        posts = []
        p.on("request", lambda r: posts.append(r.url) if r.method != "GET" else None)
        p.add_init_script("""
        window.lowSpace = false;
        window.captureRequests = 0;
        const available = navigator.storage.estimate.bind(navigator.storage);
        navigator.storage.estimate = () => window.lowSpace
          ? Promise.resolve({quota: 18 * 1024 * 1024, usage: 6 * 1024 * 1024})
          : available();
        const realCapture = navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);
        navigator.mediaDevices.getUserMedia = async options => {
          window.captureRequests++;
          if (!options.video) return realCapture(options);
          const canvas = document.createElement('canvas');
          canvas.width=1280;canvas.height=720;
          const c=canvas.getContext('2d');
          let frame = 0;
          const render = () => {
            c.fillStyle = 'white';c.fillRect(0,0,1280,720);
            c.font = 'bold 72px sans-serif';c.fillStyle = 'black';
            c.fillText('植物生理学',70,150);
            c.fillText('气孔关闭',70,330);
            c.fillText('水分散失减慢',70,520);
            c.fillRect(90+frame%100,650,40,10);frame++;
          };
          render();
          window.framesSource = setInterval(render,70);
          const stream = canvas.captureStream(12);
          window.fakeCamera = stream.getVideoTracks()[0];
          return stream;
        };
        """)
        goto("settings")
        app.wait_offline_ready()
        hit("准备离线包")
        expect(p.get_by_text("当前版本的页面", exact=False)).to_be_visible(timeout=90000)
        ctx.set_offline(True)
        goto("record")
        field("课程或主题").fill("植物实验原理")
        hit("录视频")
        field("我已确认课堂允许，且相关人员同意本次无声录像").check()
        p.evaluate("window.lowSpace = true")
        hit("预览取景")
        see("剩余空间不足")
        assert p.evaluate("window.captureRequests") == 0
        p.evaluate("window.lowSpace = false")
        hit("预览取景")
        hit("开始录像")
        p.wait_for_timeout(1500)
        hit("重点")
        see("已保留画面和时间点")
        p.evaluate("window.lowSpace = true")
        see("可用空间不足")
        see("重新预览，准备继续")
        assert p.evaluate("window.fakeCamera.readyState") == "ended"
        p.evaluate("clearInterval(window.framesSource)")
        checkpoint("quota estimate simulated before and during recording; stops capture")
        p.reload(wait_until="networkidle")
        p.locator(".cv-shelf .cv-card").first.click()
        see("上次录制未完成")
        hit("接着录")
        field("同时录音").check()
        field("我已确认课堂允许，且相关人员同意本次录像和录音").check()
        hit("重新预览，准备继续")
        hit("继续录像")
        p.wait_for_timeout(4200)
        hit("这里没听懂")
        p.wait_for_timeout(5000)
        p.evaluate("window.fakeCamera.dispatchEvent(new Event('ended'))")
        see("相机中断")
        see("重新预览，准备继续")
        assert p.evaluate("window.fakeCamera.readyState") == "ended"
        hit("结束并回看")
        see("这节课标了 2 处")
        hit("本机识别板书")
        expect(p.locator(".cv-draft").first).to_contain_text("板书候选", timeout=90000)
        hit("放入校对框")
        # A Tesseract result is a draft. Record partial errors and correct them
        # against the known test board before allowing a handoff to the tutor.
        board = "植物生理学\n气孔关闭\n水分散失减慢"
        guess = field("板书原文").input_value()
        exact = sum(line in guess for line in board.splitlines())
        print("OCR exact lines", exact, "of 3", flush=True)
        assert exact >= 1 and SequenceMatcher(None, guess, board).ratio() > 0.5, guess
        expect(app.btn("用这一步提问和练习")).to_be_disabled()
        field("板书原文").fill(board)
        expect(field("板书原文")).to_have_value(board)
        hit("本机转写选段")
        expect(p.locator(".cv-draft").first).to_contain_text("字幕候选", timeout=90000)
        hit("放入校对框")
        assert len(field("本段字幕").input_value().strip()) > 0
        app.shot("offline-candidates")
        checkpoint("camera ended event, offline board OCR and local audio transcription")
        field("我已对照画面或声音，确认上述原文无误").check()
        hit("用这一步提问和练习")
        field("已获许可，只将这些文字另存为可联网提问的普通资料").check()
        expect(p.locator("dialog img")).to_have_count(0)
        hit("只存文字并继续")
        expect(p.locator(".cv-review")).to_have_count(0)
        expect(p).to_have_url(re.compile(r"#/item/[^/]+$"))
        assert not posts, posts
        goto("record")
        p.reload(wait_until="networkidle")
        hit("录视频")
        field("我已确认课堂允许，且相关人员同意本次无声录像").check()
        hit("预览取景")
        hit("开始录像")
        p.wait_for_timeout(1850)
        hit("重点")
        see("已保留画面和时间点")
        p.evaluate("""() => {
           Object.defineProperty(document, 'hidden', {configurable:true,value:true});
           document.dispatchEvent(new Event('visibilitychange'));
        }""")
        see("已切到后台")
        assert p.evaluate("window.fakeCamera.readyState") == "ended"
        p.reload(wait_until="networkidle")
        expect(p.locator(".cv-shelf .cv-card")).to_have_count(2)
        hit("清空录像")
        field("同时删除资料库中由录像生成的 1 条记录及其答卷").check()
        # Another tab changes its board note after the first tab opened the dialog.
        other = app.newtab(ctx)
        other.goto(p.url, wait_until="networkidle")
        other.locator(".cv-shelf .cv-card").first.click()
        other.locator(".cv-index .cv-card").filter(has_text="重点").first.click()
        other.get_by_label("这一刻的疑问或笔记").fill("另一个窗口保留的说明")
        other.get_by_role("button", name="保存校对", exact=True).click()
        expect(other.get_by_text("已保存本处校对")).to_be_visible()
        other.close()
        hit("确认清空录像")
        see("另一窗口修改了录像")
        p.reload(wait_until="networkidle")
        expect(p.locator(".cv-shelf .cv-card")).to_have_count(2)
        hit("清空录像")
        field("同时删除资料库中由录像生成的 1 条记录及其答卷").check()
        checkpoint("stale delete-all preserves the newer recording and its notebook")
        hit("确认清空录像")
        expect(p.locator(".cv-shelf .cv-card")).to_have_count(0)
        assert not posts, posts
        checkpoint("text-only consent, simulated background stop, offline recovery and erase all")
        p.add_init_script("Object.defineProperty(window,'MediaRecorder',{value:undefined});")
        p.reload(wait_until="networkidle")
        hit("录视频")
        see("不支持直录")
        hit("返回录音、拍板书或只记文字")
        hit("只记标记")
        see("只计时，不录音")
        checkpoint("unsupported recorder leaves text timing available")
