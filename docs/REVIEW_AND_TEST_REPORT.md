# 清享桌面（Qingxiang Launcher）代码 Review 与测试验收报告

## 1. 代码 Review 总结（P0 / P1 / P2 全闭环）

在首次完成全部功能编码后，对全仓库 36+ 源码文件、Manifest、Gradle 配置与 ProGuard 规则执行了独立深度代码 Review，共检出并全部修复以下关键缺陷与产品盲区：

### P0 严重缺陷 / 安全风险 / 构建阻断（全部修复）
1. **启动崩溃与 Lint 错误（缺少 `ACCESS_NETWORK_STATE`）**：补充 `ACCESS_NETWORK_STATE` 权限并包裹 `runCatching`，同时改用 `NetworkCallback` 监听网络变化。
2. **Android 14 `registerReceiver` 标志位违规**：`HomeScreen` 电量与时间广播全部改为 `ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED)`。
3. **Root 模式命令注入与管道死锁风险**：
   - `RootPolicyController.applySelfProtectionAndKeepAlive()` 校验 `settings get` 返回状态，使用严格组件白名单正则过滤现有无障碍服务条目，杜绝单引号逃逸导致 `uid=0` 注入；
   - 规范化短/长组件名避免重复写入；
   - 增加 Android 10+ `cmd role add-role-holder --user 0 android.app.role.HOME`；
   - `RootShellExecutor` 改为在 `waitFor()` 前并发排空 `stdout`/`stderr`，彻底消除大输出管道死锁。
4. **Android 10–14 电话来电播报双广播误报 & 接通后继续播报竞态**：
   - 新增统一 `IncomingCallCoordinator`（原子会话版本号 + 可取消协程）；
   - 当已获 `READ_CALL_LOG` 权限时自动过滤首次无号码 `RINGING` 广播，避免把亲友误报为“陌生电话防诈骗”；
   - 接通（`OFFHOOK`）或挂断（`IDLE`）立即递增版本号取消查询并同步 `tts.stop()`；
   - `TtsManager` 初始化失败重置 `tts = null` 支持重试，并支持冷启动异步 `awaitEngineReady()`。
5. **微信来电接通后无法停止播报 & 双通道互抢**：
   - `CallerNameResolver` 新增通话中/已挂断关键词检测；`WeChatCallNotificationListener` 检测到同一通知更新为“正在视频通话中”时立刻停止播报；
   - 无障碍兜底与通知监听统一经 `IncomingCallCoordinator` 去重协调，离开微信或来电页消失即停止播报。
6. **微信一键直呼状态机折返收起“+”面板 & 死等无恢复**：
   - 修复 `CLICKING_VIDEO_ENTRY` 状态 fallthrough 误点“+”按钮收起菜单的缺陷；
   - 新增 `PerformBack` 恢复路径，当微信上次停留在他人聊天页或子页面时自动返回主列表；
   - 在 `QingxiangAccessibilityService` 中新增 1.2s 协程看门狗，即使界面无新事件也能准时触发备选名切换与 12s 超时熔断。
7. **OPPO/一加/真我自拦截缺陷**：拆分 `STRICT_INSTALLER_PACKAGES` 与 `SECURITY_CENTER_PACKAGES`，`com.coloros.safecenter` 仅在明确出现安装确认信号时拦截，不再踢出子女打开的自启动/权限管理页。
8. **无障碍服务主线程节流失效与节点池泄漏**：
   - 独立记录 `lastTraverseTimeMs` 真正限流高频内容变化事件；
   - 在 `getChild(i)` 之前判断深度与数量上限，杜绝节点泄漏；
   - 使用 `IdentityHashMap` 替代 `HashSet` 防止回收变异哈希，并在 Android 14+ 跳过已废弃的 `recycle()`。
9. **`TtsManager` 并发安全与慢语速播报截断**：引入 `Mutex` 串行化音频焦点与状态；循环来电播报改为等待 `UtteranceProgressListener.onDone` 完成后再暂停 1.4s，彻底解决 0.6x 慢语速播报被中途切断问题。
10. **PBKDF2 阻塞主线程 ANR 风险**：所有 10 万次迭代哈希与验证迁移至 `Dispatchers.Default`，弹窗展示“验证中...”状态防重复提交。
11. **`MaintenanceBootReceiver` DirectBoot 死过滤**：移除无 `directBootAware` 的 `LOCKED_BOOT_COMPLETED`，改为 `BOOT_COMPLETED` + `MY_PACKAGE_REPLACED`。
12. **Gradle Wrapper 与 Windows 中文路径兼容**：正式生成 `gradlew`/`gradlew.bat`（支持 GitHub Actions），并在 `scripts/build-local.ps1` 自动做 ASCII 虚拟盘符映射规避 Windows JDK 17 Class-Path 编码问题。

