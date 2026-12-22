from web_harness import scenario, checkpoint
from studio_service import studio, StudioUser
from playwright.sync_api import expect
import re

import os
import subprocess
from queue import Queue, Empty
from threading import Thread
from urllib.parse import urlsplit

device = os.environ.get("SHIWEN_TEST_EMULATOR", "")
assert re.fullmatch(r"emulator-\d{4,5}", device), "Choose a blank test emulator"
adb = ["adb", "-s", device]


def bridges():
    return subprocess.check_output(adb + ["reverse", "--list"], text=True).splitlines()


def press_native(origin, reg, ticket, key):
    port = str(urlsplit(origin).port)
    sock = "tcp:" + port
    assert not any(sock in v for v in bridges())
    subprocess.run(adb + ["reverse", "--no-rebind", sock, sock], check=True)
    parameters = {
        "class": "cn.shiwen.study.AppliedFlows#connectedStudio",
        "studioPort": port,
        "studioPass": reg,
        "studioCode": ticket,
        "studioRecovery": key,
        "studioAuth": user.phrase,
    }
    args = []
    for k, v in parameters.items():
        assert re.fullmatch(r"[a-zA-Z0-9_#.-]+", v)
        args += ["-e", k, v]
    command = (
        adb
        + ["shell", "am", "instrument", "-w", "-r"]
        + args
        + ["cn.shiwen.study.debug.test/androidx.test.runner.AndroidJUnitRunner"]
    )
    try:
        session = subprocess.Popen(
            command,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            encoding="utf8",
            errors="replace",
        )
        q = Queue()

        def scan():
            for line in session.stdout:
                if "step4=" in line:
                    q.put(line.strip().split("step4=")[1])
                if "stack=" in line or "AppliedFlows.kt:" in line:
                    safe = line[:220]
                    for s in [key, ticket, user.phrase, reg]:
                        safe = safe.replace(s, "[test]")
                    print(safe.strip(), flush=True)
                if "OK (1 test)" in line:
                    q.put("pass")
            q.put("end")

        Thread(target=scan, daemon=True).start()

        def reached(name):
            try:
                status = q.get(timeout=90)
            except Empty:
                raise AssertionError("android timeout " + name)
            assert status == name, (name, status)
            checkpoint("Android " + name)

        yield reached
    finally:
        if "session" in locals():
            session.wait(timeout=120)
        if any(v.split()[-2:] == [sock, sock] for v in bridges()):
            subprocess.run(adb + ["reverse", "--remove", sock], check=True)


from contextlib import contextmanager

pair = contextmanager(press_native)
with scenario("paired_studio") as app, studio(app.base) as (endpoint, regcode):
    user = StudioUser(app, endpoint, regcode)
    app.redact = True
    hit, field, see = app.hit, app.field, app.see
    p = user.client("sunrise21", "潮声", "网页", width=1152)
    hit("私人接力")
    hit("生成个人恢复码")
    key = p.locator(".studio-code").inner_text()
    field("再次输入已保存的恢复码").fill(key)
    hit("验证并启用")
    hit("新建接力稿")
    field("接力稿标题").fill("船闸观测")
    field("所选原句").fill("水尺初读偏低")
    hit("同步此稿")
    see("已同步第 1 版")
    hit("共读室")
    hit("发起共读或分享")
    field("邀请标题").fill("潮汐记录共读")
    field("来源与版本").fill("本人观测 12-18")
    field("共读正文").fill("第一次记录风向偏南\n第二次测量没有仪器校对")
    p.get_by_role("checkbox", name=re.compile("我有权分享")).check()
    hit("创建共读室")
    hit("分工")
    field("新增分工").fill("复核传感器")
    hit("发布任务")
    see("待认领")
    hit("成员与邀请")
    field("新成员权限").select_option("edit")
    hit("生成短时邀请码")
    ticket = p.locator(".studio-code").inner_text()
    with pair(endpoint, regcode, ticket, key) as reached:
        reached("guest")
        reached("pending")
        hit("刷新房间")
        see("申请加入")
        hit("确认加入")
        see("移出成员")
        hit("对读")
        p.locator(".studio-line").nth(1).click()
        reached("posted")
        hit("刷新房间")
        see("量程不同不能判断潮位上升")
        hit("署名并入")
        see("已并入")
        hit("分工")
        see("已完成 · 小树")
        hit("共同稿")
        hit("成员与邀请")
        hit("移交项目")
        see("撤销移交")
        reached("returning")
        hit("刷新房间")
        see("确认接管")
        hit("确认接管")
        see("关闭并删除房间")
        hit("共同稿")
        reached("left")
        hit("刷新房间")
        see("已退出")
        hit("私人接力")
        field("输入恢复码").fill(key)
        hit("解锁接力稿")
        p.locator(".studio-entry").filter(has_text="船闸观测").click()
        expect(field("所选原句")).to_have_value("水尺初读偏低")
        reached("draft")
        field("我的接力笔记").fill("核对浮标零点")
        field("下一步做什么").fill("同刻再测一次")
        hit("同步此稿")
        see("已同步第 2 版")
        reached("joined")
        hit("核对云端")
        see("已接上 安卓")
        expect(field("我的接力笔记")).to_have_value("复测上游标尺\n\n核对浮标零点")
        expect(field("下一步做什么")).to_have_value("同刻再测一次")
        reached("pass")
    checkpoint(
        "isolated Chrome and emulator: invite to retained credit, revocation, AES-GCM web 1 + offline Android draft + web 2 -> Android 3 -> web"
    )
