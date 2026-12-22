"""Drive a live web session and a clean API 35 emulator against one temporary server."""
import re, sys, threading, subprocess
from http.server import HTTPServer,BaseHTTPRequestHandler
from contextlib import contextmanager
from web_harness import scenario, checkpoint
from studio_service import studio, StudioUser
from playwright.sync_api import expect

relay="--paper-relay" in sys.argv
if relay:sys.argv.remove("--paper-relay")
if "--emulator" not in sys.argv:raise SystemExit("Use --emulator emulator-N with a test AVD")
package="cn.shiwen.study.debug"
if "--isolated" in sys.argv:
    sys.argv.remove("--isolated")
    package="cn.shiwen.study.replica"
i=sys.argv.index("--emulator")
serial=sys.argv.pop(i+1)
sys.argv.pop(i)
assert re.fullmatch("emulator-[0-9]+",serial)
def adb(*args):
    v=subprocess.run(["adb","-s",serial,*args],capture_output=True,timeout=180)
    assert not v.returncode
    return v.stdout.decode("utf-8",errors="replace")
@contextmanager
def link(port):
    slot="tcp:"+str(port)
    assert slot not in adb("reverse","--list")
    adb("reverse","--no-rebind",slot,slot)
    try:yield
    finally:adb("reverse","--remove",slot)
assert adb("shell","getprop","ro.kernel.qemu").strip()=="1"

with scenario("library-device") as app,studio(app.base) as (url,enroll):
    app.redact=True
    user=StudioUser(app,url,enroll)
    p=user.client("replicate-test","验收","浏览器")
    hit,field,see=app.hit,app.field,app.see
    if relay:
        from paper_fixture import paper,checked_state,LABEL
        target=paper(app)
        assert checked_state(p)==dict(records=1,media=0,plans=False,attempts=0,leak=False)
        checkpoint("Opted in to a private text excerpt, no image, attempt or task")
    else:
        app.goto()
        field("随手记下疑问").fill("幂级数如何求收敛区间")
        hit("保存疑问")
        see("疑问详情")
        target=p.url.split("#/")[-1]
    entry=target.split("/")[-1]
    field("我的笔记").fill("相同半径不能决定端点")
    hit("保存笔记")
    see("笔记已保存")
    app.goto("semester/calculus~12.3")
    field("本节批注").fill("正端点单独验算")
    hit("保存笔记")
    see("已存本机")
    app.goto("assess/calculus")
    p.get_by_role("button").filter(has_text="下册期末 B 卷").first.click()
    field("计时提醒（分钟）").fill("5")
    hit("开始作答")
    p.locator(".sw-response textarea").fill("浏览器先标出积分区域。")
    hit("下一题")
    hit("保存退出")
    expect(p.get_by_role("button").filter(has_text="继续未交卷")).to_contain_text("第 2 题")
    app.goto("studio")
    p.locator(".sync-toggle").click()
    hit("生成学习恢复码")
    key=p.locator(".sync-phrase").inner_text()
    field("输入已另存的学习恢复码").fill(key)
    p.locator(".sync-consent input").check()
    hit("解锁并开启自动同步")
    expect(p.locator(".sync-state")).to_contain_text("已同步",timeout=20000)
    # Fresh test credentials, sent once over an isolated loopback forward;
    # they are never printed or passed to adb in command-line arguments.
    class Once(BaseHTTPRequestHandler):
        def log_message(self,*args):pass
        def do_GET(self):
            if self.path!="/once":return self.send_error(404)
            blob="\n".join((user.phrase,key,entry)).encode()
            self.send_response(200)
            self.send_header("Cache-Control","no-store")
            self.send_header("Content-Length",str(len(blob)))
            self.end_headers()
            self.wfile.write(blob)
    port=url.split(":")[-1]
    with HTTPServer(("127.0.0.1",0),Once) as channel,link(port),link(channel.server_port):
        channel.timeout=60
        thread=threading.Thread(target=channel.handle_request,daemon=True)
        thread.start()
        out=adb("shell","am","instrument","-w","-r","-e","pairedLibraryPort",port,
          "-e","pairedExchangePort",str(channel.server_port),"-e","pairedPaper",str(relay).lower(),"-e","class",
          "cn.shiwen.study.AppliedFlows#foregroundLibraryFromWebBackToWeb",
          package+".test/androidx.test.runner.AndroidJUnitRunner")
        if "STATUS_CODE: -" in out or "OK (1 test)" not in out:
            for row in out.splitlines():
                if any(k in row for k in ["AppliedFlows.kt:","Failures:","stack=","LibrarySession.kt:","Caused by:"]):
                    print(re.sub(r"[A-Za-z0-9_-]{28,}","[redacted]",row)[:160])
            raise SystemExit(1)
        checkpoint("Android read both web notes, edited them from original screens and signed out")
    hit("立即核对")
    expect(p.locator(".sync-state")).to_contain_text("已同步",timeout=15000)
    app.goto(target)
    if relay:
        see(LABEL)
        expect(field("我的笔记")).to_have_value(re.compile("相同半径不能决定端点\\n已核对讲义《无穷级数与收敛区间》.*\\n安卓把负端点代回交错级数"),timeout=15000)
        assert checked_state(p)==dict(records=1,media=0,plans=False,attempts=0,leak=False)
        field("我的笔记").fill(field("我的笔记").input_value()+"\n电脑写完区间")
        hit("保存笔记")
        see("笔记已保存")
        checkpoint("Back on desktop after Android checked the chapter, same excerpt and one continued note")
    else:
        expect(field("我的笔记")).to_have_value("安卓把负端点代回交错级数",timeout=15000)
    app.goto("semester/calculus~12.3")
    expect(field("本节批注")).to_have_value("左边收敛，右边发散",timeout=15000)
    checkpoint("Web reopened the same card and section with Android text; neither used file import")
    app.goto("workbook/calculus")
    expect(p.get_by_role("button").filter(has_text="继续未交卷")).to_have_count(0)
    p.get_by_role("button").filter(has_text="下册期末 B 卷").first.click()
    see("改换次序前画出区域和截线。")
    checkpoint("The timed draft crossed over at question 2, was submitted on Android and reopened as one marked paper")
