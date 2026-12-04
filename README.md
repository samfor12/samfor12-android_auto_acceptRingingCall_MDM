# 来电自动接听 App（Android 10+ · 设备所有者）

一个在**设备所有者（Device Owner）**管控下长期驻留、来电后延迟 N 秒自动接听的 Android 应用。

- 目标系统：**Android 10（API 29）及以上**
- 接听方式：`TelecomManager.acceptRingingCall()`（仅需 `ANSWER_PHONE_CALLS` 权限，**不需要**设为默认拨号器）
- 保活方式：前台服务（常驻通知）+ 设备所有者白名单 + 电池优化豁免 + 开机自启

---

## 一、工作原理

```
来电响铃
   │  PhoneStateListener 回调 CALL_STATE_RINGING
   ▼
Handler 延迟 N 秒（可在界面配置）
   │
   ▼
TelecomManager.acceptRingingCall()  ← 需要 ANSWER_PHONE_CALLS 权限
   │
   ▼
电话接通
```

- 监听来电：`TelephonyManager.listen(listener, LISTEN_CALL_STATE)`，需要 `READ_PHONE_STATE` 权限。
- 自动接听：`acceptRingingCall()`，需要 `ANSWER_PHONE_CALLS` 权限。
- 常驻保活：前台服务 `CallAnswerService`（`foregroundServiceType="dataSync"`），带一条常驻通知，进程被系统回收后 `START_STICKY` 自动重建。
- 开机自启：`BootReceiver` 监听 `BOOT_COMPLETED`，重启后自动拉起服务。

> 为什么前台服务类型用 `dataSync` 而不是 `phoneCall`：`phoneCall` 类型要求应用是默认拨号器或持有 `MANAGE_OWN_CALLS`（签名级）权限，`dataSync` 则无此限制，足够承载来电监听逻辑。

---

## 二、目录结构

```
AutoCallAnswer/
├── settings.gradle
├── build.gradle
├── gradle.properties
├── gradle/wrapper/gradle-wrapper.properties
└── app/
    ├── build.gradle
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/com/example/autocallanswer/
        │   ├── MainActivity.kt        # 设置界面：开关 / 延迟 / 权限状态
        │   ├── CallAnswerService.kt   # 前台服务：监听来电 + 延迟接听
        │   ├── BootReceiver.kt        # 开机自启
        │   ├── SettingsManager.kt     # SharedPreferences 封装
        │   └── BatteryUtils.kt        # 电池优化白名单
        └── res/
            ├── layout/activity_main.xml
            ├── values/{strings,themes}.xml
            └── drawable/ic_launcher.xml
```

---

## 三、编译打包

### 环境要求

| 组件 | 版本 |
|---|---|
| Android Studio | 2024.x（自带 Gradle 8.7 及以上更省事） |
| JDK | 17 |
| Gradle | 8.7 |
| Android Gradle Plugin | 8.5.0 |
| Kotlin | 1.9.24 |
| compileSdk / targetSdk | 34 |
| minSdk | 29（Android 10） |

### 步骤

1. 用 Android Studio 打开本目录（`AutoCallAnswer`）。
   - 若提示缺少 Gradle Wrapper，选择使用 Android Studio 自带的 Gradle，或在已安装 Gradle 的机器上执行 `gradle wrapper --gradle-version 8.7` 生成 wrapper。
2. 等待 Gradle Sync 完成（首次会自动下载依赖，需要联网）。
3. 打包：
   - 调试包：菜单 **Build → Build APK(s)**，产物在 `app/build/outputs/apk/debug/app-debug.apk`。
   - 命令行：`./gradlew assembleDebug`（Windows 为 `gradlew.bat assembleDebug`）。

---

## 四、GitHub Actions 自动编译（可选）

仓库已包含 [`.github/workflows/build.yml`](.github/workflows/build.yml)，推送到 GitHub 后每次提交会自动：

1. 装 JDK 17 + Android SDK（android-34）+ Gradle 8.7；
2. 执行 `gradle assembleDebug` 编译出调试 APK；
3. 把 APK 作为 artifact 上传，可在仓库的 **Actions → 某次运行 → Artifacts** 里下载 `AutoCallAnswer-debug-apk`（调试签名，可直接安装到手机）。

无需本地装 Gradle，也不用提交 Gradle Wrapper。

---

## 五、安装

```bash
adb install -r app-debug.apk
```

或直接把 APK 拷到手机点击安装（需允许“未知来源”）。

---

## 六、授予权限（三选一）

自动接听依赖两个关键运行时权限：`READ_PHONE_STATE`（监听来电）与 `ANSWER_PHONE_CALLS`（接听）。

### 方式 A：应用内申请（最省事）

