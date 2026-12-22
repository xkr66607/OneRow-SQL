"""Account model connection with a single, opt-in synthetic provider check."""
import re
import secrets
import sys
from playwright.sync_api import expect
from web_harness import checkpoint, scenario
from studio_service import StudioUser, studio

live="--one-deepseek" in sys.argv
if live:sys.argv.remove("--one-deepseek")
with scenario("team-study") as app, studio(app.base, model="one-deepseek" if live else "fixture") as (url,enroll):
    user=StudioUser(app,url,enroll)
    app.redact=True
    p=user.client("team-calculus","学员","笔记本")
    payloads=[]
    p.on("request",lambda r:payloads.append(r.post_data_json) if r.method=="POST" and r.url.endswith("/v1/help") else None)
    hit,field,see=app.hit,app.field,app.see
    hit("连接账号模型")
    see("当前标签页已连接")
    assert not payloads
    app.goto("reader/rcal7")
    p.get_by_text("例题推演",exact=True).first.click()
    field("围绕所选段落提问").fill("为什么这个定积分是零，面积却不为零？")
    hit("转成我的疑问")
    hit("问 AI")
    hit("本机分步辅导 · 不用配置")
    field("我试到哪一步").fill("我把两个三角形的面积直接相加，得到 1。")
    hit("让 AI 看这一步")
    hit("预览发送范围")
    see("DeepSeek / ")
    hit("修改范围")
    assert not payloads
    hit("预览发送范围")
    with p.expect_response(lambda r:r.request.method=="POST" and r.url.endswith("/v1/help"),timeout=100000)as result:
        hit("确认本次发送")
    reply=result.value
    assert len(payloads)==1 and len(payloads[0]["sources"])==2
    assert reply.status==200,(reply.status,reply.json().get("error"))
    body=reply.json()
    assert body["provider"].startswith("DeepSeek") and all(x in ["S1","S2"] for x in body["citations"])
    expect(app.btn("留到明天")).to_be_visible()
    if live:print("Synthetic hint",body["answer"][:92],body["citations"],flush=True)
    hit("留到明天")
    see("已留到")
    checkpoint(("Live" if live else "Fixture")+" session model, server-side guard checked the exact two passages")
    app.goto("studio")
    hit("管理设备")
    hit("生成登录恢复码")
    field("核对当前密码").fill(user.phrase)
    hit("生成新恢复码")
    recovery=p.locator("dialog code")
    expect(recovery).to_be_visible()
    code=recovery.inner_text()
    if not re.fullmatch("[A-Za-z0-9_-]{43}",code):raise RuntimeError("invalid test recovery code")
    hit("已保存并关闭")
    hit("退出本机登录")
    see("登录服务")
    assert not p.locator("dialog code").count()
    hit("使用登录恢复码重置密码")
    field("共读服务地址").fill(url)
    field("个人账号").fill("team-calculus")
    user.phrase=secrets.token_urlsafe(24)
    field("新密码").fill(user.phrase)
    field("登录恢复码").fill(code)
    p.get_by_role("checkbox",name=re.compile("我信任")).check()
    hit("重置密码并退出所有设备")
    see("密码已重置")
    user.login("team-calculus","学员","恢复设备",False)
    app.goto("studio")
    see("连接账号模型")
    assert len(payloads)==1
    checkpoint("Single-use password recovery and model disconnected at logout")
    p.context.close()
