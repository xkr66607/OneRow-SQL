"""Typesetting must not change the selected quotation or the lesson's text."""
import json
from pathlib import Path
from playwright.sync_api import expect
from web_harness import scenario, checkpoint

data = json.loads((Path(__file__).resolve().parents[2] / 'curriculum/calculus.json').read_text(encoding="utf8"))
example = next(row["example"] for ch in data["chapters"] for row in ch["lessons"] if row["id"] == "12.2")
phrase = "Σₙ₌₁^∞(−1)^(n−1)/√n"
assert phrase in example

with scenario("course-powers") as app:
    ctx = app.study_context(viewport={"width": 390, "height": 844}, has_touch=True)
    app.page = p = app.newtab(ctx)
    app.goto("semester/calculus~12.2")
    app.wait_offline_ready()
    ctx.set_offline(True)
    app.hit("例题推演")
    panel = p.locator(".sw-exposition.sw-example")
    expect(panel.locator("sup.sw-power")).to_have_count(2)
    assert "\n".join(panel.locator("p").all_text_contents()) == example
    for width in (320, 390, 1280):
        p.set_viewport_size({"width": width, "height": 844})
        assert p.evaluate("document.documentElement.scrollWidth <= innerWidth")
        assert panel.locator("sup.sw-power").nth(1).evaluate(
            "el => parseFloat(getComputedStyle(el).fontSize) < parseFloat(getComputedStyle(el.parentElement).fontSize)")
        if width == 390:
            app.shot("example")
    p.set_viewport_size({"width": 390, "height": 844})
    # Use actual DOM boundaries on both sides of the two typeset components.
    copied = panel.locator("p").first.evaluate("""(line) => {
        const first = line.firstChild, last = line.lastChild;
        const r = document.createRange();
        r.setStart(first, first.textContent.indexOf('Σ'));
        r.setEnd(last, last.textContent.indexOf('/√n') + 3);
        const selection = window.getSelection();
        selection.removeAllRanges();
        selection.addRange(r);
        line.dispatchEvent(new PointerEvent('pointerup', { bubbles: true }));
        return selection.toString();
    }""")
    assert copied == phrase, repr(copied)
    app.hit("只问选中文字")
    expect(p.get_by_role("dialog", name="问这一步").locator("blockquote")).to_have_text(phrase)
    app.shot("quote")
    checkpoint("Two superscripts, source offsets and selected text agree in the local question preview")
    p.get_by_role("dialog", name="问这一步").get_by_role("button", name="关闭").click()
    p.locator(".cue-terms").get_by_role("button", name="n−1", exact=True).click()
    app.field("回忆原词").fill("n1")
    app.hit("核对这次回忆")
    app.see("这次没对上")
    app.hit("只练这个词")
    app.field("回忆原词").fill("n-1")
    app.hit("核对这次回忆")
    app.see("原词一致")
    app.see("同日重答 1 次，跨日首答 0 次")
    p.reload()
    app.see("原词一致")
    app.see("未用提示写对 1 / 2")
    app.see("同日重答 1 次，跨日首答 0 次")
    checkpoint("A dropped sign fails, the keyboard minus matches and both attempts survive reload")
