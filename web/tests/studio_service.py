"""Create the disposable loopback service for UI tests. Never reads server/.env."""

import secrets
import re
import os
from contextlib import contextmanager
from pathlib import Path
from subprocess import Popen, PIPE, TimeoutExpired
from urllib.parse import urlsplit


@contextmanager
def studio(url, port=0, *, model=""):
    assert model in ("", "fixture", "one-deepseek")
    origin = urlsplit(url)
    assert origin.scheme == "http" and origin.hostname in {"127.0.0.1", "localhost"}
    enroll = secrets.token_urlsafe(32)
    script = """
    import {createStudio} from './server/studio/rpc.mjs'
    import {courseProbe} from './web/tests/team_model.mjs'
    const srv=createStudio({webOrigin:process.env.TEST_WEB_ORIGIN,enroll:process.env.TEST_ENROLL,maxAccounts:12,model:courseProbe(process.env.TEST_AI)})
    srv.listen(Number(process.env.TEST_PORT),'127.0.0.1',()=>console.log(srv.address().port))
    process.stdin.resume()
    // A browser may leave a speculative connection open without sending an HTTP request.
    process.stdin.on('end',()=>{srv.close();srv.closeAllConnections()})
    """
    env = {
        **os.environ,
        "TEST_ENROLL": enroll,
        "TEST_PORT": str(port),
        "TEST_AI":model,
        "TEST_WEB_ORIGIN": origin.scheme + "://" + origin.netloc,
    }
    with Popen(
        ["node", "--input-type=module", "-e", script],
        env=env,
        cwd=Path(__file__).resolve().parents[2],
        text=True,
        stdin=PIPE,
        stdout=PIPE,
    ) as server:
        try:
            value = int(server.stdout.readline())
            yield "http://127.0.0.1:" + str(value), enroll
        finally:
            server.stdin.close()
            try:
                server.wait(timeout=15)
            except TimeoutExpired:
                server.terminate()
                server.wait(timeout=5)
                raise


class StudioUser:
    def __init__(self, app, endpoint, regcode):
        self.app = app
        self.endpoint = endpoint
        self.regcode = regcode
        self.phrase = secrets.token_urlsafe(24)

    def client(self, name, alias, device, reg=True, width=390):
        app = self.app
        ctx = app.browser.new_context(
            viewport={"width": width, "height": 844}, has_touch=True
        )
        app.page = p = app.newtab(ctx)
        p.on("dialog", lambda dlg: dlg.accept())
        app.goto("projects")
        app.hit("共读与接力")
        self.login(name, alias, device, reg)
        return p

    def login(self, name, alias, device, reg, *, personal=False):
        app = self.app
        field = app.field
        if reg:
            app.hit("注册")
        field("共读服务地址").fill(self.endpoint)
        if reg:
            field("服务注册口令").fill(self.regcode)
            field("组内称呼").fill(alias)
        field("个人账号").fill(name)
        field("独立密码").fill(self.phrase)
        field("本机名称").fill(device)
        if personal:
            app.page.get_by_role("checkbox", name=re.compile("沿用本机库")).check()
        app.page.get_by_role("checkbox", name=re.compile("我信任")).check()
        app.hit("创建个人账号" if reg else "登录服务")
        app.see(alias + " · ")
        if app.page.url.endswith("studio"):
            app.see("共读与限时题面")
        app.wait_offline_ready()


def layout(app, name):
    p = app.page
    for w in (320, 390, 768, 1280):
        p.set_viewport_size({"width": w, "height": 844})
        p.evaluate('document.documentElement.style.fontSize="20px"')
        assert p.evaluate("document.documentElement.scrollWidth") <= w, (
            name,
            w,
            p.evaluate("document.documentElement.scrollWidth"),
        )
    p.evaluate('document.documentElement.style.fontSize=""')
    p.set_viewport_size({"width": 390, "height": 844})
    app.shot(name)
