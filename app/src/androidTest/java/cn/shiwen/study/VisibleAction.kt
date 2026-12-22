package cn.shiwen.study

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeContentTestRule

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
    if (!ready()) {
        node.performScrollTo()
        waitForIdle()
        if (!ready()) node.performScrollTo()
    }
    waitForIdle()
    check(ready()) {
        "Unavailable tap target: $label at ${node.getBoundsInRoot()} with full bounds ${node.getUnclippedBoundsInRoot()}"
    }
    node.assertIsDisplayed().assertIsEnabled().performClick()
    waitForIdle()
}