打开 App → 点 **「申请权限」**，按系统弹窗允许即可（`ANSWER_PHONE_CALLS` 若系统未弹窗，请用方式 B/C）。

### 方式 B：adb 直接授权（最可靠，推荐）

手机开启 USB 调试后执行：

```bash
adb shell pm grant com.example.autocallanswer android.permission.READ_PHONE_STATE
adb shell pm grant com.example.autocallanswer android.permission.READ_CALL_LOG
adb shell pm grant com.example.autocallanswer android.permission.ANSWER_PHONE_CALLS
# Android 13 (API 33) 及以上还需要通知权限
adb shell pm grant com.example.autocallanswer android.permission.POST_NOTIFICATIONS
```

### 方式 C：设备所有者 / MDM 程序化授权

你的 MDM 工具（设备所有者）可调用系统 API 静默授权，无需用户交互：

```kotlin
val dpm = context.getSystemService(DevicePolicyManager::class.java)
dpm.setPermissionGrantState(
    adminComponent,                        // 你的设备所有者 DeviceAdminReceiver
    "com.example.autocallanswer",          // 目标应用包名
    Manifest.permission.ANSWER_PHONE_CALLS,
    DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED
)
```

用 **Google Test DPC** 的话，可在其「权限策略」里把策略设为 **自动授予（Auto Grant）**，随后在 App 内点「申请权限」即可全部自动通过。

---

## 七、保证“不被杀”（保活配置）

保活靠**多层叠加**，缺一不可：

### 1. 前台服务（应用内置，自动生效）
应用启动后会自动以前台服务运行并显示常驻通知，进程优先级为前台，正常情况下不会被系统回收。

### 2. 电池优化白名单
App 内点 **「设置电池优化白名单」**，或在 adb 里：

```bash
adb shell dumpsys deviceidle whitelist +com.example.autocallanswer
```

### 3. 设备所有者：禁止卸载 + 保活
以 **Test DPC**（包名 `com.afwsamples.testdpc`）为例：

```bash
# 禁止卸载（防止被误删/被清理）
adb shell dpm set-uninstall-blocked com.afwsamples.testdpc/.DeviceAdminReceiver com.example.autocallanswer true

# 需要时取消禁止卸载
adb shell dpm set-uninstall-blocked com.afwsamples.testdpc/.DeviceAdminReceiver com.example.autocallanswer false
```

### 4. OEM 厂商后台管理（关键，别漏）
国产 ROM（MIUI/EMUI/ColorOS/OriginOS/Flyme 等）有独立的“自启动/后台运行”管理，会额外杀后台进程。需手动把本应用加入：

- **小米 MIUI**：设置 → 应用设置 → 自动接听 → 允许自启动 + 省电策略设为「无限制」
- **华为 EMUI**：设置 → 应用 → 应用启动管理 → 手动管理（允许自启动/关联启动/后台活动）
- **OPPO ColorOS**：设置 → 电池 → 更多 → 允许后台运行
- **vivo OriginOS**：设置 → 电池 → 后台耗电管理 → 允许后台高耗电
- **三星 One UI**：设置 → 电池 → 后台使用限制 → 从不休眠应用 中加入本应用

---

## 八、快速验证

1. 安装并启动 App，打开「启用自动接听」开关。
2. 确认状态栏出现常驻通知「自动接听运行中」。
3. 用另一台手机拨入，响铃 3 秒（默认）后应自动接通。
4. 观察 logcat 可确认流程：

```bash
adb logcat -s CallAnswerService
```

---

## 九、常见问题

| 现象 | 原因 / 处理 |
|---|---|
| 能检测到来电但不接听 | `ANSWER_PHONE_CALLS` 未授予，用 `adb shell pm grant` 补授 |
| 完全检测不到来电 | `READ_PHONE_STATE` 未授予；或应用被系统杀掉，检查前台服务通知是否存在 |
| 息屏久了失效 | 未加入电池优化白名单 / 未做 OEM 后台白名单 |
| 重启后不工作 | 确认未禁止应用自启动；`BootReceiver` 会拉起服务 |
| 接听瞬间无反应 | `acceptRingingCall()` 为异步，系统随后会接通；可查看 logcat 是否有 `SecurityException` |

---

## 十、注意事项

1. **仅用于你拥有完全控制权的自有设备**。自动接听属于敏感电话功能，请勿用于监听、骚扰或未经同意的第三方设备。
2. `acceptRingingCall()` 在部分极老或深度定制 ROM 上可能被厂商裁剪，若失败请升级到较新的系统。
3. 如需在 `Android 14+` 上以更高权限方式接听，可改用 `InCallService`（需设为默认拨号器），本工程选择的是对 MDM 更友好的 `ANSWER_PHONE_CALLS` 方案。
