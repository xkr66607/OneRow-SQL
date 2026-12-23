package cn.shiwen.study

import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import cn.shiwen.core.InkBook

// A newly shown keyboard or dismissed dialog can move a control between lookup and tap.
// Scroll the same control into the user's viewport, then verify that its centre is reachable.
internal fun ComposeContentTestRule.tapVisible(node: SemanticsNodeInteraction, label: String) {
    waitForIdle()
    fun ready(): Boolean {
        if (!node.isDisplayed()) return false
        val bounds = node.getUnclippedBoundsInRoot()
        val clipped = node.getBoundsInRoot()
        val x = (bounds.left + bounds.right) / 2
        val y = (bounds.top + bounds.bottom) / 2
        return x > clipped.left && x < clipped.right && y > clipped.top && y < clipped.bottom
    }
    // A fixed footer moves with the keyboard but has no scroll parent.
    if (!ready() && hasAnyAncestor(hasScrollAction()).matches(node.fetchSemanticsNode())) {
        node.performScrollTo()
        waitForIdle()
        if (!ready()) node.performScrollTo()
    }
    if (!ready()) waitUntil(timeoutMillis = 4000) { ready() }
    waitForIdle()
    check(ready()) {
        "Unavailable tap target: $label at ${node.getBoundsInRoot()} with full bounds ${node.getUnclippedBoundsInRoot()}"
    }
    node.assertIsDisplayed().assertIsEnabled().performClick()
    waitForIdle()
}

// Switching modes can replace the comparison panel and move the action a full screen.
// Require a settled, visible button and a saved draft before sending exactly one tap.
internal fun ComposeContentTestRule.toggleComparison(label: String, ignore: Boolean, book: () -> InkBook) {
    val before = book()
    val row = checkNotNull(before.active)
    val pair = before.pairKey(row)
    check(pair.isNotBlank() && row.ignored == if (ignore) "" else pair)
    val button = onNode(hasText(label) and hasClickAction() and isEnabled())
    val saved = onAllNodes(hasText("已存本机"))
    waitUntil(12000) { saved.fetchSemanticsNodes().isNotEmpty() }
    button.performScrollTo()
    waitForIdle()
    var bounds = button.getUnclippedBoundsInRoot()
    var since = SystemClock.elapsedRealtime()
    waitUntil(4000) {
        val next = button.getUnclippedBoundsInRoot()
        if (bounds != next || !button.isDisplayed()) {
            bounds = next
            since = SystemClock.elapsedRealtime()
        }
        SystemClock.elapsedRealtime() - since >= 100
    }
    tapVisible(button, label)
    val expected = if (ignore) pair else ""
    try {
        waitUntil(12000) {
            val now = book()
            now.active?.let {
                it.id == row.id && now.pairKey(it) == pair && it.ignored == expected
            } == true && saved.fetchSemanticsNodes().isNotEmpty()
        }
    } catch (t: ComposeTimeoutException) {
        val now = book()
        val active = now.active
        val unsaved = onAllNodes(hasText("请核对未保存的修改")).fetchSemanticsNodes().isNotEmpty()
        throw AssertionError(
            "$label at $bounds: sameRow=${active?.id == row.id}, " +
                "samePair=${active != null && now.pairKey(active) == pair}, " +
                "ignored=${active?.ignored?.isNotEmpty()}, unsaved=$unsaved",
            t,
        )
    }
}
