package com.qingxiang.launcher.core.wechat

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Configurable semantic selectors for WeChat UI automation.
 * Can be updated via JSON in Admin Console when WeChat updates its UI text/descriptions.
 */
@Serializable
data class WeChatRuleConfig(
    val wechatPackage: String = "com.tencent.mm",
    val mainChatTabTokens: List<String> = listOf("微信", "Chats"),
    val searchButtonTokens: List<String> = listOf("搜索", "Search"),
    val searchInputClassNames: List<String> = listOf("android.widget.EditText"),
    val moreFunctionsTokens: List<String> = listOf("更多功能按钮，已折叠", "更多功能按钮", "更多功能", "More functions"),
    val videoCallMenuTokens: List<String> = listOf("视频通话", "Video Call"),
    val confirmVideoTokens: List<String> = listOf("视频通话", "Video Call"),
    val confirmVoiceTokens: List<String> = listOf("语音通话", "Voice Call"),
    val profileCallTokens: List<String> = listOf("音视频通话", "Voice or Video Call"),
    val profileSendMessageTokens: List<String> = listOf("发消息", "Messages"),
    val wechatIdResultPrefixes: List<String> = listOf("微信号:", "微信号：", "WeChat ID:", "WeChat ID："),
    val searchNonContactBlacklist: List<String> = listOf(
        "查找微信号",
        "查找手机/QQ号",
        "搜一搜",
        "搜索网络结果",
        "网络查找",
        "添加朋友",
        "Search WeChat ID",
        "Look up"
    ),
    val messageInputTokens: List<String> = listOf("发送", "按住 说话", "切换到按住说话", "切换到键盘", "表情"),
    val incomingCallTokens: List<String> = listOf(
        "邀请你视频通话",
        "邀请你语音通话",
        "邀请你进行视频通话",
        "邀请你进行语音通话",
        "向你发起了视频通话",
        "向你发起了语音通话"
    ),
    val callTimeoutMs: Long = 18_000L
) {
    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            encodeDefaults = true
        }

        fun fromJsonOrDefault(raw: String?): WeChatRuleConfig {
            if (raw.isNullOrBlank()) return WeChatRuleConfig()
            return runCatching { json.decodeFromString<WeChatRuleConfig>(raw) }
                .getOrDefault(WeChatRuleConfig())
        }

        fun validateJson(raw: String): Result<WeChatRuleConfig> = runCatching {
            json.decodeFromString<WeChatRuleConfig>(raw)
        }

        fun toJson(config: WeChatRuleConfig): String = json.encodeToString(config)
    }
}
