"""Test explicit release and re-protection through the Android text import UI."""
import json
from uuid import uuid4

from playwright.sync_api import expect
from web_harness import checkpoint, scenario


def material(title, parent=None):
    row = {
        "id": str(uuid4()), "kind": "NOTE", "course": "调查实践", "question": title,
        "source": title + "的内容。", "answer": "", "hint": "",
        "created": 1780000000000, "touched": 1780001000000, "version": 1,
        "sample": False, "hidden": False, "protected": False, "status": "LOCAL",
        "blockedBy": [], "chat": [], "draft": None, "memo": "", "note": "",
        "reviewSource": False, "attempts": [], "plans": [], "revisions": [],
        "anchor": {"image": "", "document": "", "recording": "", "page": 1, "pageCount": 1, "markMs": 0},
    }
    if parent:
        row["links"] = [{"ownerId": parent["id"], "segment": "S1", "version": 1, "quote": parent["source"]}]
    return row


with scenario("lineage") as app:
    ctx = app.browser.new_context(viewport={"width": 390, "height": 844}, has_touch=True)
    p = app.page = app.newtab(ctx)
    hit, see = app.hit, app.see
    network, questions = [], []
    p.on("request", lambda r: network.append(r.method) if r.method not in ("GET", "HEAD") else None)

    def ask(dialog):
        questions.append(dialog.message)
        if len(questions) == 1:
            dialog.dismiss()
        else:
            dialog.accept()

    p.on("dialog", ask)
    app.goto("settings")
    app.wait_offline_ready()
    ctx.set_offline(True)
    source = material("访问记录原件")
    child = material("研究记录的摘录", source)
    grandchild = material("二次提取的练习", child)
    raw = {"format": "shiwen-text-v1", "entries": [grandchild, child, source]}
    app.field("选择安卓记录").set_input_files({
        "name": "text.json", "mimeType": "application/json",
        "buffer": json.dumps(raw).encode(),
    })
    hit("选择全部可导入记录")
    hit("确认导入 3 条")
    hit("安卓导入")
    see("仅本机的保密记录")
    release = "允许按次确认 AI 发送"
    protect = "设为仅本机，禁止发送给 AI"

    def manage(row):
        app.goto("item/" + row["id"])
        hit("管理")

    manage(child)
    hit(release)
    see("上游资料仍受限")
    assert not questions
    manage(source)
    hit(release)
    expect(app.btn(release)).to_be_visible()
    assert "解除" in questions[0]
    hit(release)
    expect(p.get_by_role("dialog")).to_have_count(0)
    for row in child, grandchild:
        manage(row)
        hit(release)
        expect(p.get_by_role("dialog")).to_have_count(0)
    assert len(questions) == 4
    checkpoint("derived cards require available ancestors and separate release confirmation")
    manage(grandchild)
    expect(app.btn(protect)).to_be_visible()
    manage(source)
    hit(protect)
    expect(p.get_by_role("dialog")).to_have_count(0)
    p.reload(wait_until="networkidle")
    manage(grandchild)
    hit(release)
    see("上游资料仍受限")
    manage(source)
    hit(release)
    expect(p.get_by_role("dialog")).to_have_count(0)
    manage(grandchild)
    hit(release)
    see("上游资料仍受限")
    assert len(questions) == 5
    assert not network
    checkpoint("locking a parent protects all descendants after restart and reopening only that parent cannot release descendants")
