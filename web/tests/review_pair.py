"""Pair a fresh loopback web account with the isolated Android test application."""
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager, ExitStack
from http.server import HTTPServer, BaseHTTPRequestHandler
from queue import Queue, Empty
from threading import Event, Thread
import re
import subprocess


@contextmanager
def peer(serial, url, phrase, key, entry, resolver):
    assert re.fullmatch("emulator-[0-9]+", serial)
    assert re.fullmatch("http://127[.]0[.]0[.]1:[0-9]+", url)
    assert resolver in ("web", "android")
    assert re.fullmatch("[a-f0-9-]{36}", entry)
    def adb(*args):
        p = subprocess.run(["adb","-s",serial,*args],capture_output=True,timeout=200)
        assert p.returncode == 0
        return p.stdout.decode("utf8",errors="replace")

    assert adb("shell","getprop","ro.kernel.qemu").strip()=="1"
    assert "cn.shiwen.study.replica.test" in adb("shell","pm","list","instrumentation")
    port = url.rsplit(":",1)[1]
    ready = Queue()
    done = Event()
    claimed = False
    class Bridge(BaseHTTPRequestHandler):
        def log_message(self,*args):
            pass

        def do_GET(self):
            nonlocal claimed
            match = re.fullmatch("/saved/([a-f0-9-]{36})",self.path)
            if self.path=="/once" and not claimed:
                claimed=True
                blob="\n".join((phrase,key,entry)).encode()
            elif claimed and match:
                ready.put(match[1])
                blob=bytes([1 if done.wait(65) else 0])
            else:
                return self.send_error(404)
            self.send_response(200)
            self.send_header("Cache-Control","no-store")
            self.send_header("Content-Length",str(len(blob)))
            self.end_headers()
            self.wfile.write(blob)

    def instrument(link):
        out=adb("shell","am","instrument","-w","-r","-e","pairedLibraryPort",port,
                "-e","pairedExchangePort",link,"-e","pairedReview",resolver,"-e","class",
                "cn.shiwen.study.AppliedFlows#foregroundLibraryFromWebBackToWeb",
                "cn.shiwen.study.replica.test/androidx.test.runner.AndroidJUnitRunner")
        if "STATUS_CODE: -" in out or "OK (1 test)" not in out:
            for row in out.splitlines():
                if any(k in row for k in ["AppliedFlows.kt:","Failures:","stack=","LibrarySession.kt:","Caused by:"]):
                    print(re.sub(r"[A-Za-z0-9_-]{28,}","[redacted]",row)[:170])
            raise AssertionError("Check the paired emulator result")

    with HTTPServer(("127.0.0.1",0),Bridge) as channel, ExitStack() as frames:
        pair_port=str(channel.server_port)
        for number in [port,pair_port]:
            slot="tcp:"+number
            assert slot not in adb("reverse","--list")
            adb("reverse","--no-rebind",slot,slot)
            frames.callback(adb,"reverse","--remove",slot)
        thread=Thread(target=channel.serve_forever,daemon=True)
        thread.start()
        frames.callback(channel.shutdown)
        with ThreadPoolExecutor(max_workers=1) as pool:
            native=pool.submit(instrument,pair_port)
            try:
                while True:
                    try:
                        identity=ready.get(timeout=0.5)
                        break
                    except Empty:
                        if native.done():
                            native.result()
                            raise AssertionError("No native attempt")
                yield identity
            finally:
                done.set()
            native.result(timeout=100)
