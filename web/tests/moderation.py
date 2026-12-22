"""Three fresh browser accounts and two local reviewers, all using synthetic data."""
import os
from pathlib import Path
import re
import subprocess
import tempfile
from urllib.parse import urlsplit

from playwright.sync_api import expect
from studio_service import StudioUser
from web_harness import scenario, checkpoint

node = r"""
import { createStudio } from './server/studio/rpc.mjs'
import { issueEnrollment, database } from './server/studio/records.mjs'
import { reviewDesk } from './server/studio/moderation.mjs'
import { randomBytes } from 'node:crypto'
import { createInterface } from 'node:readline'
import assert from 'node:assert/strict'
const key = randomBytes(32)
const location = process.env.TEST_DB
const srv = createStudio({location, key, webOrigin:process.env.TEST_ORIGIN})
const admin = database(location, key)
const passes = Array.from({length:3}, () => issueEnrollment(admin).code)
srv.listen(0,'127.0.0.1',()=>console.log([srv.address().port, ...passes].join(' ')))
const input = createInterface({input: process.stdin})
input.on('line', line => {
  const first = line === 'initial'
  assert.ok(first || line === 'final')
  const desk = reviewDesk(admin, first ? 'campus-alpha' : 'campus-bravo')
  const report = desk.queue().find(v => v.kind === 'note')
  assert.equal(desk.inspect(report.id).quote, '节选乙')
  const verdict = desk.decide(report.id, first ? 'restricted' : 'restored')
  if (!first) {
    assert.equal(desk.access(report.id).filter(v => v.action === 'inspect').length, 2)
    assert.throws(() => desk.inspect(report.id))
  }
  console.log(verdict.status)
})
input.on('close',()=>{admin.close();srv.close();srv.closeAllConnections()})
"""

