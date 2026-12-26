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

    @Test
    fun `dials via immutable WeChat ID even when contact changed nickname and ignores lookup rows`() {
        val sm = WeChatCallStateMachine()
        sm.start(
            WeChatCallRequest(
                displayName = "大儿子",
                wechatId = "zhangsan_88",
                primaryWeChatName = "",
                callType = CallActionType.WECHAT_VIDEO,
                startedAtMs = 1_000L
            )
        )

        // Step 1: Main list has no matching name -> clicks Search
        val mainScreen = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 1, contentDescription = "搜索", clickable = true),
                UiNodeSnapshot(id = 2, text = "阳光大男孩", clickable = true) // Changed nickname!
            )
        )
        assertEquals(1, (sm.onScreenUpdated(mainScreen, 1_500L) as WeChatAutomationCommand.ClickNode).nodeId)

        // Step 2: Search page -> inputs immutable WeChat ID
        val emptySearch = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 5, className = "android.widget.EditText", editable = true, text = "")
            )
        )
        val inputCmd = sm.onScreenUpdated(emptySearch, 2_000L) as WeChatAutomationCommand.InputText
        assertEquals("zhangsan_88", inputCmd.text)

        // Step 3: Search results contain BOTH blacklisted "查找微信号" / "搜一搜" AND real local friend "微信号: zhangsan_88"
        val searchResults = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 5, className = "android.widget.EditText", editable = true, text = "zhangsan_88"),
                UiNodeSnapshot(id = 6, text = "查找微信号: zhangsan_88", clickable = true),
                UiNodeSnapshot(id = 7, text = "搜一搜 zhangsan_88", clickable = true),
                UiNodeSnapshot(id = 8, text = "阳光大男孩", clickable = false),
                UiNodeSnapshot(id = 9, text = "微信号: zhangsan_88", clickable = true)
            )
        )
        val pickCmd = sm.onScreenUpdated(searchResults, 2_500L) as WeChatAutomationCommand.ClickNode
        assertEquals(9, pickCmd.nodeId)

        // Step 4: Enters chat room whose title is the NEW nickname "阳光大男孩" (NOT wechatId!)
        // Must NOT back out — must proceed straight to clicking "+" -> "视频通话" -> confirm!
        val chatRoomChangedNickname = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 10, text = "阳光大男孩"),
                UiNodeSnapshot(id = 11, contentDescription = "更多功能按钮，已折叠", clickable = true)
            )
        )
        val plusCmd = sm.onScreenUpdated(chatRoomChangedNickname, 3_000L) as WeChatAutomationCommand.ClickNode
        assertEquals(11, plusCmd.nodeId)

        val panelScreen = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 10, text = "阳光大男孩"),
                UiNodeSnapshot(id = 11, contentDescription = "更多功能按钮", clickable = true),
                UiNodeSnapshot(id = 12, text = "视频通话", clickable = true)
            )
        )
        assertEquals(12, (sm.onScreenUpdated(panelScreen, 3_400L) as WeChatAutomationCommand.ClickNode).nodeId)

        val confirmDialog = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 20, text = "视频通话", clickable = true),
                UiNodeSnapshot(id = 21, text = "语音通话", clickable = true)
            )
        )
        assertEquals(20, (sm.onScreenUpdated(confirmDialog, 3_800L) as WeChatAutomationCommand.ClickNode).nodeId)
        assertEquals(WeChatCallStage.COMPLETED, sm.stage)
    }

    @Test
    fun `prioritizes WeChat ID in search and falls back to nickname if WeChat ID has no match`() {
        val sm = WeChatCallStateMachine()
        sm.start(
            WeChatCallRequest(
                displayName = "闺女",
                wechatId = "xiaohong_wx",
                primaryWeChatName = "张小红",
                callType = CallActionType.WECHAT_VOICE,
                startedAtMs = 1_000L
            )
        )

        val mainScreen = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(UiNodeSnapshot(id = 1, contentDescription = "搜索", clickable = true))
        )
        assertEquals(1, (sm.onScreenUpdated(mainScreen, 1_300L) as WeChatAutomationCommand.ClickNode).nodeId)

        val searchBox = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(UiNodeSnapshot(id = 5, className = "android.widget.EditText", editable = true, text = ""))
        )
        assertEquals("xiaohong_wx", (sm.onScreenUpdated(searchBox, 1_800L) as WeChatAutomationCommand.InputText).text)

        // Only blacklisted lookup rows appear for 3 seconds -> falls back to primaryWeChatName
        val noFriendResult = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 5, className = "android.widget.EditText", editable = true, text = "xiaohong_wx"),
                UiNodeSnapshot(id = 6, text = "查找微信号: xiaohong_wx", clickable = true)
            )
        )
        assertEquals("张小红", (sm.onScreenUpdated(noFriendResult, 4_800L) as WeChatAutomationCommand.InputText).text)
    }

    @Test
    fun `supports contact profile card fast-path after verified WeChat ID click`() {
        val sm = WeChatCallStateMachine()
        sm.start(
            WeChatCallRequest(
                displayName = "大儿子",
                wechatId = "wxid_son_001",
                callType = CallActionType.WECHAT_VOICE,
                startedAtMs = 1_000L
            )
        )

        val mainScreen = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(UiNodeSnapshot(id = 1, contentDescription = "搜索", clickable = true))
        )
        sm.onScreenUpdated(mainScreen, 1_200L)

        val searchScreen = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 5, className = "android.widget.EditText", editable = true, text = "wxid_son_001"),
                UiNodeSnapshot(id = 8, text = "微信号：wxid_son_001", clickable = true)
            )
        )
        assertEquals(8, (sm.onScreenUpdated(searchScreen, 1_600L) as WeChatAutomationCommand.ClickNode).nodeId)

        val profileScreen = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 30, text = "发消息", clickable = true),
                UiNodeSnapshot(id = 31, text = "音视频通话", clickable = true)
            )
        )
        assertEquals(31, (sm.onScreenUpdated(profileScreen, 2_000L) as WeChatAutomationCommand.ClickNode).nodeId)

        val confirmDialog = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 40, text = "视频通话", clickable = true),
                UiNodeSnapshot(id = 41, text = "语音通话", clickable = true)
            )
        )
        assertEquals(41, (sm.onScreenUpdated(confirmDialog, 2_400L) as WeChatAutomationCommand.ClickNode).nodeId)
        assertEquals(WeChatCallStage.COMPLETED, sm.stage)
    }

    @Test
    fun `completes video call via pinned WeChat shortcut with settle guard and retries swallowed video tap`() {
        val sm = WeChatCallStateMachine()
        sm.start(
            WeChatCallRequest(
                displayName = "大儿子",
                launchedDirectlyToChat = true,
                callType = CallActionType.WECHAT_VIDEO,
                startedAtMs = 1_000L
            )
        )

        // During first 700ms settle window, stale previous chat room MUST Wait (never misdial wrong person!)
        val staleOldChat = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 1, text = "陌生群聊"),
                UiNodeSnapshot(id = 2, contentDescription = "更多功能按钮，已折叠", clickable = true)
            )
        )
        assertEquals(WeChatAutomationCommand.Wait, sm.onScreenUpdated(staleOldChat, 1_300L))

        // Transient LauncherUI splash during shortcut trampoline MUST Wait (must NOT click Search!)
        val transientLauncher = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(UiNodeSnapshot(id = 3, contentDescription = "搜索", clickable = true))
        )
        assertEquals(WeChatAutomationCommand.Wait, sm.onScreenUpdated(transientLauncher, 1_600L))

        // After settle window (>= 700ms), target shortcut chat room appears -> clicks "+"
        val chatRoom = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 10, text = "阳光大男孩（已改昵称）"),
                UiNodeSnapshot(id = 11, contentDescription = "更多功能按钮，已折叠", clickable = true)
            )
        )
        assertEquals(11, (sm.onScreenUpdated(chatRoom, 1_900L) as WeChatAutomationCommand.ClickNode).nodeId)

        val panel = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 10, text = "阳光大男孩（已改昵称）"),
                UiNodeSnapshot(id = 11, contentDescription = "更多功能按钮", clickable = true),
                UiNodeSnapshot(id = 12, text = "视频通话", clickable = true)
            )
        )
        assertEquals(12, (sm.onScreenUpdated(panel, 2_200L) as WeChatAutomationCommand.ClickNode).nodeId)

        // Within 1.8s after clicking 视频通话 -> waits cleanly without collapsing panel
        assertEquals(WeChatAutomationCommand.Wait, sm.onScreenUpdated(panel, 3_000L))

        // If first tap was swallowed (> 1.8s later, still on panel) -> retries clicking 视频通话
        assertEquals(12, (sm.onScreenUpdated(panel, 4_200L) as WeChatAutomationCommand.ClickNode).nodeId)

        val dialog = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(
                UiNodeSnapshot(id = 20, text = "视频通话", clickable = true),
                UiNodeSnapshot(id = 21, text = "语音通话", clickable = true)
            )
        )
        assertEquals(20, (sm.onScreenUpdated(dialog, 4_600L) as WeChatAutomationCommand.ClickNode).nodeId)
        assertEquals(WeChatCallStage.COMPLETED, sm.stage)
    }

    @Test
    fun `never dispatches PerformBack or leaves shortcut stage when WeChat strips accessibility tree`() {
        val sm = WeChatCallStateMachine()
        sm.start(
            WeChatCallRequest(
                displayName = "老伴",
                primaryWeChatName = "老伴",
                launchedDirectlyToChat = true,
                callType = CallActionType.WECHAT_VIDEO,
                startedAtMs = 1_000L
            )
        )

        // WeChat 8.0.79 empty root shell (nodes=1, no text/desc/clickable/editable)
        val strippedTree = UiScreenSnapshot(
            packageName = wechatPkg,
            nodes = listOf(UiNodeSnapshot(id = 1))
        )

        // Must stay in WAITING_FOR_SHORTCUT_CHAT and return Wait even past 3.5s fallback window
        assertEquals(WeChatAutomationCommand.Wait, sm.onScreenUpdated(strippedTree, 2_000L))
        assertEquals(WeChatAutomationCommand.Wait, sm.onScreenUpdated(strippedTree, 5_000L))
        assertEquals(WeChatAutomationCommand.Wait, sm.onScreenUpdated(strippedTree, 7_000L))
        assertEquals(WeChatCallStage.WAITING_FOR_SHORTCUT_CHAT, sm.stage)
    }
}
