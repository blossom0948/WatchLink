package dev.watchlink.app

import android.Manifest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityUiTest {
    @get:Rule(order = 0)
    val bluetoothPermissions = GrantPermissionRule.grant(
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_ADVERTISE,
    )

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun openHome() {
        val skip = composeRule.onAllNodesWithText("건너뛰기").fetchSemanticsNodes()
        if (skip.isNotEmpty()) composeRule.onNodeWithText("건너뛰기").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("watch-connection-status").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun homeShowsWatchArtworkAndActualConnectionState() {
        openHome()
        composeRule.onNodeWithTag("watch-connection-status").assertIsDisplayed()
        composeRule.onNodeWithText("배터리 · —").assertIsDisplayed()
        val connectionActions = listOf("워치 연결하기", "Bluetooth 권한 허용", "Bluetooth 켜기", "워치 찾기", "코드가 같아요")
        assertTrue(connectionActions.any { composeRule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() })
    }

    @Test
    fun homeShowsOnlyPrimaryFeatureRoutes() {
        openHome()
        composeRule.onNodeWithTag("home-primary-actions").performScrollTo().assertIsDisplayed()
        listOf("알림", "건강 기록", "전화", "외형과 페이스").forEach { label ->
            composeRule.onNodeWithText(label).assertIsDisplayed()
        }
        listOf("외출 네트워크", "음악", "기기 찾기", "사용 방법").forEach { label ->
            assertTrue(composeRule.onAllNodesWithText(label).fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun setupRouteIsOneSimpleConnectionPage() {
        openHome()
        composeRule.onNodeWithContentDescription("설정").performClick()
        composeRule.onNodeWithText("워치 연결").performScrollTo().performClick()
        composeRule.onNodeWithTag("watch-connection-setup").assertIsDisplayed()
        composeRule.onNodeWithText("외출 연결 옵션").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("이전 화면").performClick()
        composeRule.onNodeWithText("앱 외형").assertIsDisplayed()
    }

    @Test
    fun tutorialCanBeReopenedAndSkippedWithoutChangingPeerState() {
        openHome()
        composeRule.onNodeWithContentDescription("설정").performClick()
        composeRule.onNodeWithText("사용 방법").performScrollTo().performClick()
        composeRule.onNodeWithText("3장 사용 안내 다시 보기").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ECHO WATCH").assertIsDisplayed()
        composeRule.onNodeWithText("ECHO WATCH").assertIsDisplayed()
        composeRule.onNodeWithText("건너뛰기").assertIsDisplayed()
        composeRule.onNodeWithText("건너뛰기").performClick()
        composeRule.onNodeWithTag("watch-connection-status").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settingsExposeEchoPodsAndMaterialDesignModes() {
        openHome()
        composeRule.onNodeWithContentDescription("설정").performClick()
        composeRule.onNodeWithText("제품군 디자인").assertIsDisplayed()
        composeRule.onNodeWithText("iOS").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Android").fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithTag("settings-advanced-toggle").performScrollTo().performClick()
        composeRule.onNodeWithText("새 버전 확인").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun featureStatusHasItsOwnTabAndReadableLegend() {
        openHome()
        composeRule.onNodeWithTag("primary-tab-discover").performClick()
        composeRule.onNodeWithTag("feature-status-summary").assertIsDisplayed()
        composeRule.onNodeWithTag("feature-status-legend").assertIsDisplayed()
        composeRule.onNodeWithText("83개 표시").assertIsDisplayed()
        composeRule.onNodeWithTag("feature-status-list").assertIsDisplayed()
        composeRule.onNodeWithTag("feature-LINK01").performScrollTo().performClick()
        composeRule.onNodeWithText("필요 조건").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun featureListOpensTheMusicControlPage() {
        openHome()
        composeRule.onNodeWithTag("primary-tab-gallery").performClick()
        composeRule.onNodeWithText("음악", substring = false).performScrollTo().performClick()
        composeRule.onNodeWithText("지금 재생 중").assertIsDisplayed()
    }
}
