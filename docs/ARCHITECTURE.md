# 心镜 EmoScope 6.4 架构说明

本文说明当前工作区（分支 `codex/history-export-refactor`，版本 `6.4`）的核心结构、关键工程取舍与本地 Debug 验证结论。

心镜定位为本地优先的情绪记录、回顾与自助支持应用：离线即可完成记录与趋势回看，外部 AI 解读需用户单独配置密钥并明确授权。面部表情、语音文本、实验性生理估计与趋势分数仅供自我观察，不构成医疗诊断，也不能替代专业支持或紧急救援。

## 1. 页面与资源生命周期

```mermaid
flowchart TD
    A["MainActivity"] --> R["RadarFragment (首页)"]
    A --> W["WorkshopFragment (成长)"]
    A --> H["HistoryFragment (记录)"]
    A --> S["SettingsFragment (我的空间)"]
    A --> P["AppResources (应用级容器)"]
    P --> DB["database 串行执行器"]
    DB --> SQL["EmoDatabaseHelper / SQLite"]
    P --> C["contextReads 上下文读取"]
    P --> T["retries 延迟重试调度"]
    P --> AI["AiSession (授权与写入代次)"]
    A --> D["DeepSeekClient"]
    D --> C
    D --> T
    D --> AI
    W --> G["GrowthProgress"]
    H --> E["HistoryExportRepository"]
    E --> B["BackupImporter"]
```

- **3 主 Tab + 头像设置页**：底栏精简为 `此刻`（`RadarFragment`）/ `节律`（`HistoryFragment`）/ `照顾`（`WorkshopFragment`），通过 `show`/`hide` 切换并按 tag 复用；`SettingsFragment`（「我的空间与隐私」）改由右上角圆形头像进入，保留返回与系统重建状态恢复。`MainNavigationPolicy` 结合保存的页签、设置可见状态与隐私模式决定恢复位置。
- **潮汐双主题自定义视图与纯逻辑层**：`MoodSpectrumPolicy` 负责滑块 `0..100` → 5 档情绪状态/精确参考分/双主题色阶与日桶光谱聚合（可脱离 Android 做 JVM 单测）；`MoodOrbView` 与 `MoodSpectrumChartView` 采用自定义 Canvas 绘制，`onDraw` 零对象分配，离开窗口自动停动画并尊重系统关闭动画设置。
- **执行器与容器隔离**：`AppResources` 持有应用级数据库助手、授权状态和三个执行器——数据库串行队列、AI 上下文读取队列与延迟重试队列——在 `super.onCreate()` 之前即可安全访问，避免系统重建时 Fragment 拿到空执行器。这样可将重试退避与普通写入隔离，但仍需留意 SQLite 自身的锁竞争。
- **资源边界与现状**：相机执行器绑定界面生命周期，Activity 销毁时统一释放相机、语音等资源并取消在途 AI 请求。四页常驻减少了切页重建，但也提高了视图驻留成本；`MainActivity` 目前仍承担较多协调职责，后续可继续按场景下沉。
- **纯逻辑抽离**：`GrowthProgress` 负责等级与区间进度计算（零记录返回 `0`，最小可见宽度交由视图层处理），`GrowthJourneyMessage` 负责文案映射，均可脱离 Android 运行 JVM 单元测试。

## 2. AI 授权、代次取消与写入一致性

```mermaid
sequenceDiagram
    participant U as 用户
    participant S as AiSession
    participant D as DeepSeekClient
    participant Q as 数据库队列
    U->>S: 保存个人密钥并单独开启授权
    D->>S: begin 注册取消回调
    alt 未授权或已有活动请求
        S-->>D: 拒绝启动
    else 允许启动
        D->>D: 记录 generation，异步读取最小上下文
        D->>D: 发送、重试与回调均核对代次和授权
        opt 结果需要落库
            S->>Q: enqueueWrite 捕获当前 epoch
        end
        opt 撤回授权、换钥或清空记忆
            U->>S: 使旧任务失效
            S->>S: epoch 递增
            S-->>D: 取消活动 Call 与待执行重试
        end
        Q->>S: 写入前复核授权与 epoch
        S-->>Q: 过期则直接跳过
    end
```

- **双重代次保护**：`AiSession` 串行处理授权变更与请求登记。`DeepSeekClient` 的 `generation` 约束网络回调是否仍有效，`AiSession` 的 `epoch` 约束排队的数据库写入是否过期。成功更换或清除密钥会重置授权；撤回或清除持久化失败时，当前进程也会立即禁止外发（fail-closed）。
- **清空记忆防回写**：记录页「清空记忆」会保留授权与密钥，同时取消当前活动请求、待重试任务并递增 `epoch`，避免迟到的 AI 响应将已删除内容重新写回数据库。
- **边界说明**：取消只能阻止本地后续请求与落库，无法收回已发往服务方的数据，也不能回滚已经开始执行的写入。系统语音识别由设备识别服务提供，其离线能力与隐私处理取决于具体设备和提供方。

## 3. 本地存储、备份事务与崩溃脱敏