### P1 产品与安全补强（全部修复）
- **按 Home 键/离屏自动锁定后台**：`MainActivity.onNewIntent(CATEGORY_HOME)` 与离屏超 2 分钟自动回到锁定老人主页，防止子女忘退后台。
- **消除冷启动向导闪烁**：`settings` 初始态为 `null`，等待 DataStore 首帧就绪再渲染。
- **拍照 + 相册双渠道头像与实时预览**：新增 `TakePicture` 相机拍照（经 `FileProvider` 缓存并清理）、修复选图后预览不显示、支持前摄镜像 EXIF 方向矫正。
- **Device Owner 全品牌风险包覆盖与安全恢复**：移除误截断 OPPO/vivo 的 `.take(6)`；安全解除 DPC 前自动恢复全部已隐藏系统应用；增加微信与本应用的 `setUninstallBlocked`。
- **Root 维护模式联动与防时钟回拨**：维护模式自动临时解冻 Root 冻结包并在到期/重启后自动重冻；剩余时间按预设时长钳位防止系统时钟回拨导致永久解锁。
- **PIN 暴力破解冷却 & 破坏性操作二次确认**：5 次错误触发阶梯冷却锁定（60s 起）；解除 DPC、删除亲友、清空日志、覆盖导入备份均增设确认弹窗；修改 PIN 需校验原密码并二次确认。
- **DataStore 原子读写与滑块防抖**：`updateTtsSettings`/`updateGuardSettings` 在 `edit {}` 内部原子读取并修改；语速滑块改为 `onValueChangeFinished` 落盘。
- **农历日期、充电态识别、低电量语音提醒与夜间勿扰自定义时段**：内置离线 `ChineseCalendar` 农历展示与播报、区分充电中与低电量（≤20% 未充电触发一次语音提醒）、后台支持自由调节免打扰起止小时。
- **无障碍掉线（僵尸态）体检 + 运行时权限明细 + Android 13/14 受限制设置直达**。
- **核心系统防误冻白名单扩容**（含权限控制器、小米/OPPO/vivo 安全中心、主流输入法、系统 TTS 引擎）与**诱导下载短节点过滤**（防止误关含“立即下载”字样的普通新闻长文）。
- **全局 800ms 防手抖节流 + `FlowRow` 与弹性高度**（防特大字号与系统字体叠加溢出）。
- **备份事务化、SAF 文件导入导出与规则 JSON 校验**：`importBackupJson` 包裹 Room 事务并清理孤儿头像；支持 SAF 文件导出/导入与剪贴板双方式；自定义规则提供默认模板与语法校验。

---

## 2. 自动化测试与构建验证结果

- **单元测试（9 个测试套件，30 个核心测试用例，全部通过）**：
  - `CallerNameResolverTest` (5)：手机号归一化、亲友称呼优先、通讯录兜底与陌生防诈提醒、微信来电通知解析与映射、通话中/已挂断状态识别
  - `RootPolicyControllerTest` (6)：Shell 命令注入拦截、核心系统/安全中心/TTS/微信防误冻、风险商店冻结与恢复、有毒无障碍设置清洗与短名去重及 Home Role、读取失败安全中止、DNS 域名合法性校验
  - `GuardRuleEngineTest` (6)：小米/OPPO/vivo/原生安装器拦截与维护放行、OPPO `coloros.safecenter` 自启动放行与安装弹窗精准拦截、无取消键回退返回、短诱导下载拦截与长文防误杀、开屏广告跳过与通话/微信保护、自定义 JSON 规则
  - `WeChatCallStateMachineTest` (4)：最近列表快路径与防折返收起“+”面板回归、错入他人聊天页自动返回恢复、搜索兜底与备选微信名回退、超时熔断
  - `PinSecurityHelperTest` (3)：6 位 PIN 校验、恢复口令校验、随机盐 PBKDF2 哈希与异常密文容错
  - `NightDndPolicyTest` (2)：跨午夜时间窗（22:00–07:00）与日间/关闭态校验
  - `BackupCodecTest` (2)：JSON 往返一致性、严禁泄露 PIN/恢复哈希及本地路径断言、异常版本与畸形 JSON 拒绝
  - `GuardSettingsMaintenanceTest` (1)：维护模式边界及系统时钟回拨钳位校验
  - `TtsTimeFormatTest` (1)：凌晨/中午/晚上中文时间播报格式校验
- **静态分析与编译打包**：
  - `compileDebugKotlin` / `compileReleaseKotlin`：**0 错误、0 警告**
  - `lintDebug` / `lintVitalRelease`：**0 Error**
  - `assembleDebug`：生成可安装 Debug APK（`app/build/outputs/apk/debug/app-debug.apk`）
  - `assembleRelease`（启用 R8 混淆与资源压缩）：构建成功，**产物仅约 3.4 MB**（`app/build/outputs/apk/release/app-release-unsigned.apk`）

---

## 3. 真机验收建议清单（安装到老人手机后逐项核验）

1. **首次向导**：设置 6 位 PIN 与恢复口令 → 确认冷启动不再闪烁向导 → 连续点击顶部时间 5 次验证 PIN 入口与按 Home 键自动锁定。
2. **亲友卡片与头像**：分别用“相册”与“拍照”上传亲友大头像，修改桌面显示名为“大儿子”而微信名保留真名，验证大头像清晰显示且相册删除原图后桌面头像不丢失。
3. **微信一键视频/语音**：测试微信处于最近列表、不在最近列表（走搜索/备选名）、上次停留在群聊三种场景，点击卡片自动直呼视频/语音。
4. **语音播报与开关**：测试点击时间（含农历）、点击卡片、普通来电（亲友 & 陌生号）、微信视频/语音来电播报；验证**接听瞬间语音立即停止**，以及关闭任一分项开关后即时静音。
5. **三级防护**：
   - 无障碍层：打开浏览器点“高速下载”或点开 APK 文件，确认自动取消并写入拦截日志；验证进入 OPPO/小米/vivo 自启动页不被误拦截；
   - Device Owner 层（如激活）：验证无法安装新软件、开启 5 分钟维护模式可正常更新微信、到期或重启后自动重锁；
   - Root 层（如设备已 Root）：测试一键防杀保活、冻结应用商店、开启 `dns.adguard-dns.com` 去广告。
