"""Offline language rehearsal and checked personal evidence, using only synthetic media."""
from pathlib import Path
import os
from time import monotonic
from playwright.sync_api import expect
from web_harness import scenario,checkpoint

movie=Path(os.environ.get("SHIWEN_MEDIA","work/clip-fixture"))/"morning.mp4"
assert movie.is_file(),"Prepare the synthetic clip with tools/test-video.ps1 first"
with scenario("practice-record") as app:
    ctx=app.study_context(viewport={"width":390,"height":844},has_touch=True,is_mobile=True,permissions=["microphone"])
    p=app.page=app.newtab(ctx)
    requests=[]
    p.on("request",lambda r:requests.append(r.url) if r.method not in ("GET","HEAD") else None)
    hit,field,goto,see=app.hit,app.field,app.goto,app.see

    def wait_video(prop, minimum):
        # Avoid eval-based waits with the release content security policy.
        video = p.locator("video").first
        until = monotonic() + 12
        while monotonic() < until:
            if video.evaluate("(el, prop) => el[prop]", prop) >= minimum:
                return
            p.wait_for_timeout(100)
        raise AssertionError(f"Expected video {prop} >= {minimum}")

    def saved():
        expect(p.locator(".project-heading")).to_contain_text("已存本机")
        assert p.evaluate("document.documentElement.scrollWidth<=innerWidth+1")

    def record(label,n,helped=False):
        hit(label)
        hit("我已获准，开始录音")
        if label!="重录这一段":
            see("结束录音")
            p.wait_for_timeout(1400)
            hit("结束录音")
        hit("保留这条录音")
        expect(p.get_by_role("dialog")).to_have_count(0)
        field("本次自评").fill("个人反馈 35942 第 "+str(n)+" 版")
        if helped:p.get_by_label("看过示范或得到提示",exact=True).check()
        hit("保存这次尝试")
        expect(field("本次自评")).to_have_value("")
        saved()
        see("已记录 "+str(n)+" 次")

    def archive(update,mode):
        label="确认更新同一份档案" if update else "确认记入个人档案"
        hit("重新核对档案记录" if update else "记录这两版到档案")
        dialog=p.get_by_role("dialog")
        expect(dialog).to_contain_text("核对本人练习")
        assert all(x not in dialog.inner_text() for x in confidential)
        expect(app.btn(label)).to_be_disabled()
        help=field("这两版的参与方式")
        expect(help).to_have_value("")
        if not update:expect(help.locator("option").filter(has_text="独立完成")).to_have_count(0)
        help.select_option(mode)
        expect(app.btn(label)).to_be_disabled()
        agree=p.get_by_label("两版都是我的录音，我有权保留这份练习摘要",exact=True)
        agree.check()
        if update:
            help.select_option("借助 AI")
            expect(agree).not_to_be_checked()
            help.select_option(mode)
            agree.check()
        else:
            hit("返回练习")
            hit("记录这两版到档案")
            expect(help).to_have_value("")
            help.select_option(mode)
            expect(agree).not_to_be_checked()
            agree.check()
        hit(label)
        see("这组练习已在档案中")
        expect(p.get_by_role("dialog")).to_have_count(0)
        saved()

    goto("films")
    app.wait_offline_ready()
    ctx.set_offline(True)
    confidential=["lesson-70443","The library opened early","陈同学","个人反馈 35942","内部讨论 76542","原速 · 同一句","练习-"]
    field("选择网课或作品文件").set_input_files({"name":"lesson-70443.mp4","mimeType":"video/mp4","buffer":movie.read_bytes()})
    see("本机转写")
    wait_video("readyState", 1)
    p.locator("video").first.evaluate("v=>v.muted=true")
    fixture="WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nThe library opened ear.\n\n"
    field("选择 SRT 或 VTT").set_input_files({"name":"private.vtt","mimeType":"text/vtt","buffer":fixture.encode()})
    hit("确认使用字幕")
    see("The library opened ear.")
    app.btn("校对").first.click()
    field("校对字幕").fill("The library opened early.")
    field("对照译文").fill("陈同学记录，图书馆提前开门。")
    hit("保存校对")
    see("The library opened early.")
    p.locator(".cue-phrase").first.click()
    wait_video("currentTime", 0.9)
    hit("录两版跟读")
    see("回到原声")
    project=p.url.split("#/")[-1]
    field("这次只想改进什么").fill("内部讨论 76542")
    record("录下这次尝试",1)
    record("录下这次尝试",2,True)
    field("片段长度").press("Home")
    hit("标记较晚录音这段有噪声")
    see("所选片段有干扰，不可评")
    archive(False,"有提示")
    checkpoint("Corrected cue and two recordings. Noise is unassessable. Verified aid, ownership, cancellation and recheck")

    hit("慢练 0.75×")
    hit("只练这 1 秒")
    record("重录这一段",3)
    see("含慢练或慢放")
    hit("回整段脱稿完成")
    expect(field("本次条件")).to_have_value("原速 · 同一句")
    record("脱稿录整段",4)
    see("第 1、4 版")
    see("按原速条件重录过整句")
    field("较早一次").select_option("2")
    hit("保留这组对照")
    saved()
    p.reload(wait_until="networkidle")
    expect(field("较早一次")).to_have_value("2")
    expect(field("较晚一次")).to_have_value("3")
    hit("回整段脱稿完成")
    expect(field("本次条件")).to_have_value("原速 · 同一句")
    expect(app.btn("原速 1×")).to_have_attribute("aria-pressed","true")
    field("较早一次").select_option("0")
    hit("保留这组对照")
    see("第 1、4 版")
    saved()
    p.reload(wait_until="networkidle")
    see("含干扰 1 版，局部重录 1 版")
    if not app.record:
        for width in [320,390,768,1280]:
            p.set_viewport_size({"width":width,"height":844})
            saved()
        p.set_viewport_size({"width":390,"height":844})
    hit("查看成长档案")
    see("原件已更新")
    expect(field("选入")).to_be_disabled()
    goto(project)
    archive(True,"独立完成")
    hit("查看成长档案")
    see("两版个人练习")
    expect(p.locator(".folio-leaf")).to_have_count(1)
    see("自评记录")
    checkpoint("Slow and whole retakes; selected versions recovered. Reconfirmed one archive item")

    field("选入").check()
    hit("预览公开版")
    dialog=p.get_by_role("dialog")
    expect(dialog).to_contain_text("仅自评")
    for x in confidential:expect(dialog).not_to_contain_text(x)
    expect(app.btn("导出公开版文字")).to_be_disabled()
    field("公开分工 1").select_option("对照两次练习")
    p.get_by_label("已核对本人分工与公开范围",exact=False).check()
    with p.expect_download() as download:hit("导出公开版文字")
    text=download.value.path().read_text("utf8")
    assert "仅自评" in text and "对照两次练习" in text and "速度未核验" in text
    assert all(x not in text for x in confidential)
    hit("关闭")
    hit("预览所选 1 条")
    p.get_by_label("简历节选",exact=False).uncheck()
    with p.expect_download() as backup:hit("下载个人档案")
    data=backup.value.path().read_text("utf8")
    assert "两版个人练习" in data and "本人自评" in data
    assert all(x not in data for x in confidential+['"ref"', '"media"'])
    goto("library")
    field("搜索疑问和资料").fill("练习 · 第 1 次")
    p.get_by_text("练习 · 第 1 次",exact=False).first.click()
    hit("管理")
    hit("设为仅本机，禁止发送给 AI")
    goto("portfolio")
    see("原件已移除、受限或状态改变")
    expect(field("选入")).to_be_disabled()
    goto(project)
    expect(app.btn("记录这两版到档案")).to_have_count(0)
    assert not requests
    checkpoint("Public and private files exclude movie, captions, names, source keys and written reviews. Restricting one take blocks selection, no network writes")
