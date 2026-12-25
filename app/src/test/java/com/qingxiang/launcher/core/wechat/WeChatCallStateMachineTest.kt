package com.qingxiang.launcher.core.wechat

import com.qingxiang.launcher.data.db.CallActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeChatCallStateMachineTest {

    private val wechatPkg = "com.tencent.mm"

    @Test
    fun `completes video call via recent chat list and does not collapse plus panel before dialog appears`() {
        val sm = WeChatCallStateMachine()
        sm.start(
            WeChatCallRequest(
                displayName = "大儿子",
                primaryWeChatName = "张小明",
                callType = CallActionType.WECHAT_VIDEO,
                startedAtMs = 1_000L
            )
        )

        // Step 1: Recent chats screen
        val recentScreen = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 1, contentDescription = "搜索", clickable = true),
                UiNodeSnapshot(id = 2, text = "张小明", clickable = true)
            )
        )
        val cmd1 = sm.onScreenUpdated(recentScreen, 1_500L)
        assertEquals(2, (cmd1 as WeChatAutomationCommand.ClickNode).nodeId)

        // Step 2: Inside chat room with 张小明 -> click "+"
        val chatScreen = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 10, text = "张小明"),
                UiNodeSnapshot(id = 11, contentDescription = "更多功能按钮，已折叠", clickable = true)
            )
        )
        val cmd2 = sm.onScreenUpdated(chatScreen, 2_000L)
        assertEquals(11, (cmd2 as WeChatAutomationCommand.ClickNode).nodeId)

        // Step 3: "+" panel expanded -> click "视频通话"
        val panelScreen = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 10, text = "张小明"),
                UiNodeSnapshot(id = 11, contentDescription = "更多功能按钮", clickable = true),
                UiNodeSnapshot(id = 12, text = "视频通话", clickable = true)
            )
        )
        val cmd3 = sm.onScreenUpdated(panelScreen, 2_500L)
        assertEquals(12, (cmd3 as WeChatAutomationCommand.ClickNode).nodeId)

        // Regression test (P0-7): intermediate event before confirm dialog renders MUST Wait, NOT re-click plusNode!
        val intermediateCmd = sm.onScreenUpdated(panelScreen, 2_700L)
        assertEquals(WeChatAutomationCommand.Wait, intermediateCmd)

        // Step 4: Confirm dialog showing both 视频通话 & 语音通话 -> clicks 视频通话 & finishes
        val dialogScreen = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 20, text = "视频通话", clickable = true),
                UiNodeSnapshot(id = 21, text = "语音通话", clickable = true)
            )
        )
        val cmd4 = sm.onScreenUpdated(dialogScreen, 3_000L)
        assertEquals(20, (cmd4 as WeChatAutomationCommand.ClickNode).nodeId)
        assertEquals(WeChatCallStage.COMPLETED, sm.stage)
    }

    @Test
    fun `recovers cleanly when WeChat opens inside a different contact chat room`() {
        val sm = WeChatCallStateMachine()
        sm.start(
            WeChatCallRequest(
                displayName = "大儿子",
                primaryWeChatName = "张小明",
                callType = CallActionType.WECHAT_VIDEO,
                startedAtMs = 1_000L
            )
        )

        val wrongChatRoom = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "陌生群聊"),
                UiNodeSnapshot(id = 2, contentDescription = "更多功能按钮，已折叠", clickable = true)
            )
        )
        val backCmd = sm.onScreenUpdated(wrongChatRoom, 1_500L)
        assertTrue(backCmd is WeChatAutomationCommand.PerformBack)

        val chatList = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 3, text = "张小明", clickable = true)
            )
        )
        val openTarget = sm.onScreenUpdated(chatList, 2_200L)
        assertEquals(3, (openTarget as WeChatAutomationCommand.ClickNode).nodeId)
    }

    @Test
    fun `falls back to search and backup WeChat name when primary is not found`() {
        val sm = WeChatCallStateMachine()
        sm.start(
            WeChatCallRequest(
                displayName = "大儿子",
                primaryWeChatName = "张小明",
                backupWeChatName = "Ming",
                callType = CallActionType.WECHAT_VOICE,
                startedAtMs = 1_000L
            )
        )

        val mainScreen = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 1, contentDescription = "搜索", clickable = true),
                UiNodeSnapshot(id = 2, text = "文件传输助手", clickable = true)
            )
        )
        assertEquals(1, (sm.onScreenUpdated(mainScreen, 1_500L) as WeChatAutomationCommand.ClickNode).nodeId)

        val emptySearch = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 5, className = "android.widget.EditText", editable = true, text = "")
            )
        )
        assertEquals("张小明", (sm.onScreenUpdated(emptySearch, 2_000L) as WeChatAutomationCommand.InputText).text)

        val noMatchSearch = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 5, className = "android.widget.EditText", editable = true, text = "张小明")
            )
        )
        assertEquals("Ming", (sm.onScreenUpdated(noMatchSearch, 5_000L) as WeChatAutomationCommand.InputText).text)

        val matchedSearch = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 5, className = "android.widget.EditText", editable = true, text = "Ming"),
                UiNodeSnapshot(id = 6, text = "Ming", clickable = true)
            )
        )
        assertEquals(6, (sm.onScreenUpdated(matchedSearch, 5_500L) as WeChatAutomationCommand.ClickNode).nodeId)
    }

    @Test
    fun `triggers timeout circuit breaker after callTimeoutMs`() {
        val sm = WeChatCallStateMachine(WeChatRuleConfig(callTimeoutMs = 10_000L))
        sm.start(
            WeChatCallRequest(
                displayName = "闺女",
                primaryWeChatName = "张小红",
                callType = CallActionType.WECHAT_VIDEO,
                startedAtMs = 1_000L
            )
        )

        val nonWeChat = UiScreenSnapshot(packageName = "com.other.app", nodes = emptyList())
        assertTrue(sm.onScreenUpdated(nonWeChat, 5_000L) is WeChatAutomationCommand.Wait)

        val timedOut = sm.onScreenUpdated(nonWeChat, 12_000L)
        assertTrue(timedOut is WeChatAutomationCommand.Failed)
        assertEquals(WeChatCallStage.FAILED, sm.stage)
    }
}