```mermaid
flowchart TD
    A["用户确认追加恢复"] --> B["BackupImporter 严格解析 JSON"]
    B --> C{"非空数组且无尾随内容"}
    C -->|否| D["拒绝导入"]
    C -->|是| E["beginTransaction"]
    E --> F["逐条校验字段并通过 insertOrThrow 插入"]
    F -->|非法字段或写入异常| G["不标记成功，仅记脱敏错误类型"]
    F -->|全部完成| H["setTransactionSuccessful"]
    G --> I["finally 调用 endTransaction"]
    H --> I
    I --> J["未标记则回滚，已标记则提交"]
```

- **异常防泄露与事务回滚**：`EmoDatabaseHelper` 与 `HistoryExportRepository` 均采用 `insertOrThrow()` 替代 `insert()`，规避 Android 36 `SQLiteDatabase.insert()` 在异常路径下把完整 `ContentValues`（含日记或 AI 正文）打印至 Logcat 的风险。`HistoryExportRepository` 负责适配 SQLite 事务：任一条记录校验或写入失败即整批回滚。
- **备份兼容与限制**：恢复时读取 `Downloads/心镜` 下最新的 JSON，若目录不存在或无 JSON 文件则回退检查旧目录 `Downloads/EmoScope`；旧备份缺少 `positive` 字段时默认沿用 `1`。当前策略为整批追加，重复导入会产生重复记录并影响统计；文件先在内存解析，超大备份会增加内存占用。默认情绪记录以 `MM-dd HH:mm` 存储时间，跨年回顾仍存在年份歧义。
- **隐私与日志脱敏**：系统自动备份已关闭，旧版备份规则及 Android 12+ 的云备份/设备迁移规则均排除私有数据；但应用私有 SQLite 数据库目前未单独启用整库加密。手动导出文件可能包含日记正文，请由用户自行妥善保管。`CrashHandler` 在私有目录最多保留 5 份崩溃日志，`CrashLogFormatter` 仅记录时间、线程名、异常类型与堆栈帧，省略异常消息及附加异常（使用中同样应避免在线程名中放入用户内容）。

## 4. 本地验证与兼容性诊断

- **构建与检查**：在独立纯英文临时目录使用 JDK 21、Gradle 8.13 离线执行 `testDebugUnitTest`、`assembleDebug`、`lintDebug`。最终 **120 个 JVM 单元测试全部通过**（38 个测试类，0 失败、0 跳过），Debug APK 构建成功，Lint 为 **0 错误、358 警告**（较基线 451 条减少 93 条，未关闭任何规则）。
- **CI 工作流**：已提供 `.github/workflows/android-ci.yml`（push/PR 触发，JDK 21、Gradle 8.13，不依赖未提交的 wrapper JAR，并上传测试与 Lint 报告）。本地已通过 YAML 解析检查，尚未在 GitHub Actions 远端实跑。
- **16 KB 内存页兼容性风险（已定位、未强升）**：三条 `Aligned16KB` Lint 警告均指向 `com.google.mediapipe:tasks-vision:0.10.14`；进一步检查最终 APK 的 `arm64-v8a` ELF 程序头，发现两个原生库的 `PT_LOAD` 段对齐均为 `0x1000`（4 KB）：

| `arm64-v8a` 原生库 | 来源依赖 | `PT_LOAD` 段 `p_align` |
| --- | --- | --- |
| `libmediapipe_tasks_vision_jni.so` | MediaPipe `tasks-vision:0.10.14` | 2 段均为 `0x1000`（4 KB） |
| `libimage_processing_util_jni.so` | AndroidX `camera-core:1.3.1` | 4 段均为 `0x1000`（4 KB） |

仅调整 APK 打包对齐无法修复 `.so` 内部段对齐。本轮为保持稳定未强制升级大版本依赖；后续应逐项评估支持 16 KB 的 MediaPipe 与 CameraX 版本，核验打包后的 ELF 与 ZIP 对齐，并在 16 KB arm64 真机或镜像上回归冷启动、相机预览、帧处理与模型推理。当前 x86 模拟器验收无法证明 16 KB 兼容性。

## 5. 演示数据与界面验收

- 在开启飞行模式并断开 Wi-Fi/移动网络的隔离模拟器中，仅通过临时调试脚本向应用私有目录写入 10 条虚构记录（跨 7 天，含 1 条演示日记），生产代码不含任何演示数据入口。
- 记录页分值为启发式参考值：未解析到情绪百分比时按积极标记取 `75` 或 `25`，横轴按记录顺序等距排列。
- 已完成首页、成长、记录、设置、隐私中心及快速记录弹窗的浅/深色检查，并复测主题切换与筛选；未调用外部 AI，也未开展真实传感器精度或医疗有效性评估。

[此刻浅色](../screenshots/tidal/now_light.png) | [此刻深色](../screenshots/tidal/now_dark.png) | [节律浅色](../screenshots/tidal/rhythm_light.png) | [节律深色](../screenshots/tidal/rhythm_dark.png) | [照顾浅色](../screenshots/tidal/care_light.png) | [照顾深色](../screenshots/tidal/care_dark.png)
