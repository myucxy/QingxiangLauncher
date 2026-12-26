# 清享桌面（Qingxiang Launcher）

面向中国家庭长辈的**纯本地、零广告、防误触、防非法安装**安卓适老化桌面与三级安全守护应用。

> 正式版 APK 下载与校验摘要请前往 [GitHub Releases](https://github.com/myucxy/QingxiangLauncher/releases)（最新正式版：`v1.2.0`，提供 **3.7 MB 标准轻量版** 与 **148.8 MB 内置离线中文语音版** 双版本）。

---

## 界面总览（真机全页面实拍）

### 1. 老人端界面与隐藏入口

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/01-lockscreen.png" width="240" alt="适老化青绿山水锁屏" /><br />
      <b>适老化护眼锁屏</b><br />
      <sub>高对比大字时间 · 青绿山水护眼留白</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/02-home-light.png" width="240" alt="老人极简大字白名单主屏" /><br />
      <b>极简大字白名单主屏</b><br />
      <sub>12小时上午/下午 · 农历 · 单行状态胶囊 · 隐藏应用抽屉</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/02b-pin-lock.png" width="240" alt="隐藏子女管理 PIN 锁" /><br />
      <b>隐藏子女后台入口</b><br />
      <sub>连点顶部时间 5 次 · 6 位 PIN + 恢复口令</sub>
    </td>
  </tr>
</table>

### 2. 子女管理后台：亲友、白名单与显示语音

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/03-admin-contacts.png" width="200" alt="亲友管理页" /><br />
      <b>亲友管理页</b><br />
      <sub>无亲友时主屏自动隐藏亲友栏</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/03b-admin-add-contact.png" width="200" alt="添加亲友卡片弹窗" /><br />
      <b>添加亲友卡片</b><br />
      <sub>大头像裁剪 · 唯一微信号防改昵称失效</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/04-admin-whitelist.png" width="200" alt="桌面白名单应用勾选" /><br />
      <b>应用白名单管理</b><br />
      <sub>仅勾选应用显示在桌面，支持改名</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/05-admin-display-top.png" width="200" alt="老人桌面显示与布局设置" /><br />
      <b>显示与布局设置</b><br />
      <sub>大字/配色/12h/滑动方式/栏目顺序</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="docs/screenshots/06-admin-tts-bottom.png" width="200" alt="语音播报与来电提醒设置" /><br />
      <b>语音播报与来电提醒</b><br />
      <sub>点击/电话/微信来电播报 · 防诈骗 · 夜间免打扰</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/07-admin-guard-top.png" width="200" alt="防护总览与 LunarisAOSP 专属优化" /><br />
      <b>防护总览与专属优化</b><br />
      <sub>三级状态一眼可见 · LunarisAOSP 一键适老化</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/08a-admin-l1-l2.png" width="200" alt="防跑流量与 L1/L2 防护" /><br />
      <b>防跑流量与 L1/L2 防护</b><br />
      <sub>始终关闭移动数据 · 拦安装器/广告下载</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/screenshots/08b-admin-l3-root.png" width="200" alt="L2 DPC 与 L3 Root 自动自愈守护" /><br />
      <b>L2 DPC 与 L3 Root 自愈</b><br />
      <sub>Root 掉权自动自愈 · 私人 DNS · 冻结广告源</sub>
    </td>
  </tr>
</table>

### 3. 机型权限体检、配置备份与安全手动升级

<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/09a-admin-rom-health.png" width="240" alt="机型权限体检网格" /><br />
      <b>国产/类原生机型权限体检</b><br />
      <sub>6 项核心权限 2×3 网格一眼排查与直达设置</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/09-admin-guard-bottom.png" width="240" alt="配置备份与加固版手动升级" /><br />
      <b>配置备份与加固版手动升级</b><br />
      <sub>严禁自动升级 · 强制校验包名/防降级/SHA-256/同源签名</sub>
    </td>
  </tr>
</table>

---

## 核心特性

1. **极简大字白名单桌面**：三档超大字体 + 暖白/深黑高对比度配色，800ms 全局防手抖双击；支持 12 小时（带上午/下午）或 24 小时时钟、单行紧凑电量/Wi-Fi 状态胶囊、亲友/应用栏目顺序可配（无亲友时自动隐藏）、上下滚动或左右翻页切换；严格仅显示子女勾选的白名单应用，彻底隐藏“所有应用抽屉”。
2. **亲友高清大头像一键通（微信 8.0.79+ 与 Android 16 全适配）**：支持在微信通讯录/资料页直接点「添加到桌面」**默认免复核秒上老人主屏**（子女亦可随时切换为「先审后显」），支持**纯头像极简模式（隐藏底部按钮，点击头像直接微信视频）**、高清无损 PNG/1024px 头像保存与系统通讯录/名片分享导入；针对新版微信隐藏无障碍节点树的问题，内置纯本地官方无障碍截屏同字体视觉定位，点击头像后 1.6 秒全自动完成 **微信视频 / 微信语音** 呼出。
3. **点击与来电全语音播报 + 内置离线中文语音包（Root / 免 Root 全支持）**：
   - 支持点击卡片/应用/顶部时间朗读（含农历）、普通电话来电播报（含陌生号码防诈骗提醒）、微信语音/视频来电称呼播报，接听/挂断即停，支持夜间免打扰；内置针对 Sherpa-ONNX 等离线神经网络 TTS 的短句韵律规范化。
   - **双安装包架构**：提供 **3.7 MB 标准轻量版**（自带中文语音的国产 ROM 首选，也支持从本地导入任意离线 TTS APK）与 **148.8 MB 内置离线语音版**（内嵌经官方签名与 SHA-256 校验的 Sherpa-ONNX 离线中文引擎，纯断网可用）。
   - **自动检测释放 + 强制重新释放 + 无 Root 三步实时引导**：后台自动识别目录释放完整性、引擎安装状态与系统首选引擎；支持一键强制重新释放安装与安装后一键清理 145 MB 临时缓存；Root 机型可一键静默安装并自动设为默认引擎（DPC 激活时自动临时放行并在装完立即重锁），**无 Root 机型**提供完整三步实时勾选引导（自动开启 3 分钟维护放行防拦截授权/安装页 → 跳转系统文字转语音切换首选引擎 → 一键重载试听验证）。
4. **三级安全防护协同 + 自动掉权自愈（无障碍 + Device Owner + Root）**：
   - **L1 无障碍防护（免电脑）**：拦截小米/OPPO/一加/真我/vivo/原生系统安装器、第三方应用商店（含应用宝等）诱导安装与网页下载弹窗，自动跳过开屏广告，支持拦截审计日志与自定义 JSON 规则；
   - **L2 Device Owner（ADB 激活）**：底层锁死应用安装、未知来源侧载与误卸载，一键隐藏预装广告商店与快应用；
   - **L3 Root 超级防护与自动自愈**：自动识别记忆 KernelSU/Magisk Root 权限，在重启、升级、返回桌面或定期巡检时自动静默修复掉落的无障碍/通知权/默认桌面/电话权限/电池白名单与冻结广告源；
   - **防跑流量保护（默认开启 · 插卡/换卡持续生效）**：默认始终关闭移动数据并锁定移动网络开关；即使手机未插卡时预先配置，后续重新插卡、热插拔换卡或重启后都会通过 SIM 订阅监听与蜂窝网络回调自动保持断流（正常拨打电话、VoLTE 与收发短信完全不受影响）；
   - **LunarisAOSP 专属适老化一键优化**：支持一键全局大字粗体、三键导航返回放右侧、国内 204 Wi-Fi 叹号修复、原生 FRRO 叠层汉化最近任务 `Clear all` →「全部清除」、一键直达系统最近任务设置关闭截屏按钮，全部改动自动快照并支持一键无损还原；
   - **限时维护模式**：子女输入 6 位 PIN 码可临时放行 5/10/20 分钟用于升级软件，到期（含重启）自动重锁。
5. **零自动更新与安全手动升级（隐私加固）**：日常零后台联网、零商业广告、零追踪、**彻底禁止自动检测与静默升级**；仅允许家人输入 6 位 PIN 进入子女管理后台后，手动检测官方 GitHub HTTPS Release 或导入本地 APK，并在安装前强制校验包名、防降级版本号、SHA-256 摘要及同源数字签名证书。

## 下载版本选型（GitHub Releases）

| 版本文件名 | 体积 | 适用场景 |
|---|---|---|
| `QingxiangLauncher-v1.2.0-with-tts-release.apk` | ~148.8 MB | **类原生 / 海外版 / 缺少中文语音的安卓机推荐**：内置完整 Sherpa-ONNX 离线中文语音包，断网可用，支持 Root 一键静默装与免 Root 三步引导安装 |
| `QingxiangLauncher-v1.2.0-standard-release.apk` | ~3.7 MB | **已自带清晰中文语音的国产 ROM 首选**：超轻量安装包，后续仍可在后台通过「导入本地离线语音 APK」随时补装 |

## 编译与打包

- **本地编译与测试**：
  ```powershell
  .\scripts\build-local.ps1 -Mode verify                      # 轻量版单测 + Lint + Debug
  .\scripts\build-local.ps1 -Mode release -Edition standard   # 仅打标准轻量正式包
  .\scripts\build-local.ps1 -Mode release -Edition withTts    # 打内置 145MB 离线语音正式包（需外部语音 APK）
  .\scripts\build-local.ps1 -Mode releaseAll                  # 完整单测 + Lint + 双版本正式包
  ```
- **云端自动打包与打 Tag 自动发双版本正式版**：
  - `.github/workflows/android-build.yml`：推送至 `main` 时自动运行轻量版单测、Lint 并生成 Debug APK；
  - `.github/workflows/release.yml`：推送 `v*` 标签（如 `git tag v1.2.1 && git push origin v1.2.1`）后自动从官方源拉取并 SHA-256 校验 145 MB Sherpa-ONNX 离线语音包、使用加密 Secrets 正式签名、自动校验签名指纹并一次性发布 **`standard` + `with-tts` 双正式版 APK 与 `SHA256SUMS.txt`** 到 GitHub Releases。

## 首次激活 Device Owner（可选强力模式）

1. 手机开启 USB 调试（小米需同时打开“USB 调试（安全设置）”）；
2. 在手机设置中临时退出所有系统/云账号（激活成功后可重新登录）；
3. 连接电脑执行：
   ```powershell
   .\scripts\activate-device-owner.ps1
   ```

## LunarisAOSP (Android 15/16) 专属一键适老化优化

当系统被准确识别为 **LunarisAOSP** 时，子女管理后台的【防护升级】页会自动显示 **「LunarisAOSP 专属适老化优化」** 卡片（非 LunarisAOSP 机型自动隐藏），支持一键应用并自动备份原始参数（随时一键还原）：
- 全局系统大字（1.3x）+ 全局粗体 + 1 秒防手抖长按 + 2 分钟息屏 + 锁定竖屏 + 减弱动画
- 自动切换传统三键导航并将**返回键放右侧** + 精简下拉快捷磁贴仅留手电筒（防误点飞行模式/勿扰）
- 微信 + 清享桌面 + 离线 TTS 防休眠保活 + 解锁 Android 15/16 受限制设置 + 国内 Wi-Fi 204 连通性修复 + Device Owner 防失联锁

免 Root 的 LunarisAOSP 设备也可连电脑运行一键脚本：
```powershell
.\scripts\optimize-lunaris-senior.ps1           # 自动备份并应用优化
.\scripts\optimize-lunaris-senior.ps1 -Restore  # 一键还原原始系统设置
```

## 子女后台进入方式

在老人主屏**连续快速点击顶部时间区域 5 次**，输入 6 位管理 PIN 码即可进入子女管理后台（忘记密码可通过装机时设置的备用恢复口令重置）。
