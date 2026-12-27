# 剪迹（ClipHistory）

一个只在本机运行的 Android 剪贴板历史管理器：自动记录连续复制的内容，**列表按天分组**（今天 / 昨天 / 具体日期），支持批量选择并合并复制，**合并结果不会再次进入历史列表**；所有记录保留 3 天后自动清除；应用没有联网权限，后台复制检测只依赖无障碍服务。

- 应用名：**剪迹**
- 包名：`com.cliphistory.app`
- 版本：`1.1.0`（versionCode 2，新增按天分组）
- 安装包：GitHub Releases [v1.1.0](https://github.com/our16/clip-history/releases/tag/v1.1.0) 附件 `ClipHistory-v1.1.0.apk`（6.57 MB，已签名 release 包）；本地工作区也保留在 `dist/ClipHistory-v1.1.0.apk`
- 最低系统：Android 8.0（API 26）；目标 API 36；已在 Android 15（API 35）模拟器上完整实测

## 安装

从 [Releases](https://github.com/our16/clip-history/releases/latest) 下载 `ClipHistory-v1.1.0.apk` 后传到手机安装；或自行构建后：

```bash
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

也可以把 APK 传到手机后直接点击安装（自签名安装包需要允许“安装未知应用”）。已安装 1.0.0 的设备可直接覆盖升级，历史记录与无障碍授权保留。

- SHA-256：`76d36c2e6ce3cca9df898208142ad95c53d7899b8c3e399dcd7228e377491a58`
- 签名证书 SHA-256：`1C:BF:C3:B8:B1:97:B3:8A:78:B5:A2:37:68:6D:C7:53:0F:AA:82:4D:6F:2A:E6:48:52:B9:2B:0B:A4:85:BF:3C`

首次打开后：

1. 点 **「去开启」**（或「去开启复制检测」），系统会跳到无障碍设置里的 **剪迹 · 复制检测**。
2. 打开开关，在系统确认框中点 **Allow / 允许**。
3. 返回剪迹，顶部显示“复制检测已开启”。之后在任意应用中复制文字即可自动记录。
4. 如果无障碍开关是灰色的：系统设置 → 应用 → 剪迹 → 右上角 ⋮ → **允许受限设置**，再重新打开。

> 即使不开启复制检测，每次打开剪迹时也会读取一次当前剪贴板，补记刚刚复制的内容；但只有开启无障碍后才能在后台连续记录。

## 界面

| 首次使用 | 历史列表 | 批量选择 |
|---|---|---|
| ![首次使用](docs/screenshots/01-onboarding.png) | ![历史列表](docs/screenshots/02-history.png) | ![批量选择](docs/screenshots/03-batch-select.png) |

| 合并预览 | 合并复制后（不写入列表） | 深色主题 |
|---|---|---|
| ![合并预览](docs/screenshots/04-merge-sheet.png) | ![合并结果](docs/screenshots/05-merged-notice.png) | ![深色主题](docs/screenshots/06-dark-mode.png) |

按天分组（多日历史示例，过期超过 72 小时的记录已自动清除）：

| 按天分组（上部） | 按天分组（下部） |
|---|---|
| ![按天分组-今天与昨天](docs/screenshots/07-day-groups.png) | ![按天分组-具体日期](docs/screenshots/08-day-groups-bottom.png) |

## 需求对照

| 需求 | 实现 | 验证 |
|---|---|---|
| 查看连续的复制列表 | 任意应用复制的文本自动入库，最新在前；显示时间、来源应用、字数、剩余保留时间；重复文本只移到最前，不产生重复条目 | Chrome 连续复制多条 → 列表顺序、来源、字数正确；重复复制后仍为原条数 |
| 按天分组 | 按本地日期分组，日期从新到旧，组内从新到旧；“今天”“昨天”优先，更早显示“M月d日 周X”，跨年带年份；分组标题可吸顶，显示当天条数；卡片内只显示时分，不再重复日期；跨午夜自动重新分组 | 注入跨 4 天的历史记录 → 显示“今天 1 条 / 昨天 2 条 / 12月25日 周五 1 条 / 12月24日 周四 2 条”，80 小时前的过期记录被删除；多选、合并、升级安装后分组均正常；新增 `DayGroupsTest` 4 个用例 |
| 批量选择某一批复制历史 | 顶栏批量选择图标或长按条目进入多选；支持逐条勾选、全选/取消全选、批量删除；点「合并复制」可调整顺序（默认按复制时间早→晚，或按点选顺序）和分隔方式（换行/空行/空格/直接相连），带预览 | 2 条、4 条、6 条（跨天分组）多选合并均通过；合并预览字符数与系统剪贴板预览一致 |
| 批量选择的复制内容不要出现在列表 | 本应用写入的剪贴板带 `ClipData` extras 标记 + 时间戳 + 文本哈希三重防回录；合并结果和单条复制都不会调用历史写入 | 合并前后数据库行数不变（2→2、4→4）；切换应用触发后台补读后仍不变；release 包同样验证（界面保持 2 条） |
| 本地保留 3 天 | 每条记录 72 小时过期；在应用启动、新增记录、解锁、界面每 30 秒检查时清理；界面显示“剩 X天X小时” | 注入 4 天前、3 天零 5 分钟前的记录 → 启动后被清除；71 小时前的记录保留并显示“剩 59 分钟” |
| 整个过程不需要联网 | 清单中无 `INTERNET` 等任何网络权限，不引入网络库；关闭系统备份与换机迁移；数据仅写入应用私有 SQLite | `aapt2 dump permissions` 仅见 AndroidX 自动生成的签名级权限；断网模拟器完整运行 |
| 只需要该有的复制检测权限 | 不申请存储、悬浮窗、通知、位置等权限；唯一需要用户开启的是无障碍服务；不监听按键、不申请悬浮窗权限（探针窗口由无障碍服务创建） | 安装后权限列表为空；仅开启无障碍即可后台记录 |
| 先调研现有项目再出 APK | 分析 ClipDock、Cupy、Klipino、easy-clipboard、Copypus、ClipShare 等；复用 MIT 许可的 ClipDock 焦点探针思路，编写面向手机的轻量应用并产出签名 APK | 见下文“现有项目调研” |

## 现有项目调研

开始实现前先检索并克隆分析了多个公开 Android 剪贴板项目（克隆与 APK 仅放在 `research/`，已加入 `.gitignore`，不进入构建与发布包）：

| 项目 | 许可 | 做法与结论 |
|---|---|---|
| [MistPeakLab/ClipDock](https://github.com/MistPeakLab/ClipDock) | MIT | 最接近的需求：无障碍检测复制 → 1×1 透明焦点探针读剪贴板；支持多选合并粘贴/复制、完全离线。但面向 Android 14+ 平板 + 实体键盘（Win+V 面板），功能极多（文库、小部件、悬浮球、加密备份等），没有 3 天保留期。**本项目复用其 MIT 许可的探针思路与事件识别框架，重写为手机优先的轻量应用。** |
| [dagimg-dot/Cupy](https://github.com/dagimg-dot/Cupy) | GPL-3.0 | 极简本地历史 + 边缘把手/面板，保留 500 条；同样使用焦点探针。GPL 且无批量合并、无 3 天保留、无列表多选。仅参考公开的 `spec/capture.md` 思路，未复制代码。 |
| [saroo98/klipino](https://github.com/saroo98/klipino) | GPL-3.0 | 功能丰富（文本/图片、文件夹、搜索），后台记录依赖 Shizuku，不符合“仅无障碍”的约束。 |
| [Qutaiba-Khader/easy-clipboard](https://github.com/Qutaiba-Khader/easy-clipboard) | 未声明 | 输入法 + PROCESS_TEXT + 前台服务 + 可选 Shizuku 多路径，通用后台捕获依赖 Shizuku。 |
| [emilioaugust/Copypus](https://github.com/emilioaugust/Copypus) | MIT | 无障碍 + 轮询、图片/收藏等大量功能；无 3 天保留与批量合并原样排除。 |
| [aa2013/ClipShare](https://github.com/aa2013/ClipShare) | GPL-3.0 | Flutter 跨设备同步；后台捕获依赖系统日志/隐藏 API，且包含网络同步，不符合离线约束。 |

结论：现成项目证明“无障碍 + 焦点探针”在 Android 10+ 无 root/Shizuku 条件下可行，但没有一个同时满足 **手机优先 + 3 天保留 + 批量合并复制不回录 + 零网络/最小权限 + 单条/批量复制均不污染历史**。因此以 ClipDock 的 MIT 方案为基础编写了本应用，依赖只有 AndroidX / Compose。

## 权限与隐私

APK 合并后的清单中没有 `INTERNET`、`ACCESS_NETWORK_STATE`、存储、`SYSTEM_ALERT_WINDOW`、`POST_NOTIFICATIONS` 等权限；只存在：

- `com.cliphistory.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`：AndroidX Core 自动生成的 **signature 级**权限，仅用于约束本应用自己的动态广播接收器，不需要用户授予。
- 无障碍服务 `ClipWatcherService`：由系统以 `BIND_ACCESSIBILITY_SERVICE` 绑定，用户在系统设置中手动开启。
- `<queries>` 声明（非权限）：只用于把复制来源的包名解析成应用名称。
- `android:allowBackup="false"` + `dataExtractionRules` / `fullBackupContent="false"`：记录不参与云备份和换机迁移。

服务只做以下事情：

1. 接收复制相关事件：点击“复制/剪切”按钮、系统剪贴板预览出现（Android 13+ 的主要信号）、“已复制”提示、选区消失、长按菜单后点击、切换应用/解锁后的补读。
2. 当前台没有焦点时，创建一个 1×1 像素、不可触摸、不弹出输入法的 `TYPE_ACCESSIBILITY_OVERLAY` 透明探针窗口；它在获得焦点的一瞬间读取系统剪贴板，然后立即移除（约 0.1~0.7 秒内完成）。
3. 把读到的文本按上述“本应用写入不回流”规则过滤后交给本地仓库。

服务**不记录按键、不保存界面上的其他文字、不写任何剪贴板内容日志**（release 包不输出日志）；`ClipWatcherService` 未声明 `flagRequestFilterKeyEvents`。

需要知道的系统行为：

- 每次读取剪贴板时，Android 13+ 会弹出系统隐私提示（模拟器英文为 “剪迹 pasted from your clipboard”）。这是系统对剪贴板读取的强制提示，无法由应用关闭；可在系统“隐私 → 显示剪贴板访问权限”中关闭该提示。
- 部分银行类应用检测到无障碍服务开启后会拒绝运行，这是系统/银行应用的限制，可临时关闭剪迹的复制检测。
- 少数深度定制系统可能限制后台无障碍服务；如遇到记录中断，可在系统设置中允许剪迹自启动、不限制电池，并确认无障碍开关仍开启。

## 技术实现

```
AccessibilityService (ClipWatcherService)
  ├─ 识别复制信号 → 350ms 防抖合并 → 前台直接读 / 1×1 焦点探针
  ├─ ClipboardAccess：读时间戳/extras → 过滤自身写入、敏感标记、非文本、超长
  └─ ClipRepository：单线程 SQLite（clips.db）→ StateFlow<List<ClipEntry>>
                                     │
MainActivity → HistoryApp (Compose) ─┘  3 天过期清理、搜索、按天分组、多选、合并预览
```

关键设计：

- **按天分组**（`DayGroups`）：`HistoryApp` 用 `LocalDate` 按设备时区把当前筛选结果分组，日期倒序、组内按 `createdAt`/`id` 倒序；`stickyHeader` 显示“今天 / 昨天 / M月d日 周X / yyyy年M月d日 周X”和当天条数；卡片内时间改为 `HH:mm`，避免与分组标题重复。`now` 每 30 秒刷新，跨过午夜后“今天/昨天”标签会自动重算；搜索、多选、合并预览均作用于同一份分组结果。
- **自身写入三重过滤**（`ClipboardGuard`）：`ClipData.description.extras` 写入 `com.cliphistory.app.extra.OURS=true`；记录系统分配的 `ClipDescription.timestamp` 并同步为“已读时间戳”；系统不提供 timestamp 时使用 5 秒内的文本 SHA-256 兜底。任一命中即跳过，且跳过时同步已读时间戳，所以之后切换应用、解锁、重新打开剪迹都不会把合并结果当成新复制。
- **批量合并**：只在 `MergeSheet` 点击确认时调用 `ClipboardAccess.copyInternal(..., merged = true)` 写系统剪贴板，不调用 `ClipRepository`。合并前校验 UTF-8 字节数与字符数（上限 700,000 字节 / 500,000 字符，低于 Binder 约 1 MB 限制），过大时禁用按钮并提示。
- **3 天保留**：`Retention.DURATION_MS = 72h`；新增、启动、解锁补读、每 30 秒界面定时器都会触发 `purgeExpired`，删除 `created_at <= now - 72h` 的行。单条上限 500,000 字符，条数上限 2000 仅作保险。
- **来源应用**：记录复制时的前台包名（不含系统界面与输入法），界面用 `PackageManager` 解析为应用名；解析不到时显示包名，来源不明时省略。
- **敏感内容**：来源应用若在 `ClipDescription.extras` 标记 `android.content.extra.IS_SENSITIVE`，直接跳过不记录。
- **去重**：相同文本再次复制只更新 `created_at` 并移到最前，不产生重复行；SHA-256 建索引查找，再逐字符比对防哈希碰撞。

## 实测记录（Android 15 / API 35 模拟器）

- 单元测试 13 个全部通过：`./gradlew :app:testDebugUnitTest`（3 天边界、剩余时间、今天/昨天/更早文案、字数缩写、合并顺序与分隔符、剪贴板大小上限、多关键词搜索、按天分组标签/排序/跨年、HH:mm 时间格式）。
- 首次安装：引导页、去开启跳转系统无障碍设置、服务详情描述、系统确认框、允许后返回状态即时变为“已开启”。
- 后台采集：
  - Chrome 中带“复制”字样的按钮点击 → `CLICK_COPY` 探针 → 入库，来源显示 Chrome。
  - 不带复制字样的普通按钮触发 JS 复制 → 仅靠系统剪贴板预览 `SYSTEM_PREVIEW` → 入库（证明 Android 13+ 主路径有效）。
  - 连续复制 4 条 → 列表最新在前；重复复制一条 → 移到最前且总数不变。
  - 下拉/收起通知栏不再误触发探针（已排除 SystemUI 的 `FrameLayout` 通知栏窗口）。
- 列表功能：多关键词搜索、长按进入多选、全选/取消全选、删除选中、清空全部、帮助弹窗、深色主题均正常。
- 按天分组（v1.1.0）：
  - 模拟器时区为 GMT，注入跨 4 天的 7 条记录（其中 1 条为 80 小时前）：启动后 80 小时前的记录被清除，剩余 6 条显示为“今天 1 条 / 昨天 2 条 / 12月25日 周五 1 条 / 12月24日 周四 2 条”；卡片时间为 `HH:mm`，每张卡片仍显示来源与剩余保留时间。
  - 简化版单元测试覆盖“今天/昨天/跨年/星期”标签与组内排序。
  - 多选界面保留分组标题，全选 6 条后合并预览按“复制时间早→晚”跨天排列（131 字符），确认后顶部提示“已合并复制 6 条，未写入历史列表”，数据库仍为 6 行。
  - 从 v1.0.0 直接覆盖安装 v1.1.0：原有 2 条历史保留并显示在“今天 2 条”下，无障碍授权保留。
- 批量合并：
  - 2 条、4 条、6 条分别选择；预览顺序默认“复制时间早→晚”，分隔符可切换（换行/空行），字符数随分隔符正确变化；确认后顶部提示“已合并复制 N 条，未写入历史列表”，系统剪贴板预览显示合并文本。
  - 合并前后数据库/界面条数保持不变；之后切换应用再回到剪迹，条数仍不变，没有出现合并文本。
  - 单条点击复制同样不新增记录。
- 未开启无障碍时打开应用：直接读取当前剪贴板，补记在 Chrome 中复制的内容。
- 3 天保留：修改 SQLite 注入 4 天前、3 天零 5 分钟前的记录，重新打开后自动删除；71 小时前的记录保留并显示“剩 59 分钟”。
- Release 包（签名版 v1.1.0）：卸载重装后验证分组（“今天 2 条”）、后台采集、多选合并、切换应用不回录等流程，均通过；`logcat -s ClipHistory:D` 无输出。
- APK 检查：`apksigner verify` 通过（APK Signature Scheme v2）；`aapt2 dump permissions` 无任何用户可授予权限。

未在实体手机和厂商定制系统上逐一验证；Android 10–14 的兼容路径已按官方行为与公开项目实现（复制提示、选区消失、应用切换补读），但仅在 API 35 上做了本轮真机级测试。

## 构建

环境：JDK 17、Android SDK Platform 36、Build Tools 36.0.0。项目自带 Gradle Wrapper（9.7.1）。

```bash
# 单元测试
./gradlew :app:testDebugUnitTest

# 调试包（debug 签名，可查看 ClipHistory 调试日志）
./gradlew :app:assembleDebug
# 输出：app/build/outputs/apk/debug/app-debug.apk

# 正式包
./gradlew :app:assembleRelease
# 输出：app/build/outputs/apk/release/app-release.apk
```

- `local.properties` 写入本机 `sdk.dir`（已在仓库中配置为 `C:\Android\Sdk`，不要提交到版本库）。
- 技术栈：Kotlin 2.0.21、AGP 8.7.2、Jetpack Compose BOM 2024.10.01、Material 3、SQLiteOpenHelper、StateFlow；无 Room/Hilt/网络库。
- 签名：读取项目根目录的 `keystore.properties`（`storeFile` 指向 `keystore/cliphistory-release.jks`），证书别名 `cliphistory`。`keystore.properties` 与 `keystore/` 已加入 `.gitignore`；**请妥善保存这两个文件**，丢失后无法用同一签名覆盖升级已安装的剪迹。文件缺失时 release 构建会退回 debug 签名，方便他人 clone 后直接编译。

## 目录结构

```
clip-history/
├── app/src/main/java/com/cliphistory/app/
│   ├── ClipApp.kt / MainActivity.kt
│   ├── capture/
│   │   ├── ClipWatcherService.kt    # 无障碍复制检测 + 1px 焦点探针
│   │   ├── ClipboardAccess.kt       # 剪贴板读写、敏感/自身写入过滤
│   │   ├── ClipboardGuard.kt        # 防回录标记持久化
│   │   └── AccessibilityUtil.kt
│   ├── data/
│   │   ├── ClipEntry.kt             # 数据模型 + Retention 3 天计算
│   │   ├── ClipDatabase.kt          # SQLite 表结构
│   │   └── ClipRepository.kt        # 串行读写、去重、上限、过期清理
│   ├── ui/
│   │   ├── ClipViewModel.kt
│   │   ├── HistoryApp.kt            # 主界面、按天分组、多选、对话框、通知条
│   │   ├── MergeSheet.kt            # 合并复制预览
│   │   └── theme/Theme.kt
│   └── util/                        # TextMerge / TimeText / DayGroups / AppLabels
├── app/src/test/...                 # 13 个 JVM 单元测试
├── docs/screenshots/                # 实测截图
├── dist/                            # SHA256SUMS.txt；APK 通过 GitHub Releases 发布，不入库
├── keystore/ + keystore.properties  # 发布签名（本地保留，不进版本库）
├── research/                        # 竞品克隆、APK、测试页与截图（gitignore）
├── LICENSE                          # MIT
├── THIRD_PARTY_NOTICES.md           # ClipDock MIT 全文等
└── README.md
```

## 已知限制

- 仅记录 **文本**；图片、文件、Intent 等非文本剪贴板内容会跳过。
- 后台捕获依赖系统发出可识别的复制信号；极少数不产生任何上述信号且随后直接切换应用以外操作的应用可能漏记，此时打开剪迹会自动补读当前剪贴板。
- 读取剪贴板会触发 Android 系统隐私提示（见上文）。
- 未在实体机型上做多厂商适配。
- 应用不会自动升级；分发或继续开发请遵守 `LICENSE` 与 `THIRD_PARTY_NOTICES.md`。
