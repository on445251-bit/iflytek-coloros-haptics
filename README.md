# 讯飞输入法 × ColorOS 原生触感

一个极简 Xposed / LSPosed 模块：让**讯飞输入法**的按键短震改用 **ColorOS O-Haptics 预烘焙波形**（110 轻 / 111 中 / 112 强），获得类似 ColorOS 系统定制输入法的按键触感。

## 原理

- 在 `system_server` 的 `VibratorManagerService.startVibrationLocked(SingleVibrationSession)` 处检查调用包与 `VibrationAttributes`。
- 只接管包名 `com.iflytek.inputmethod` / `com.iflytek.inputmethod.*`、usage 为触摸(18)或输入法(82)、总时长 ≤102ms 的简单短震。
- 原短震按 ColorOS 原生时长映射替换为 `OplusPrebakedSegment` 波形 110/111/112（RTP），强度 1600，默认 usage 为 TOUCH。
- 同时 Hook `performHapticFeedbackWithEffect`，讯飞通过 View/InputMethodService 触发的键盘 HapticFeedback 也会替换为 ColorOS 键盘波形 111。
- 另 Hook `VibrationEffectConvertor.isInputMethodPackage(String)`，让讯飞被 ColorOS 视觉触感转换器视作输入法。
- 其它长振动、通知、其它 App 不处理；不修改讯飞 APK。

## 安装

1. 从 Releases 下载 APK 并安装。
2. LSPosed 启用模块，作用域选 **系统框架 (`android` / `system_server`)**。
3. 重启手机。
4. 打开模块，点“检查 Hook 状态”，显示“已启用”即可。
5. 讯飞输入法 → 按键反馈开启震动，强度中档；按 Ctrl/空格等对比。

## 构建

推送到 `main` 或手动触发 GitHub Actions `Build Xposed APK`，自动产出 APK 并发布到 Releases。本地需要 JDK 11+、Android SDK 35 与 Xposed API 82 jar：

```bash
ANDROID_HOME=/path/to/sdk XPOSED_API_JAR=libs/XposedBridgeApi-82.jar bash build.sh
```

## 说明

仅面向 ColorOS / realme UI / OxygenOS（存在 `android.os.vibrator.OplusPrebakedSegment` 与 `VibratorManagerServiceExtImpl`）。其它 ROM 上模块会保持未启用并显示原因。需要框架支持 Xposed API 82+。
