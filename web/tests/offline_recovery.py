"""A partial offline package survives three HTTP failures and one corrupt response."""
from collections import Counter
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import argparse, threading, urllib.parse
from web_harness import BrowserCase, checkpoint
from playwright.sync_api import expect, sync_playwright

parser=argparse.ArgumentParser()
parser.add_argument("--channel",default="chrome")
parser.add_argument("--dist",type=Path,default=Path(__file__).resolve().parents[1]/"dist")
args=parser.parse_args()
dist=args.dist.resolve(strict=True)
assert (dist/"sw.js").is_file() and (dist/"index.html").is_file()
missing="pack/ocr.worker.js"
proof="pack/chi_sim.traineddata"
assert (dist/missing).is_file() and (dist/proof).is_file()
counts=Counter()
down=True
class Files(SimpleHTTPRequestHandler):
    extensions_map={**SimpleHTTPRequestHandler.extensions_map,".js":"text/javascript",".mjs":"text/javascript"}
    def __init__(self,*a,**kwargs):super().__init__(*a,directory=str(dist),**kwargs)
    def do_GET(self):
        name=urllib.parse.urlsplit(self.path).path.lstrip("/")
        counts[name]+=1
        if down and name==missing:
            self.send_error(503)
        elif down and name==proof and counts[name]==1:
            buf=b"corrupt offline resource"
            self.send_response(200)
            self.send_header("Content-Type","application/octet-stream")
            self.send_header("Content-Length",str(len(buf)))
            self.end_headers()
            self.wfile.write(buf)
        else:super().do_GET()
    def log_message(self,*args):pass
with ThreadingHTTPServer(("127.0.0.1",0),Files) as srv:
    threading.Thread(target=srv.serve_forever,daemon=True).start()
    try:
        with sync_playwright() as pw:
            b=pw.chromium.launch(channel=args.channel,headless=True)
            ctx=b.new_context(viewport={"width":375,"height":790},reduced_motion="reduce")
            a=BrowserCase(b,"http://127.0.0.1:"+str(srv.server_port)+"/",None)
            p=a.page=a.newtab(ctx)
            a.goto("settings")
            a.wait_offline_ready()
            a.hit("准备离线包")
            expect(p.get_by_text("已保存下载进度",exact=False)).to_be_visible(timeout=65000)
            assert counts[missing]==3 and counts[proof]==2,(counts[missing],counts[proof])
            saved=p.evaluate("""async () => {
              const c=await caches.open((await caches.keys())[0])
              return (await c.keys()).map(r=>new URL(r.url).pathname.slice(1))
            }""")
            assert missing not in saved and proof in saved
            before=counts.copy()
            down=False
            p.reload()
            expect(p.get_by_role("button",name="准备离线包",exact=True)).to_be_enabled()
            a.hit("准备离线包")
            expect(p.get_by_text("当前版本的页面",exact=False)).to_be_visible(timeout=110000)
            assert counts[missing]==4
            assert not {k for k in saved if k.startswith("pack/") and counts[k]!=before[k]}
            ctx.set_offline(True)
            p.reload()
            expect(p.get_by_text("当前版本的页面",exact=False)).to_be_visible(timeout=15000)
            checkpoint("HTTP 503, integrity failure, partial resume and offline restart; no cached pack fetched twice")
            b.close()
    finally:srv.shutdown()
