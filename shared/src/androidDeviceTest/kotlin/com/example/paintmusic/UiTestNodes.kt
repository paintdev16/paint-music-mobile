package com.example.paintmusic

import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry

internal fun awaitNode(label: String, matches: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    val deadline = SystemClock.uptimeMillis() + 20_000
    while (SystemClock.uptimeMillis() < deadline) {
        // A tab may keep its node ID while its selected state and available actions change.
        if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
        val root = automation.rootInActiveWindow
        if (root != null) {
            val nodes = ArrayDeque<AccessibilityNodeInfo>()
            nodes.add(root)
            while (nodes.isNotEmpty()) {
                val node = nodes.removeFirst()
                if (matches(node)) return node
                repeat(node.childCount) { node.getChild(it)?.let(nodes::add) }
            }
        }
        SystemClock.sleep(80)
    }
    error("Missing UI state: $label")
}
