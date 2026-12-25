# 清享桌面（Qingxiang Launcher）产品化架构与开发规格书

## 1. 产品定义

- **应用名称**：清享桌面（Qingxiang Launcher）
- **应用包名**：`com.qingxiang.launcher`
- **产品定位**：面向中国家庭长辈的**零广告、纯本地、防误触、防非法安装**适老化安卓桌面启动器与安全守护系统。
- **支持系统**：Android 10+（`minSdk = 29`，`targetSdk = 34`，`compileSdk = 34`），重点适配小米（MIUI/HyperOS）、OPPO/一加/真我（ColorOS）、vivo/iQOO（OriginOS）及原生安卓。
- **隐私红线**：零商业广告、零统计埋点、零云端上传通讯录/通话记录，全部配置与日志均保存在本机私有目录。

---

## 2. 产品化核心需求清单（复核定版）

### 2.1 极简大字白名单桌面（Home Launcher）
- **固定白名单展示**：仅显示子女在管理后台勾选的应用与亲友卡片，彻底移除“所有应用抽屉”入口，防止误入系统设置或广告软件。
- **适老化交互标准**：
  - 字体三档调节（大 / 超大 / 特大）+ 高对比度主题（暖白高对比 / 深黑高对比）；
  - 核心交互热区 ≥ 72dp；全局 **800ms 点击防抖节流**，避免手抖连点触发重复拨号；
  - 禁止桌面长按卸载、拖拽打乱布局、屏蔽主屏返回键退出。
- **顶部信息栏**：超大时钟、公历/星期/农历、电量（低电量视觉+语音提示）、Wi-Fi/移动网络状态；点击时间区朗读当前时间日期。
- **首次装机向导**：首次启动自动引导子女设置 6 位管理 PIN 码 + 备用恢复码、添加首批亲友与白名单应用、完成权限体检后锁定进入老人模式。

### 2.2 亲友大头像卡片 & 微信/电话直呼
- **称呼与微信查找解耦**：
  - `displayName`：桌面展示和语音播报称呼（如“大儿子”“闺女”），支持随时修改；
  - `wechatSearchName` & `wechatBackupName`：微信备注名/昵称（支持主备双名称，改桌面称呼不影响精准定位）；
  - `phoneNumber`：直拨普通电话号码（支持格式化与归一化）；
  - `avatarPath`：从相册选图或拍照裁剪，压缩持久化至 App 私有目录 `filesDir/avatars/`，不依赖系统相册原图；自带高对比度默认文字头像。
- **呼叫模式**：支持整卡一键直呼（防误触）或双大按钮模式（微信视频 + 普通电话/微信语音），呼叫中弹出全屏大字状态提示浮层防止连点。
- **微信多路径语义状态机（Accessibility）**：
  - 路径顺序：启动微信 → 识别当前聊天页 → 最近会话匹配 → 顶部搜索输入 `wechatSearchName`（失败切备选名）→ 进入聊天 → 点击“+” → 点击“视频通话” → 选择视频/语音通话；
  - 控件特征抽离为可配置 JSON 规则（支持后台更新应对微信改版）；
  - **12 秒超时熔断** + 异常自动重置状态机并语音提示。

### 2.3 语音播报系统（TTS 点击播报 + 电话/微信来电播报）
- **独立可配置开关**：
  1. 语音播报总开关
  2. 点击亲友卡片 / 应用图标朗读开关
  3. 点击顶部时间栏朗读开关
  4. **普通电话来电语音播报开关**（含陌生号码防诈骗播报开关）
  5. **微信语音/视频来电语音播报开关**
  6. 语速调节（慢/中/快）+ 夜间勿扰时段（如 22:00–07:00 免打扰）+ 播报试听按钮
- **体验保障**：
  - 来电号码/微信通知优先匹配亲友表 `displayName`（兜底系统通讯录姓名）；
  - 响铃期循环播报，**接听或挂断瞬间立刻停止播报**，绝不干扰正常通话；
  - 合理申请短时音频焦点（Duck 铃声），并在体检页检测系统中文 TTS 引擎是否可用。

### 2.4 三级防护体系（无障碍 + Device Owner + Root）
统一由 `GuardCoordinator` 探测并协同管理，支持**限时维护模式（默认 10 分钟，跨重启持久化自动重锁）**与**拦截日志审计**：

1. **Level 1 无障碍防护（免电脑通用）**：
   - 拦截小米（`com.miui.packageinstaller`）、OPPO/一加/真我（`com.oplus.appdetail`、`com.coloros.safecenter`）、vivo/iQOO（`com.bbk.appstore`、`com.vivo.appstore`）、原生安卓安装器；
   - 拦截浏览器/微信内“立即下载 / 安全下载 / 高速下载 / 允许安装”诱导弹窗；
   - 内置可扩展开屏广告跳过与弹窗关闭规则引擎（含严格白名单保护：绝不误关通话/微信视频/本桌面管理页）。
