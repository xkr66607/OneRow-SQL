"""Real offline Web speech recognition with synthetic PCM. See tools/test-video.ps1."""
import os
import tempfile
import wave
from pathlib import Path

from playwright.sync_api import expect
from idea_setup import ideas
from web_harness import scenario, checkpoint

fixtures = Path(os.environ.get("SHIWEN_MEDIA", "work/clip-fixture"))
with tempfile.TemporaryDirectory(prefix="idea-speech-", dir=fixtures) as work:
    source = Path(work) / "voice.wav"
    with wave.open(str(source), "wb") as stream:
        stream.setparams((1, 2, 16000, 0, "NONE", ""))
        stream.writeframes((fixtures / "discuss.pcm").read_bytes())
    with scenario("idea-voice", audio=source) as app:
        ctx = app.browser.new_context(
            viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True
        )
        app.page = p = app.newtab(ctx)
        net = []
        p.on("request", lambda r: net.append(r.url) if r.method not in ("GET", "HEAD") else None)
        hit, field, see = app.hit, app.field, app.see
        app.goto("settings")
        app.wait_offline_ready()
        hit("准备离线包")
        expect(p.get_by_text("当前版本的页面", exact=False)).to_be_visible(timeout=70000)
        ctx.set_offline(True)
        ctx.grant_permissions(["microphone"], origin=app.base.rstrip("/").split("/OneRow-SQL")[0])
        tab = ideas(app, "语音测试")
        field("候选方向").fill("自拟")
        hit("口述或手输想法")
        hit("说出想法 · 本机 20 秒")
        see("停止并识别")
        p.wait_for_timeout(8200)
        hit("停止并识别")
        draft = field("校对语音想法")
        expect(draft).to_be_visible(timeout=65000)
        assert "图书馆" in draft.input_value().replace(" ", "")
        expect(field("候选方向")).to_have_value("自拟")
        draft.fill("我想做图书馆提示。缩短排队。反例是临时封闭。比较两组等候。草稿勿存。")
        hit("采用这段口述")
        expect(field("候选方向")).to_have_value("自拟")
        field("第 5 句放入").select_option(label="暂不采用")
        for w in (320, 390, 768, 1280):
            p.set_viewport_size({"width": w, "height": 850})
            p.evaluate('document.documentElement.style.fontSize="20px"')
            assert p.evaluate("document.body.scrollWidth<=innerWidth"), w
        p.set_viewport_size({"width": 390, "height": 850})
        p.evaluate('document.documentElement.style.fontSize=""')
        p.locator(".ms-idea-capture").screenshot(path=app.out / "intake.png")
        hit("写入选中内容")
        expect(field("候选方向")).to_have_value("自拟 我想做图书馆提示。")
        expect(field("差异假设")).to_have_value("缩短排队。")
        expect(field("可能的反例")).to_have_value("反例是临时封闭。")
        expect(field("最小验证")).to_have_value("比较两组等候。")
        hit("口述或手输想法")
        field("待整理的想法").fill("更多草稿勿存。")
        tab("对照")
        tab("想法")
        hit("口述或手输想法")
        expect(field("待整理的想法")).to_have_value("")
        hit("丢弃口述草稿")
        p.reload(wait_until="networkidle")
        expect(field("差异假设")).to_have_value("缩短排队。")
        assert "草稿勿存" not in p.locator("body").inner_text()
        assert not net, net
        checkpoint("offline speech recognition, explicit correction and sentence routing, omitted content discarded, zero writes over network")
