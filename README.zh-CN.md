# 心镜 EmoScope 6.4

<p>
  <a href="https://github.com/h1tz1yang/EmoScope/actions/workflows/android-ci.yml"><img src="https://github.com/h1tz1yang/EmoScope/actions/workflows/android-ci.yml/badge.svg?branch=master" alt="Android CI"></a>
  <img src="https://img.shields.io/badge/version-6.4-0F766E" alt="Version 6.4">
  <img src="https://img.shields.io/badge/API-24%E2%80%9336-334155" alt="Android API 24 to 36">
  <img src="https://img.shields.io/badge/Java-11-475569" alt="Java 11">
</p>

[English](README.md)

心镜是一款本地优先、采用「潮汐状态」双主题设计（晨雾昼光 / 深海午夜）的 Android 情绪记录与回顾应用。无需配置 API 密钥即可完整使用：滑动首页呼吸光球选定此刻感受，或用语音与面容线索记录，再在「节律」中回看分布光谱与趋势曲线。

<p>
  <img src="screenshots/tidal/now_light.png" alt="此刻（浅色晨雾）：呼吸流体球、色阶滑块与三入口" width="31%">
  <img src="screenshots/tidal/rhythm_light.png" alt="节律（浅色）：分布光谱、统计指标与 30 天本地记忆" width="31%">
  <img src="screenshots/tidal/care_light.png" alt="照顾（浅色）：正念呼吸、日记感恩与成就徽章" width="31%">
</p>
<p>
  <img src="screenshots/tidal/now_dark.png" alt="此刻（深色深海）：呼吸流体球、色阶滑块与三入口" width="31%">
  <img src="screenshots/tidal/rhythm_dark.png" alt="节律（深色）：分布光谱、统计指标与 30 天本地记忆" width="31%">
  <img src="screenshots/tidal/care_dark.png" alt="照顾（深色）：正念呼吸、日记感恩与成就徽章" width="31%">
</p>

> 上图均截取自隔离模拟器中的**虚构演示数据**（跨 7 天、12 条记录，含演示日记），生产代码不含任何演示数据入口。

> 架构设计、线程隔离、授权代次取消与兼容性诊断见 [架构说明（docs/ARCHITECTURE.md）](docs/ARCHITECTURE.md)。

## 核心功能

- **此刻（主舞台）**：自绘呼吸流体花瓣球（`MoodOrbView`）随 5 档情绪色阶渐变并响应动画缩放设置；拖动底部滑块选择感受后一键「记录此刻」，下方保留「快速记录」「按住说话」「面容分析」三枚毛玻璃入口。语音默认按住说话、松手提交，系统取消手势会丢弃本次结果；右上角头像进入分组式「设置与隐私」。
- **节律（分布与时间线）**：仿系统心境分布设计的圆角垂直区间光谱图（`MoodSpectrumChartView`），可一键切换「趋势折线」；搭配 `tnum` 等宽统计条、30 天纯本地记忆关键词（「你在意的 / 让你开心的」）、日期与心情筛选、详情查看及 TXT / CSV / Markdown 导出。
- **照顾（正念与成长）**：置顶「正念呼吸」光晕主卡（支持 3 / 5 / 10 分钟盒子呼吸与 4-7-8 练习），等高双列「情绪日记」与「感恩清单」，圆环等级进度与 12 枚克制徽章网格，以及克制的 SOS 安全支持入口。
- **备份与恢复**：JSON 备份仅保存记录，不含全部应用偏好。恢复时读取 `Downloads/心镜` 下最新 JSON，若不存在或无 JSON 则兼容回退至旧目录 `Downloads/EmoScope`；采用整批追加策略（重复导入会产生重复记录），旧备份缺少 `positive` 时默认沿用 `1`，写入失败整批回滚。
- **SOS 支持**：触发后先进入可取消的倒计时；倒计时结束需再选择呼吸练习，并明确确认后才会尝试向预设联系人发送短信（需提前配置联系人并授予短信权限）。热线入口在打开系统拨号界面前也会二次确认。不保证短信送达或电话接通。
- **非诊断边界**：面部线索、语速、实验性生理趋势与参考分值仅供自我观察，不构成医疗诊断，也不能替代专业支持或紧急救援。

## 数据去向与隐私控制