root = Path(__file__).resolve().parents[2]
with scenario("moderation") as app, tempfile.TemporaryDirectory(dir=app.out) as scratch:
    app.redact = True
    u = urlsplit(app.base)
    assert u.hostname in {"127.0.0.1", "localhost"} and u.scheme == "http"
    assert Path(scratch).resolve().parent == app.out.resolve()
    with subprocess.Popen(
        ["node", "--input-type=module", "-e", node], cwd=root, stdin=subprocess.PIPE,
        stdout=subprocess.PIPE, text=True,
        env={**os.environ, "TEST_DB": str(Path(scratch)/"study.sqlite"),
             "TEST_ORIGIN": u.scheme + "://" + u.netloc},
    ) as srv:
        try:
            port, one, two, three = srv.stdout.readline().strip().split()
            url = "http://127.0.0.1:" + str(int(port))
            hit, field, see = app.hit, app.field, app.see
            host = StudioUser(app,url,one).client("wetland01","林溪","电脑",width=1280)
            author = StudioUser(app,url,two).client("wetland02","竹风","手机")
            reader = StudioUser(app,url,three).client("wetland03","芦花","平板",width=360)
            app.page = host
            title = "新河口访谈的引用边界"
            original = "请比较访谈节选甲和河口湿地简报的年份。"
            peer = "访谈节选乙暂未获得刊载许可。"
            hit("发起共读或分享")
            field("邀请标题").fill(title)
            field("来源与版本").fill("课堂练习第九版")
            field("共读正文").fill(original+"\n第二段不受影响。")
            host.get_by_role("checkbox", name=re.compile("我有权分享")).check()
            hit("创建共读室")
            see(original)
            hit("成员与邀请")
            for index, person in enumerate((author,reader)):
                app.page = host
                field("新成员权限").select_option("edit" if person == author else "read")
                hit("生成短时邀请码")
                invite = host.locator(".studio-code").inner_text()
                app.page = person
                field("共读邀请码").fill(invite)
                hit("先看邀请范围")
                hit("核对无误，申请加入")
                see("等待对方核对")
                app.page = host
                hit("刷新房间")
                hit("确认加入")
                expect(app.btn("移出成员")).to_have_count(index+1)
                app.page = person
                hit("刷新列表")
                person.locator(".studio-entry").filter(has_text=title).click()
                see(original)
            app.page = author
            field("我的批注").fill(peer)
            author.get_by_role("checkbox", name=re.compile("同意署名并入")).check()
            hit("提交批注")
            see(peer)
            app.page = host
            hit("刷新房间")
            hit("禁言")
            see("解除禁言")
            expect(app.btn("移交项目")).to_have_count(0)
            app.page = author
            hit("刷新房间")
            see("你在本组已被禁言")
            expect(app.btn("提交批注")).to_have_count(0)
            app.page = host
            hit("解除禁言")
            expect(app.btn("禁言")).to_be_visible()
            hit("对读")
            see(peer)
            hit("署名并入")
            see("已并入")
            app.page = reader
            hit("刷新房间")
            see(peer)
            hit("成员与邀请")
            row = reader.locator(".studio-item").filter(has_text="竹风")
            row.get_by_role("button", name="屏蔽批注", exact=True).click()
            see("取消屏蔽")
            hit("共同稿")
            expect(reader.get_by_text(peer, exact=False)).to_have_count(0)
            hit("成员与邀请")
            hit("取消屏蔽")
            expect(app.btn("取消屏蔽")).to_have_count(0)
            hit("对读")
            see(peer)
            checkpoint("owner mute, release and transfer boundary, private reader block and restore")
            sent = []

            def log_request(request):
                if request.url == url + "/studio/v1" and request.method == "POST":
                    body = request.post_data_json
                    if body["action"] == "report":
                        sent.append(body)

            reader.on("request", log_request)
            hit("举报批注")
            expect(field("证据预览")).to_have_value(peer)
            field("举报原因").select_option("leak")
            field("证据预览").fill("拼接甲乙")
            expect(app.btn("确认提交举报")).to_be_disabled()
            hit("取消")
            assert not sent
            hit("举报批注")
            field("举报原因").select_option("leak")
            excerpt = field("选择举报片段")
            excerpt.click()
            for key in ("Home", "ArrowRight", "ArrowRight", "Shift+ArrowRight",
                        "Shift+ArrowRight", "Shift+ArrowRight"):
                excerpt.press(key)
            assert excerpt.evaluate("(e) => [e.selectionStart, e.selectionEnd]") == [2,5]
            expect(field("证据预览")).to_have_value("节选乙")
            assert reader.evaluate("document.documentElement.scrollWidth<=innerWidth")
            hit("确认提交举报")
            reader.locator(".room-cases summary").click()
            see("我提交的举报")
            see("暂停传播")
            assert len(sent)==1 and sent[0]["quote"]=="节选乙"
            assert set(sent[0])=={"action","room","rev","kind","id","row","reason","quote"}
            for person in [host, author]:
                app.page = person
                hit("刷新房间")
                expect(person.get_by_text(peer, exact=False)).to_have_count(0)
                if person==host:
                    expect(person.locator(".room-cases")).to_have_count(0)
                    hit("共同稿")
                    expect(person.get_by_text(peer, exact=False)).to_have_count(0)
            author.locator(".room-cases summary").click()
            see("涉及我发布的内容")
            expect(author.locator(".room-cases")).not_to_contain_text("芦花")
            expect(app.btn("提出申诉")).to_have_count(0)
            checkpoint("only selected quote reached the review desk, reporter label absent, merged text held")
            srv.stdin.write("initial\n")
            srv.stdin.flush()
            assert srv.stdout.readline().strip()=="upheld"
            hit("刷新房间")
            see("已认定违规")
            hit("提出申诉")
            see("申诉复核中")
            srv.stdin.write("final\n")
            srv.stdin.flush()
            assert srv.stdout.readline().strip()=="closed"
            hit("刷新房间")
            see("已结案")
            see("恢复展示")
            see(peer)
            expect(app.btn("提出申诉")).to_have_count(0)
            app.page = reader
            hit("刷新房间")
            see("恢复展示")
            see(peer)
            checkpoint("independent local review and appeal, restricted excerpt erased, note restored")
            hit("举报原段")
            field("举报原因").select_option("copyright")
            field("证据预览").fill("节选甲")
            hit("确认提交举报")
            see("本段已暂停展示")
            expect(reader.get_by_text(original, exact=False)).to_have_count(0)
            expect(reader.get_by_text(peer, exact=False)).to_have_count(0)
            see("第二段不受影响")
            assert len(sent) == 2 and sent[1]["kind"]=="line" and "id" not in sent[1]
            checkpoint("read-only member reported one line, related annotations hidden, other lines stay readable")
        finally:
            srv.stdin.close()
            srv.wait(12)
