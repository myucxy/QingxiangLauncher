package com.qingxiang.launcher.core.guard.root

object ProtectedPackages {

    private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")
    private val COMPONENT_NAME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_.]*/\\.?[a-zA-Z0-9_.$]+$")
    private val DNS_HOSTNAME_REGEX =
        Regex("^[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(\\.[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)+$")

    /**
     * Core system, permission, security-center, IME, TTS, and communication packages
     * that MUST NEVER be frozen or hidden to prevent bootloops or breaking calls/WeChat/settings.
     */
    val CRITICAL_SYSTEM_PACKAGES: Set<String> = setOf(
        "android",
        "com.android.systemui",
        "com.android.launcher3",
        "com.android.emergency",
        "com.google.android.apps.safetyhub",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.incallui",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.oplus.dialer",
        "com.coloros.dialer",
        "com.oneplus.dialer",
        "com.oplus.incallui",
        "com.vivo.dialer",
        "com.bbk.dialer",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.samsung.android.app.telephonyui",
        "com.android.contacts",
        "com.google.android.contacts",
        "com.huawei.contacts",
        "com.hihonor.contacts",
        "com.android.mms",
        "com.android.messaging",
        "com.google.android.apps.messaging",
        "com.android.settings",
        "com.android.webview",
        "com.google.android.webview",
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.miui.securitycenter",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.vivo.permissionmanager",
        "com.iqoo.secure",
        "com.android.providers.telephony",
        "com.android.providers.contacts",
        "com.android.providers.settings",
        "com.android.inputmethod.latin",
        "com.google.android.inputmethod.latin",
        "com.sohu.inputmethod.sogou",
        "com.sohu.inputmethod.sogou.xiaomi",
        "com.baidu.input",
        "com.baidu.input_mi",
        "com.iflytek.inputmethod",
        "com.tencent.wetype",
        "com.google.android.tts",
        "com.k2fsa.sherpa.onnx.tts.engine",
        "com.iflytek.speechsuite",
        "com.xiaomi.mibrain.speech",
        "com.tencent.mm",
        "com.qingxiang.launcher"
    )

    data class RiskAppCandidate(
        val packageName: String,
        val label: String,
        val category: String
    )

    /**
     * Common preinstalled app stores, quick-app engines, and ad-heavy browsers across
     * Xiaomi, OPPO/OnePlus/Realme, vivo/iQOO, and generic Android devices.
     */
    val COMMON_AD_RISK_PACKAGES: List<RiskAppCandidate> = listOf(
        // Xiaomi / Redmi
        RiskAppCandidate("com.xiaomi.market", "小米应用商店", "应用商店"),
        RiskAppCandidate("com.miui.hybrid", "小米快应用服务框架", "快应用"),
        RiskAppCandidate("com.android.browser", "系统自带浏览器", "浏览器"),
        RiskAppCandidate("com.xiaomi.gamecenter", "小米游戏中心", "游戏推广"),
        RiskAppCandidate("com.miui.analytics", "小米系统广告组件", "广告服务"),
        RiskAppCandidate("com.miui.msa.global", "MIUI 系统广告服务", "广告服务"),
        // OPPO / OnePlus / Realme (ColorOS)
        RiskAppCandidate("com.heytap.market", "OPPO 软件商店", "应用商店"),
        RiskAppCandidate("com.nearme.instant.platform", "OPPO 快应用中心", "快应用"),
        RiskAppCandidate("com.heytap.browser", "OPPO 浏览器", "浏览器"),
        RiskAppCandidate("com.nearme.gamecenter", "OPPO 游戏中心", "游戏推广"),
        // vivo / iQOO (OriginOS)
        RiskAppCandidate("com.bbk.appstore", "vivo 应用商店", "应用商店"),
        RiskAppCandidate("com.vivo.appstore", "vivo 软件商店", "应用商店"),
        RiskAppCandidate("com.vivo.hybrid", "vivo 快应用", "快应用"),
        RiskAppCandidate("com.vivo.browser", "vivo 浏览器", "浏览器"),
        RiskAppCandidate("com.vivo.game", "vivo 游戏中心", "游戏推广"),
        // LunarisAOSP / AOSP / LineageOS / GApps
        RiskAppCandidate("com.android.vending", "Google Play 商店", "应用商店"),
        RiskAppCandidate("com.android.chrome", "Chrome 浏览器", "浏览器"),
        RiskAppCandidate("org.lineageos.jelly", "AOSP / Lineage 浏览器", "浏览器"),
        RiskAppCandidate("org.chromium.webview_shell", "WebView 浏览器", "浏览器"),
        // Common 3rd-party / other Chinese app stores
        RiskAppCandidate("com.tencent.android.qqdownloader", "应用宝", "应用商店"),
        RiskAppCandidate("com.wandoujia.phoenix2", "豌豆荚", "应用商店"),
        RiskAppCandidate("com.qihoo.appstore", "360 手机助手", "应用商店"),
        RiskAppCandidate("com.baidu.appsearch", "百度手机助手", "应用商店"),
        RiskAppCandidate("com.huawei.appmarket", "华为应用市场", "应用商店"),
        RiskAppCandidate("com.hihonor.appmarket", "荣耀应用市场", "应用商店")
    )

    fun isValidPackageName(packageName: String): Boolean {
        return packageName.length <= 180 && PACKAGE_NAME_REGEX.matches(packageName)
    }

    fun isValidComponentToken(token: String): Boolean {
        return token.length <= 260 && COMPONENT_NAME_REGEX.matches(token)
    }

    fun isValidDnsHostname(host: String): Boolean {
        return host.length <= 253 && DNS_HOSTNAME_REGEX.matches(host)
    }

    fun isProtectedFromFreeze(packageName: String): Boolean {
        return packageName in CRITICAL_SYSTEM_PACKAGES ||
            packageName.startsWith("com.android.providers.")
    }
}
