"""Run repeatable checks against the built web app, always on a new loopback origin."""

import argparse
from contextlib import contextmanager
from datetime import datetime
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import subprocess
import sys
from threading import Thread
from time import monotonic

ROOT = Path(__file__).resolve().parents[1]
SITE = ROOT / "web" / "dist"
CHECKS = """
academy agenda applied bridge browser classroom
consent counts degree devices films guided
ink locker passage offline_study pathway recall
research resources rewrite semesters sources step_local
step_flow tools volumes voice workshop team_study
studio pad_sync sync_delay library_sync account_spaces answer_capture
class_plan class_video class_video_board class_video_recovery class_video_tabs comfort
disciplines drawing_studio experiment focus_replay passage_groups passage_resume
pictures portfolio private_passage project_accounts project_course research_review
voice_notice ink_voice field_lenses all_courses course_updates course_review course_aid changed_input coach_stop project_materials chunk_recovery moderation review_reconnect loop_program first_results substitution draft_write course_powers
step_loop companion paper_status idea_review idea_voice source_variants
lineage english_classes single_access handover join_service nearby
effective paper_relay paper_relay_local practice_record lesson_review
""".split()
DEMO = "semesters class_video project_course practice_record research pictures".split()
assert len(set(CHECKS)) == len(CHECKS) and set(DEMO) <= set(CHECKS)


class PreviewServer(ThreadingHTTPServer):
    # Allow the initial module graph and four offline cache requests to overlap.
    request_queue_size = 64


class LocalFiles(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def list_directory(self, path):
        self.send_error(404)
        return None

    def end_headers(self):
        self.send_header("Cache-Control", "no-store")
        super().end_headers()


@contextmanager
def preview():
    # Never expose the repository, accounts, logs, or model configuration.
    if SITE.resolve() != SITE or not (SITE / "sw.js").is_file():
        raise SystemExit("请先运行 npm --prefix web run build")
    server = PreviewServer(("127.0.0.1", 0), partial(LocalFiles, directory=str(SITE)))
    thread = Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        yield f"http://127.0.0.1:{server.server_port}/"
    finally:
        server.shutdown()
        thread.join()
        server.server_close()


def exercise(name, channel, capture, parent):
    path = parent / (name + "-" + channel)
    log = parent / (path.name + ".log")
    start = monotonic()
    env = {k: v for k, v in os.environ.items()
           if not k.startswith(("SHIWEN_", "DEEPSEEK_", "SW_CLASS_", "STUDIO_"))}
    env["PYTHONUTF8"] = "1"
    with preview() as url, log.open("x", encoding="utf-8") as stream:
        cmd = [sys.executable, "-B", "-X", "utf8", str(ROOT / "web" / "tests" / (name + ".py")),
               "--url", url, "--channel", channel, "--artifacts", str(path)]
        if capture:
            cmd.append("--record")
        try:
            run = subprocess.run(cmd, cwd=ROOT, env=env, stdout=stream,
                                 stderr=subprocess.STDOUT, timeout=900)
        except subprocess.TimeoutExpired:
            print("TIMEOUT 900s", file=stream)
            run = subprocess.CompletedProcess(cmd, 124)
    lines = log.read_text(encoding="utf-8", errors="replace").splitlines()
    passed = sum(line.startswith("PASS ") for line in lines)
    videos = [f.name for f in (path / "screen").glob("*.webm") if f.stat().st_size > 0]
    ok = (run.returncode == 0 and passed > 0 and "PASS no page exceptions" in lines
          and (bool(videos) or not capture))
    result = {"scenario": name, "browser": channel, "ok": ok, "checks": passed,
              "seconds": round(monotonic() - start, 2), "log": log.name, "recordings": videos}
    print("PASS" if ok else "CHECK", path.name, result["seconds"], "s", log.name, flush=True)
    return result


def main():
    parser = argparse.ArgumentParser(description="用独立访客或隔离测试账号检查拾问网页版")
    parser.add_argument("cases", nargs="*", help="指定场景名，留空时运行六条演示")
    parser.add_argument("--all", action="store_true", help="全套网页回归，另需先准备音视频样本")
    parser.add_argument("--channel", choices=["chrome", "msedge", "both"], default="chrome")
    parser.add_argument("--record", action="store_true", help="只录本机合成输入的六种演示")
    args = parser.parse_args()
    cases = CHECKS if args.all else args.cases or DEMO
    if (args.all and args.cases) or set(cases) - set(CHECKS) or len(cases) != len(set(cases)):
        parser.error("请用 --all 或提供不同的场景名。可选 " + " ".join(CHECKS))
    if args.record and set(cases) - set(DEMO):
        parser.error("允许录制的场景为 " + " ".join(DEMO))
    if any(p.is_symlink() for p in SITE.rglob("*")):
        parser.error("请使用没有符号链接的正式网页构建")
    parent = ROOT / "work" / ("browser-" + datetime.now().strftime("%Y%m%d-%H%M%S-%f"))
    if parent.resolve() != parent:
        parser.error("测试目录不能使用链接")
    parent.mkdir(parents=True)
    print(parent, flush=True)
    channels = ("chrome", "msedge") if args.channel == "both" else (args.channel,)
    results = [exercise(name, channel, args.record, parent) for channel in channels for name in cases]
    with (parent / "summary.json").open("x", encoding="utf8") as out:
        json.dump(results, out, ensure_ascii=False, indent=2)
    return int(not all(row["ok"] for row in results))


if __name__ == "__main__":
    raise SystemExit(main())
