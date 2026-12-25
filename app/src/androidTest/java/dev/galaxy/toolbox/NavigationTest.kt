package dev.galaxy.toolbox

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource

class NavigationTest {
    @get:Rule(order = 0) val language = TraditionalChinese()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    private fun openPage(index: Int) = rule.onNodeWithTag("navigation-page-$index").performClick()

    /** The tab in the row above; the heading of the page below it has the same name. */
    private fun category(name: String) = rule.onNode(hasText(name) and hasAnyAncestor(hasTestTag("hardware-category-tabs")))

    @Test fun launchesAndNavigates() {
        rule.onNodeWithText("目前裝置").assertIsDisplayed()
        openPage(1)
        category("處理器").assertIsDisplayed().assertIsSelected()
        category("圖形").performClick().assertIsSelected()
        category("處理器").assertIsNotSelected()
        openPage(3)
        rule.onNodeWithText("Android / API").assertIsDisplayed()
        openPage(4)
        rule.scrollToFilmAssistant().performClick()
        rule.onNodeWithText("貼膜輔助").assertIsDisplayed()
        rule.onNodeWithText("結束").performClick()
        rule.onNodeWithText("開啟貼膜輔助").assertIsDisplayed()
    }
}

/** The button is far down on the test page: the list creates it only when it comes near. */
internal fun ComposeTestRule.scrollToFilmAssistant(): SemanticsNodeInteraction {
    onNodeWithTag("app-scroll-content").performScrollToNode(hasText("開啟貼膜輔助"))
    return onNodeWithText("開啟貼膜輔助")
}

/** The tests look for these texts, whatever language the phone uses. The choice made in the app is put back afterwards. */
class TraditionalChinese : ExternalResource() {
    private val preferences = InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("display", Context.MODE_PRIVATE)
    private val usual = preferences.getString("language", null)
    override fun before() { preferences.edit().putString("language", "zh-TW").commit() }
    override fun after() { preferences.edit().putString("language", usual).commit() }
}