- **本机存储**：情绪记录保存在本地 SQLite 数据库；API 密钥与紧急联系人经 Android Keystore 加密保存。应用不内置 API 密钥。
- **导出与系统服务**：导出的文件可能包含日记与备注内容，请妥善保管；清除应用数据不会收回已导出或已分享的副本。面容画面仅在设备上处理；系统语音识别是否联网取决于设备与识别服务提供方。
- **可选 AI（DeepSeek）**：默认模型为 `deepseek-flash`。在「我的空间 → 可选 AI 设置」中先保存个人密钥，再单独开启并确认数据发送开关后才会请求 DeepSeek。授权后，语音转写、主动提交解读的文本、面容与生理线索及必要上下文可能会发送给 DeepSeek；周报解读可包含本周概况及最多三条记录摘要。
- **随时撤回**：关闭授权开关可立即撤回，清除或更换密钥后必须重新授权。撤回会取消进行中的请求和待重试任务，但无法收回已经发出的数据。

## 构建与运行

最低支持 Android 7.0（API 24），编译与目标 SDK 为 36。本次已验证环境为 Windows + JDK 21 + 项目 Gradle Wrapper。请先配置 `JAVA_HOME`、`ANDROID_HOME`，安装 SDK、platform-tools 与模拟器，并创建专用于测试的 AVD `EmoScopeTest`。若构建工具受中文路径影响，请将构建所需源码与脚本复制到纯英文目录后再执行。首次构建需拉取依赖，缓存齐全后可加 `--offline`。

~~~powershell
.\gradlew.bat testDebugUnitTest assembleDebug lintDebug
$env:ANDROID_ADB_SERVER_PORT = "5041"
$adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
& $adb -P 5041 start-server
Start-Process "$env:ANDROID_HOME\emulator\emulator.exe" -ArgumentList "-avd EmoScopeTest -port 5580 -read-only -no-window -no-snapshot -no-audio -gpu swiftshader_indirect" -WindowStyle Hidden
& $adb -P 5041 -s emulator-5580 wait-for-device
while ((& $adb -P 5041 -s emulator-5580 shell getprop sys.boot_completed) -ne "1") { Start-Sleep -Seconds 2 }
& $adb -P 5041 -s emulator-5580 install -r app\build\outputs\apk\debug\app-debug.apk
& $adb -P 5041 -s emulator-5580 shell am start -n com.example.emoscope/.MainActivity
~~~

无窗口模式下可通过 ADB 截取屏幕；如需交互调试，可去掉 `-no-window` 直接启动模拟器。结束后执行 `& $adb -P 5041 -s emulator-5580 emu kill` 停止实例。

## 验证范围与已知限制

- **已验证**：在隔离纯英文构建环境中（JDK 21 / Gradle 8.13）离线完成调试包构建、**120 项 JVM 单元测试全部通过**（38 个测试类，0 失败、0 跳过）与 Lint 检查（**0 错误、358 警告**，较基线 451 条减少 93 条且未关闭任何规则）。在隔离模拟器中验证了「潮汐状态」3 页签与头像设置导航、浅/深双主题演示图、光谱图/折线图切换、小屏 1.5×/2.0× 大字体滚动、空数据状态、设置返回与进程回收恢复、隐私中心、关闭动画静态渲染及 SOS 倒计时取消。备份事务回滚、崩溃日志脱敏与 SOS 节流均通过单元测试或测试替身验证。
- **CI 工作流**：已提供 [`.github/workflows/android-ci.yml`](.github/workflows/android-ci.yml)（JDK 21、Gradle 8.13，不依赖未提交的 wrapper JAR，本地已校验 YAML，尚未在 GitHub 远端实跑）。
- **未验证 / 限制**：应用清单锁定竖屏，未验收横屏；真机语音识别、真实摄像头采集与精度、跨设备备份恢复、真实外部 AI 响应、实际短信与拨号流程均未在真机或外网实测。APK 内 `libmediapipe_tasks_vision_jni.so`（MediaPipe `0.10.14`）与 `libimage_processing_util_jni.so`（CameraX `1.3.1`）在 `arm64-v8a` 上仍为 4 KB 对齐，尚待升级评估及 16 KB 真机回归。不同 Android 版本对公共下载目录的访问限制可能不同；私有 SQLite 数据库未单独做整库加密。发布前仍需完成真机回归测试。
