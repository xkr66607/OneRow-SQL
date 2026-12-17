"""Synthetic Android text import, revision conflicts, local variant and concurrency."""

import json
import re
import uuid

from playwright.sync_api import expect
from web_harness import checkpoint, scenario

prompt = "这三个观测值怎么算环比和同比？"
trial = {
    "id": str(uuid.uuid4()),
    "kind": "NOTE",
    "course": "消费行为课",
    "question": prompt,
    "source": "去年 7 月 85 人，今年 6 月 85 人，今年 7 月 102 人。",
    "answer": "",
    "hint": "找月份。",
    "created": 1780000000000,
    "touched": 1780001000000,
    "version": 2,
    "sample": False,
    "hidden": False,
    "protected": False,
    "status": "LOCAL",
    "blockedBy": [],
    "chat": [],
    "draft": None,
    "memo": "",
    "note": "先写出每个基期",
    "reviewSource": False,
    "anchor": {
        "image": "",
        "document": "",
        "recording": "",
        "page": 2,
        "pageCount": 3,
        "markMs": 0,
    },
    "attempts": [
        {
            "at": 1780001000000,
            "variant": 0,
            "prompt": "比较基期",
            "objection": "",
            "submitted": {
                "help": "HINT",
                "response": "两个结果一样",
                "reasoning": "因为基数相等",
                "artwork": "",
            },
        }
    ],
    "plans": [{"origin": "PERSONAL", "due": 21030, "done": None}],
    "revisions": [],
}

with scenario("bridge") as app:
    ctx = app.browser.new_context(
        viewport={"width": 1290, "height": 900}, timezone_id="Asia/Shanghai"
    )
    p = app.page = app.newtab(ctx)
    posts = []
    ctx.on("request", lambda r: posts.append(r.url) if r.method == "POST" else None)
    app.goto("settings")

    def select(row):
        encoded = json.dumps(
            {
                "format": "shiwen-text-v1",
                "entries": [row, {**trial, "protected": True, "id": str(uuid.uuid4())}],
            }
        ).encode()
        app.field("选择安卓记录").set_input_files(
            {"name": "export.json", "mimeType": "application/json", "buffer": encoded}
        )
        app.see("选择要带到网页的疑问")

    select(trial)
    app.see("另有 1 条受限")
    expect(app.btn("确认导入 0 条")).to_be_disabled()
    app.hit("取消")
    select(trial)
    app.field(prompt).check()
    app.field("带入新记录的手动复习和收藏日期").check()
    app.shot("preview")
    app.hit("确认导入 1 条")
    app.hit("安卓导入")
    app.see("仅本机的保密记录")
    expect(p.get_by_text(prompt, exact=True)).to_have_count(0)
    app.hit("在本页显示标题")
    p.get_by_text(prompt, exact=True).first.click()
    app.see("安卓文字 · 第 2 版 · 第 2 页")
    expect(p.get_by_text("手动安排", exact=True)).to_be_visible()
    expect(app.field("我的笔记")).to_have_value("先写出每个基期")
    p.get_by_text("手机上的作答、修订与安排", exact=True).click()
    app.see("因为基数相等")
    app.hit("问 AI")
    app.see("仅限本机")
    app.hit("关闭")
    app.hit("准备一道换题")
    app.hit("用本机规则生成不同基数的换题")
    proposal = app.field("新情境与问题").input_value()
    solution = app.field("核对后的参考思路").input_value()
    assert not re.search(r"%|％", proposal)
    assert len(set(re.findall(r"月为 (\d+)", proposal))) == 3
    assert len(set(re.findall(r"= ([\d.-]+)%", solution))) == 2
    expect(app.btn("关联到这条疑问")).to_be_disabled()
    app.shot("contrast")
    p.locator("dialog input[type=checkbox]").check()
    app.hit("关联到这条疑问")
    app.see("已准备一道换题")
    checkpoint("consented text import, local-only history and offline monthly contrast")
    app.goto("settings")
    select(trial)
    app.see("已导入 1 条")
    expect(app.field(prompt)).to_be_disabled()
    app.hit("取消")
    update = {**trial, "note": "手机重新写过"}
    select(update)
    app.field(prompt).check()
    app.see("作为副本放进")
    app.hit("确认导入 1 条")
    app.hit("已存档")
    expect(p.locator("main .itemrow")).to_have_count(1)
    p.locator("main .itemrow").first.click()
    expect(app.field("我的笔记")).to_have_value("手机重新写过")
    app.goto("library")
    p.locator("main .itemrow").first.click()
    expect(app.field("我的笔记")).to_have_value("先写出每个基期")
    checkpoint("reimport and changed source remain separate, never overwrite the original")
    other = app.newtab(ctx)
    other.goto(p.url, wait_until="networkidle")
    app.field("我的笔记").fill("主标签修改")
    app.hit("保存笔记")
    app.see("笔记已保存")
    other.get_by_label("我的笔记", exact=True).fill("次标签修改")
    other.get_by_role("button", name="保存笔记", exact=True).click()
    expect(other.get_by_text("另一窗口改动了资料", exact=False)).to_be_visible()
    p.reload(wait_until="networkidle")
    expect(app.field("我的笔记")).to_have_value("主标签修改")
    expect(other.get_by_label("我的笔记", exact=True)).to_have_value("次标签修改")
    assert not posts
    checkpoint(
        "two simultaneous tabs preserve the first commit and the second pending edit, no POST"
    )
