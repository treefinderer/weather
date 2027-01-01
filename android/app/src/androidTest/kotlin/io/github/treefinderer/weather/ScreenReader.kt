package io.github.treefinderer.weather

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.core.view.children
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry

/** Runs [body] as if a screen reader was on. */
fun withTouchExploration(compose: ComposeTestRule, body: () -> Unit) {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val automation = instrumentation.uiAutomation
    val before = automation.serviceInfo.flags
    fun touchExploration(on: Boolean) {
        automation.serviceInfo = automation.serviceInfo.apply { flags = if (on) before or AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE else before }
        val manager = instrumentation.targetContext.getSystemService(AccessibilityManager::class.java)
        compose.waitUntil(5_000) { manager.isTouchExplorationEnabled == on }
    }
    touchExploration(true)
    try {
        body()
    } finally {
        touchExploration(false)
    }
}

/** The app's screen as a screen reader has it. */
fun ActivityScenario<MainActivity>.onReadersView(body: View.() -> Unit) {
    fun composeView(view: View): View? =
        if (view is RootForTest) view else (view as? ViewGroup)?.children?.firstNotNullOfOrNull(::composeView)
    onActivity { composeView(it.window.decorView)!!.body() }
}