2. **Level 2 Device Owner（ADB 激活 DPC）**：
   - `AnxiangDeviceAdminReceiver` + `DevicePolicyManager`：
     - `DISALLOW_INSTALL_APPS`
     - `DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY`
     - `DISALLOW_UNINSTALL_APPS`
     - `setApplicationHidden()` / `setPackagesSuspended()` 冻结自带广告应用商店、快应用、预装浏览器；
   - 维护模式期间自动临时解除安装限制，倒计时结束后（含重启恢复）自动重锁。
3. **Level 3 Root 超级防护（`su` / Magisk / KernelSU）**：
   - 严格命令白名单与包名格式校验，防止命令注入；
   - 内置**系统关键包名防误冻保护名单**（禁止冻结 SystemUI、电话、微信、输入法、本桌面等，防止变砖）；
   - 静默批量冻结广告源与安装器（`pm disable-user --user 0`），维护模式自动解冻；
   - 一键写入无障碍与通知监听白名单、加入电池优化白名单、强制设本应用为默认桌面，根治国产 ROM 杀后台；
   - 一键启用/还原系统加密私人 DNS（如 `dns.adguard-dns.com`）实现全机网络层广告过滤。

### 2.5 管理安全与配置迁移
- **隐蔽入口**：主屏连续点击顶部时间区域 5 次弹出 6 位 PIN 码键盘；PIN 码使用 PBKDF2 / SHA-256 + 随机盐存储。
- **防锁死兜底**：设置 PIN 码时同步生成/设置恢复口令；支持通过备用恢复口令重设 PIN 码。
- **配置导出/导入**：支持将亲友配置（不含敏感哈希）、白名单应用、TTS 与规则配置导出为 JSON 文件并一键导入。

---

## 3. 工程模块结构

```text
app/src/main/java/com/qingxiang/launcher/
├── QingxiangApp.kt                     # Application 单例依赖装配（DI 容器）
├── MainActivity.kt                     # 单 Activity Compose 宿主（拦截主屏返回键）
├── data/
│   ├── db/                             # Room 数据库、Entity、DAO
│   ├── prefs/                          # DataStore 设置、PIN 安全存储、维护模式状态
│   ├── repo/                           # ContactRepository, AppRepository, GuardRepository, BackupManager
│   └── avatar/                         # AvatarStorageManager（本地裁剪压缩持久化）
├── core/
│   ├── tts/                            # TtsManager（点击播报、来电循环播报、夜间勿扰、引擎检测）
│   ├── wechat/                         # WeChatCallStateMachine, WeChatRuleConfig
│   ├── call/                           # PhoneDialer, IncomingCallMonitor, WeChatCallNotificationListener, CallerNameResolver
│   ├── accessibility/                  # QingxiangAccessibilityService（统一调度：微信直呼 + 广告/安装拦截 + 微信来电检测）
│   ├── guard/
│   │   ├── GuardCoordinator.kt         # 三级防护状态探测与统一调度
│   │   ├── GuardTier.kt                # PrivilegeTier & MaintenanceScheduler (WorkManager + BootReceiver)
│   │   ├── dpc/                        # QingxiangDeviceAdminReceiver, DpcPolicyController
│   │   ├── root/                       # RootShellExecutor, RootPolicyController, ProtectedPackages
│   │   └── rules/                      # GuardRuleEngine, DefaultGuardRules（小米/OPPO/vivo/原生）
│   └── rom/                            # RomDetector & 国产 ROM 权限直达跳转工具
└── ui/
    ├── theme/                          # 适老化高对比度配色与 3 档字号体系
    ├── setup/                          # 首次装机子女引导向导
    ├── home/                           # 老人主桌面（时间栏、亲友大卡片、白名单应用网格、呼叫遮罩）
    └── admin/                          # PIN 解锁 + 子女管理后台（亲友/白名单/语音/防护/日志/体检/备份）
```

---

## 4. 质量门禁与测试验收标准

1. **核心逻辑单元测试（JUnit 4 + Coroutines Test）**：
   - 微信直呼状态机全路径与超时/备选名回退测试；
   - 三级防护拦截规则引擎（小米/OPPO/vivo/原生安装器、诱导下载弹窗、白名单防误杀、维护模式放行）；
   - 来电称呼解析器（手机号归一化 `+86`/空格、亲友优先映射、微信通知解析与称呼映射、夜间勿扰时间窗跨午夜计算）；
   - Root 安全校验（非法包名防命令注入、核心系统包防误冻拦截）；
   - PIN 码加盐哈希与恢复码校验、配置 JSON 导出/导入往返一致性测试。
2. **真机构建与静态检查**：
   - `./gradlew testDebugUnitTest` 100% 通过；
   - `./gradlew lintDebug` 无 Error 级问题；
   - `./gradlew assembleDebug` 成功产出可安装 APK；
   - 内置 `.github/workflows/android-build.yml` 支持云端自动编译。
3. **系统化 Code Review**：
   - 完成后逐模块审查：安全性（PIN/Root 命令注入/DPC 越权）、内存泄漏与协程生命周期、无障碍性能与误触边界、国产 ROM 兼容性、异常处理与恢复路径，输出 Review 报告并全部修复验证。
