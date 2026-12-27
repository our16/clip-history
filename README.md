# 剪迹（ClipHistory）

一个 Android 剪贴板历史管理器：自动记录连续复制的内容，**列表按天分组**（今天 / 昨天 / 具体日期），支持批量选择并合并复制，**合并结果不会再次进入历史列表**；所有记录保留 3 天后自动清除。连续快速点击复制时，每次点击都会单独排队读取，并针对微信小程序 / WebView 的长按菜单与自定义“已复制”提示、以及荣耀 MagicOS 等系统的非标准剪贴板浮层/系统 Toast 做了兼容；复制成功会在屏幕右侧显示 “+1” 悬浮动效；顶部会校验检测服务是否真正在运行，并提供“复制检测诊断”；内置基于 `index.json` 的检查更新与 APK 下载安装，更新索引/安装包指向 GitHub 与国内加速镜像。剪贴板历史只保存在本机，仅检查更新和下载更新包时联网；后台复制检测只依赖无障碍服务。

- 应用名：**剪迹**
- 包名：`com.cliphistory.app`
- 版本：`1.2.4`（versionCode 7：修复系统剪贴板隐私 Toast 被误当成复制信号的反馈噪声）
- 安装包：GitHub Releases [v1.2.4](https://github.com/our16/clip-history/releases/tag/v1.2.4) 附件 `ClipHistory-v1.2.4.apk`（6.60 MB，已签名 release 包）；本地工作区也保留在 `dist/ClipHistory-v1.2.4.apk`
- 最低系统：Android 8.0（API 26）；目标 API 36；已在 Android 15（API 35）模拟器上完整实测

## 安装

从 [Releases](https://github.com/our16/clip-history/releases/latest) 下载 `ClipHistory-v1.2.4.apk` 后传到手机安装；或自行构建后：

```bash
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

也可以把 APK 传到手机后直接点击安装（自签名安装包需要允许“安装未知应用”）。已安装 1.0.0 / 1.1.0 / 1.2.0 / 1.2.1 / 1.2.2 / 1.2.3 的设备可直接覆盖升级，历史记录保留；覆盖安装/应用内更新后 Android 可能会关闭无障碍服务，需要重新开启一次「剪迹 · 复制检测」。

- SHA-256：`f5966a99e4b0320a635f59c8485e5314e7577f7d6bc4f832539e88f6e7185e4e`
- 签名证书 SHA-256：`1C:BF:C3:B8:B1:97:B3:8A:78:B5:A2:37:68:6D:C7:53:0F:AA:82:4D:6F:2A:E6:48:52:B9:2B:0B:A4:85:BF:3C`

首次打开后：

1. 点 **「去开启」**（或「去开启复制检测」），系统会跳到无障碍设置里的 **剪迹 · 复制检测**。
2. 打开开关，在系统确认框中点 **Allow / 允许**。
3. 返回剪迹，顶部显示“复制检测已开启”。之后在任意应用中复制文字即可自动记录。
4. 如果无障碍开关是灰色的：系统设置 → 应用 → 剪迹 → 右上角 ⋮ → **允许受限设置**，再重新打开。

> 即使不开启复制检测，每次打开剪迹时也会读取一次当前剪贴板，补记刚刚复制的内容；但只有开启无障碍后才能在后台连续记录。

### 内置更新

- 右上角菜单 → **检查更新**；另外应用每次启动/打开后最多每 24 小时自动检查一次，没有更新或断网时保持静默。
- 更新索引 `index.json` 位于仓库根目录。应用会查询下面三个国内加速镜像（带时间戳参数尽量绕过 CDN 缓存），取 `versionCode` 最高的有效索引；三个镜像都失败时才直连 GitHub Raw：
  1. `https://gh-proxy.com/https://raw.githubusercontent.com/our16/clip-history/main/index.json`
  2. `https://ghfast.top/https://raw.githubusercontent.com/our16/clip-history/main/index.json`
  3. `https://cdn.jsdelivr.net/gh/our16/clip-history@main/index.json`
  4. `https://raw.githubusercontent.com/our16/clip-history/main/index.json`（兜底）
- `index.json` 的 `latest.apk.urls` 同时列出下载地址：gh-proxy、ghfast、ghproxy.net 三个加速镜像优先，GitHub Releases 直链兜底；某个地址返回错误、大小不符或 SHA-256 不符时自动换下一个。
- 下载完成后校验文件大小、SHA-256、APK 包名与 `versionCode`，再通过 FileProvider 交给系统安装器；首次使用需允许剪迹“安装未知应用”。
- 更新检查只发送普通 HTTP 请求（`User-Agent: ClipHistory/版本号`），不携带任何剪贴板历史、账号或设备标识。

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

内置更新（release v1.2.0 通过生产索引与国内镜像在线升级到 v1.2.1 的实测截图）：

| 发现新版本 v1.2.1 | 从 gh-proxy 镜像下载 | 下载并通过校验，等待安装 |
|---|---|---|
| ![发现新版本](docs/screenshots/09-update-dialog.png) | ![下载进度](docs/screenshots/10-update-progress.png) | ![准备安装](docs/screenshots/11-update-ready.png) |

复制成功反馈与诊断（v1.2.2）：

| 复制成功 “+1” 悬浮动效 | 复制检测诊断（不含剪贴板正文） |
|---|---|
| ![+1 动效](docs/screenshots/12-plus-one.png) | ![复制检测诊断](docs/screenshots/13-diagnostics.png) |

## 需求对照

| 需求 | 实现 | 验证 |
|---|---|---|
| 查看连续的复制列表 | 任意应用复制的文本自动入库，最新在前；显示时间、来源应用、字数、剩余保留时间；重复文本只移到最前，不产生重复条目 | Chrome 连续复制多条 → 列表顺序、来源、字数正确；重复复制后仍为原条数 |
| 连续点击复制都要统计（含微信小程序 / WebView） | 复制信号改为 FIFO 队列：带“复制/剪切”的每次点击、长按后的第一次点击、每次系统预览、“已复制/内容已复制”提示或补漏点击都独立入队、逐个探测读取。长按点击与弱信号不会再压制后续的系统预览/“已复制”提示；应用自定义的“已复制”提示窗口也会被识别；重复提示探针读到旧内容立即让位，不再阻塞后续点击 | 带复制字样 5 连点（约 150ms）5/5；无标签 3 连点 3/3；无标签且延迟 250ms 才写入剪贴板的 3 连点 3/3；更快（约 70ms）的极端连点可捕获较新多条；详见“实测记录” |
| 内置更新逻辑与 index.json | 根目录提供 `index.json`；应用依次查询 gh-proxy、ghfast、jsDelivr 三个镜像索引并取 versionCode 最高者（都失败再试 GitHub Raw），读取 `latest.apk.urls` 中镜像/直链下载；校验大小、SHA-256、包名与 versionCode 后调起系统安装器；支持菜单手动检查与每 24 小时自动检查 | 单元测试覆盖索引解析与拒绝非法索引；模拟器 debug 构建连接本地 mock 索引：自动弹出更新、下载、SHA/包名校验通过、进入“准备安装”；release 校验使用同一解析与下载实现 |
| 按天分组 | 按本地日期分组，日期从新到旧，组内从新到旧；“今天”“昨天”优先，更早显示“M月d日 周X”，跨年带年份；分组标题可吸顶，显示当天条数；卡片内只显示时分，不再重复日期；跨午夜自动重新分组 | 注入跨 4 天的历史记录 → 显示“今天 1 条 / 昨天 2 条 / 12月25日 周五 1 条 / 12月24日 周四 2 条”，80 小时前的过期记录被删除；多选、合并、升级安装后分组均正常；新增 `DayGroupsTest` 4 个用例 |
| 荣耀 MagicOS / 非标准剪贴板预览 | 跟踪最近一次普通应用点击；点击后 900ms 内出现的 `systemui` / `android` 小型 `FrameLayout` / `RelativeLayout` / `LinearLayout` 窗口按复制预览候选（`SYSTEM_OVERLAY`）入队并等待剪贴板更新；点击后 1.5s 内出现的系统 Toast（`pkg=android` 或 `systemui`，即使文案不含“已复制”）也作为复制候选（`COPIED_TOAST`） | 根据用户提供的荣耀 MagicOS + 微信小程序诊断日志复现路径：`VIEW_CLICKED com.tencent.mm` → `WINDOW_STATE_CHANGED systemui RelativeLayout text=0` → `NOTIFICATION_STATE_CHANGED android Toast`；旧版无信号入队，只有 `APP_SWITCH` 后才读到最新；v1.2.3 两个启发式信号均会入队读取 |
| 复制成功 +1 悬浮动效 | 每次成功读取并记录新内容后，由无障碍服务用 `TYPE_ACCESSIBILITY_OVERLAY` 在屏幕右侧显示绿色 “+1” 胶囊，上浮并淡出约 1.2 秒；`FLAG_NOT_FOCUSABLE` + `FLAG_NOT_TOUCHABLE`，不抢焦点、不拦截触摸，不申请 `SYSTEM_ALERT_WINDOW`；连续复制会重置动画 | Chrome 复制成功后右侧出现 “+1” 并约 1.2 秒后消失；不产生额外焦点/输入干扰；调试日志无窗口异常 |
| 授权状态真实检测 | 不再只看系统设置字符串：同时校验 `ClipWatcherService` 实例是否存活，区分 `OFF / ON / STALE`。`STALE`（系统显示已授权但服务未运行）时顶部显示“复制检测未运行”并提供“重新开启”；服务声明 `stopWithTask=false`；帮助和更新完成提示说明系统会在强行停止、划掉最近任务、覆盖安装/更新后停用无障碍，并给出自启动/电池无限制/锁定最近任务等建议 | 开启后显示“复制检测已开启”；`adb shell am force-stop` 后系统清空授权，重开显示“开启复制检测”；系统列表仍含剪迹但实例未存活时走 STALE 分支 |
| 复制检测诊断 | 内存环形缓冲最多 240 条，记录时间、事件类型、包名、类名、文字条数、触发信号、探针读取结果与动效显示，不包含剪贴板正文与窗口正文；点击/通知/播报事件附带至多 30 字按钮或提示文案；菜单进入可查看、清空、一键“复制诊断” | 诊断页显示“系统授权：已开启 · 服务状态：运行中”及 Chrome 复制过程的事件/信号/探针/动效记录；`复制诊断` 可写入剪贴板反馈 |
| 批量选择某一批复制历史 | 顶栏批量选择图标或长按条目进入多选；支持逐条勾选、全选/取消全选、批量删除；点「合并复制」可调整顺序（默认按复制时间早→晚，或按点选顺序）和分隔方式（换行/空行/空格/直接相连），带预览 | 2 条、4 条、6 条（跨天分组）多选合并均通过；合并预览字符数与系统剪贴板预览一致 |
| 批量选择的复制内容不要出现在列表 | 本应用写入的剪贴板带 `ClipData` extras 标记 + 时间戳 + 文本哈希三重防回录；合并结果和单条复制都不会调用历史写入 | 合并前后数据库行数不变（2→2、4→4）；切换应用触发后台补读后仍不变；release 包同样验证（界面保持 2 条） |
| 本地保留 3 天 | 每条记录 72 小时过期；在应用启动、新增记录、解锁、界面每 30 秒检查时清理；界面显示“剩 X天X小时” | 注入 4 天前、3 天零 5 分钟前的记录 → 启动后被清除；71 小时前的记录保留并显示“剩 59 分钟” |
| 剪贴板记录本地保存、不联网上传 | 剪贴板历史只写入应用私有 SQLite 并保留 3 天；不引入第三方网络库，更新用系统 `HttpURLConnection` 只访问 GitHub / 镜像；关闭系统备份与换机迁移 | 断网时记录、搜索、合并、3 天清理全部正常；更新检查失败不影响任何剪贴板功能 |
| 只需要该有的复制检测权限 | 复制检测只依赖用户手动开启的无障碍服务，不监听按键、不申请悬浮窗权限（探针窗口由无障碍服务创建）；不申请存储、通知、位置权限。为内置更新额外声明普通权限 `INTERNET` 与 `REQUEST_INSTALL_PACKAGES`（“安装未知应用”），仅更新流程使用 | 除更新相关的两个普通权限与 AndroidX 签名级权限外无其他权限；不开启无障碍时仅支持打开应用时补读当前剪贴板 |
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

结论：现成项目证明“无障碍 + 焦点探针”在 Android 10+ 无 root/Shizuku 条件下可行，但没有一个同时满足 **手机优先 + 3 天保留 + 批量合并复制不回录 + 剪贴板数据零上传/最小权限 + 单条/批量复制均不污染历史**。因此以 ClipDock 的 MIT 方案为基础编写了本应用，依赖只有 AndroidX / Compose。

## 权限与隐私

APK 合并后的清单包含以下权限（`aapt2 dump permissions` 可复核）：

- `android.permission.INTERNET`：**仅**用于检查更新与下载更新包（`update/UpdateRepository` 使用系统 `HttpURLConnection`）。无障碍复制检测服务本身没有任何网络代码，剪贴板文本、来源、历史数量等都不会发送到网络。
- `android.permission.REQUEST_INSTALL_PACKAGES`：**仅**用于在下载并校验更新包后调起系统安装器；首次安装更新时系统会要求用户允许剪迹“安装未知应用”。
- `com.cliphistory.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`：AndroidX Core 自动生成的 **signature 级**权限，仅用于约束本应用自己的动态广播接收器，不需要用户授予。
- 无障碍服务 `ClipWatcherService`：由系统以 `BIND_ACCESSIBILITY_SERVICE` 绑定，用户在系统设置中手动开启。
- 不申请存储、`SYSTEM_ALERT_WINDOW`、`POST_NOTIFICATIONS`、位置、`ACCESS_NETWORK_STATE` 等权限。
- `<queries>` 声明（非权限）：用于把复制来源的包名解析成应用名称，以及查找系统安装器。
- `android:allowBackup="false"` + `dataExtractionRules` / `fullBackupContent="false"`：记录不参与云备份和换机迁移。

> 更新索引与安装包都通过 HTTPS 获取；release 构建禁用明文流量。debug 构建才会为模拟器本地 mock 索引放开明文流量，并优先读取 `BuildConfig.DEBUG_UPDATE_INDEX_URL`。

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
  ├─ 识别复制信号 → 去重(同一次复制) → FIFO 队列 → 逐个：前台直接读 / 1×1 焦点探针
  ├─ ClipboardAccess：读时间戳/extras → 过滤自身写入、敏感标记、非文本、超长
  └─ ClipRepository：单线程 SQLite（clips.db）→ StateFlow<List<ClipEntry>>
                                     │
MainActivity → HistoryApp (Compose) ─┘  3 天过期清理、搜索、按天分组、多选、合并预览
      │
      └─ ClipViewModel → UpdateRepository（index.json → 镜像下载 → SHA-256/APK 校验）→ 系统安装器
```

关键设计：

- **连续点击队列与微信/WebView 兼容**（`ClipWatcherService`）：复制信号不再合并成一次。带“复制/剪切”字样的每次点击（`CLICK_COPY`）作为独立强信号；无标签按钮的点击（`RECENT_TAP`）、选区消失（`SELECTION_END`）、**长按后的第一次点击**（`LONG_CLICK`，微信小程序/WebView 菜单里的复制常拿不到文字标签）作为明确的弱信号；系统剪贴板预览（`SYSTEM_PREVIEW`）与应用/系统自定义的“已复制、内容已复制、复制成功、Copied”提示（`COPIED_TOAST`，含窗口事件、通知/播报事件和点击文字，长度 ≤100 字）作为辅助强提示。工作线程按 FIFO 逐个读取，点击延迟 0ms，探针在 35/80/150/250ms 主动轮询、380ms 超时。
  - 去重规则只合并同一次复制：辅助提示紧跟强点击（≤250ms）或另一条辅助提示（<140ms）时合并；**补漏信号（切应用/解锁）与弱信号绝不压制后续的预览/“已复制”提示**，避免“先读了一次旧内容，真正的复制提示又被当成重复”导致漏记（微信小程序复制常见此路径）。
  - 若队列里还有下一次点击，或当前是补漏/预览/提示信号，第一次读到旧内容就立即结束探针，不阻塞后面的信号；只有队列为空且是明确的点击/长按/补漏点击时，才等待到超时以兼容异步写入剪贴板的应用（实测 250ms 延迟仍可捕获）。
  - `clickLabel` 向下查找 3 层、最多 20 个节点，尽量从 WebView/XWeb 的按钮子树里找出“复制”文字。
  - **MagicOS / 非标准系统提示兼容**：`onViewClicked` 记录最近一次普通应用点击（`lastAppClickAt/Pkg`）；`onWindowStateChanged` 中，若 `systemui` / `android` 的 `FrameLayout`、`RelativeLayout`、`LinearLayout`（文字条数 ≤2）出现在应用点击后 900ms 内，则作为 `SYSTEM_OVERLAY` 弱候选入队；`onCopiedMessage` 中，若系统 Toast 出现在非桌面应用点击后 1.5s 内，即使文字不在“已复制”词表内也作为 `COPIED_TOAST` 候选。
  - **忽略本应用自己的剪贴板隐私 Toast**：每次探针读取后系统会弹“剪迹正在访问剪贴板 / 剪迹 pasted from your clipboard”。`onCopiedMessage` 用文案匹配（`正在访问剪贴板`、`pasted from your clipboard`、含“剪迹+剪贴板”）与 `lastOwnClipboardReadAt`（读取后 800ms 内）双重过滤，并把来自桌面/负一屏（`homePackages`）的点击排除在系统 Toast 候选之外，避免“读取 → 隐私 Toast → 再读取”的循环与错误来源。
- **按天分组**（`DayGroups`）：`HistoryApp` 用 `LocalDate` 按设备时区把当前筛选结果分组，日期倒序、组内按 `createdAt`/`id` 倒序；`stickyHeader` 显示“今天 / 昨天 / M月d日 周X / yyyy年M月d日 周X”和当天条数；卡片内时间改为 `HH:mm`，避免与分组标题重复。`now` 每 30 秒刷新，跨过午夜后“今天/昨天”标签会自动重算；搜索、多选、合并预览均作用于同一份分组结果。
- **+1 悬浮动效**（`ClipWatcherService.showPlusOne`）：仅在 `ClipboardAccess.capture()` 返回 `STORED` 时触发（直接读取与探针两条路径都会调用）；用 `TYPE_ACCESSIBILITY_OVERLAY` 的 `TextView` 胶囊 + `ValueAnimator` 做入场（0.15）/保持/上浮淡出（0.78~1.0），总时长 1.2 秒；动画结束或服务断开时移除窗口；重复触发会取消旧动画并在同一窗口上重播。
- **真实授权状态与诊断**（`AccessibilityUtil.captureState`、`CaptureDiag`）：`captureState` 同时检查系统 `ENABLED_ACCESSIBILITY_SERVICES` 与 `ClipWatcherService.instance`，返回 `OFF / ON / STALE`；ViewModel 在 `onResume` 做 450ms 与 1750ms 延迟复查，并在每 30 秒定时任务中刷新，避免服务刚被系统拉起时误报。`CaptureDiag` 只保存事件元数据与读取结果（最多 240 条；点击/通知/播报事件附带 ≤30 字文案，`WINDOW_STATE_CHANGED` 不记录文字），供“复制检测诊断”弹窗展示和复制反馈。
- **自身写入三重过滤**（`ClipboardGuard`）：`ClipData.description.extras` 写入 `com.cliphistory.app.extra.OURS=true`；记录系统分配的 `ClipDescription.timestamp` 并同步为“已读时间戳”；系统不提供 timestamp 时使用 5 秒内的文本 SHA-256 兜底。任一命中即跳过，且跳过时同步已读时间戳，所以之后切换应用、解锁、重新打开剪迹都不会把合并结果当成新复制。
- **批量合并**：只在 `MergeSheet` 点击确认时调用 `ClipboardAccess.copyInternal(..., merged = true)` 写系统剪贴板，不调用 `ClipRepository`。合并前校验 UTF-8 字节数与字符数（上限 700,000 字节 / 500,000 字符，低于 Binder 约 1 MB 限制），过大时禁用按钮并提示。
- **3 天保留**：`Retention.DURATION_MS = 72h`；新增、启动、解锁补读、每 30 秒界面定时器都会触发 `purgeExpired`，删除 `created_at <= now - 72h` 的行。单条上限 500,000 字符，条数上限 2000 仅作保险。
- **来源应用**：记录复制时的前台包名（不含系统界面与输入法），界面用 `PackageManager` 解析为应用名；解析不到时显示包名，来源不明时省略。
- **敏感内容**：来源应用若在 `ClipDescription.extras` 标记 `android.content.extra.IS_SENSITIVE`，直接跳过不记录。
- **去重**：相同文本再次复制只更新 `created_at` 并移到最前，不产生重复行；SHA-256 建索引查找，再逐字符比对防哈希碰撞。
- **内置更新**（`update/UpdateRepository`、`update/UpdateIndexParser`、`update/UpdateInstaller`）：`UpdateIndexParser` 解析 `schema/latest/versionCode/versionName/minSdk/notes/apk{name,size,sha256,urls}` 并拒绝缺字段、非法 SHA-256、空 URL 列表；`fetchLatest()` 查询 gh-proxy、ghfast、jsDelivr 三个镜像（带 `ts` 参数规避缓存）并取 `versionCode` 最高的有效索引，镜像全部失败才回退 GitHub Raw（release 仅允许 https），`download()` 依次尝试 `apk.urls`，下载时边写边算 SHA-256，失败自动切换下一个镜像；`validateApk()` 用 `PackageManager.getPackageArchiveInfo` 校验包名、`versionCode` 与索引一致且高于当前版本；`UpdateInstaller` 通过 `FileProvider(cacheDir/updates)` 授权给系统安装器，未允许“安装未知应用”时跳转 `ACTION_MANAGE_UNKNOWN_APP_SOURCES`。自动检查成功后记录 `last_check`，24 小时内不重复联网。
- **index.json**：仓库根目录 `index.json` 的 `latest` 指向当前 release；发新版时更新 `versionCode/versionName/notes/apk.name/size/sha256/urls` 即可，旧版应用无需改动即可发现更新。索引镜像：gh-proxy、ghfast、jsDelivr 取最高版本，GitHub Raw 兜底；APK 下载顺序：gh-proxy → ghfast → ghproxy.net → GitHub Releases 直链。

## 实测记录（Android 15 / API 35 模拟器）

- 单元测试 16 个全部通过：`./gradlew :app:testDebugUnitTest`（3 天边界、剩余时间、今天/昨天/更早文案、字数缩写、合并顺序与分隔符、剪贴板大小上限、多关键词搜索、按天分组标签/排序/跨年、HH:mm 时间格式、index.json 解析与非法索引拒绝）。
- 首次安装：引导页、去开启跳转系统无障碍设置、服务详情描述、系统确认框、允许后返回状态即时变为“已开启”。
- 后台采集：
  - Chrome 中带“复制”字样的按钮点击 → `CLICK_COPY` 探针 → 入库，来源显示 Chrome。
  - 不带复制字样的普通按钮触发 JS 复制 → 仅靠系统剪贴板预览 `SYSTEM_PREVIEW` → 入库（证明 Android 13+ 主路径有效）。
  - 连续复制 4 条 → 列表最新在前；重复复制一条 → 移到最前且总数不变。
  - 下拉/收起通知栏不再误触发探针（已排除 SystemUI 的 `FrameLayout` 通知栏窗口）。
- 连续点击复制（v1.2.0）：
  - 带“复制第 N 条”字样的 5 个按钮，以约 150ms 间隔连点：设备上报 5 次 `VIEW_CLICKED`，队列逐次入队读取，数据库 5 条时间戳全部更新（`连点测试 1..5` 全部捕获，5/5）；每次点击后的 `SYSTEM_PREVIEW`/`COPIED_TOAST` 均正确判为同一次复制并忽略。
  - 4 连点约 280ms 间隔：4/4 捕获。
  - 无复制字样的 3 个按钮以约 300ms 间隔连点：第 1 次靠系统预览、后 2 次靠“最近 10 秒点击补漏”`RECENT_TAP`，3/3 全部捕获（A/B/C）。
  - 极限测试：0 主机延迟连点约 70ms 间隔时，设备层只上报 4 个 click，探针按顺序读到了后续 3 个内容（较早的一份已被系统剪贴板覆盖）；因此两次点击间隔低于约 0.1 秒时仍可能少记较早条目，已在帮助与“已知限制”中说明。
- 微信小程序 / WebView 兼容加固（v1.2.1）：
  - 长按后的第一次点击（`LONG_CLICK`）按明确的复制候选处理，探针等待到 380ms 超时，不再读一次旧内容就结束。
  - 补漏信号（`APP_SWITCH` / `UNLOCK` / `SERVICE_START`）不再压制之后的预览或“已复制”提示；弱信号（长按点击、补漏点击、选区消失）也不再压制系统预览/“已复制”提示。
  - 新增识别非 SystemUI 应用窗口里的“已复制 / 内容已复制 / 复制成功 / Copied”提示文字，以及点击文字中的同类提示；`clickLabel` 子树查找深度提高到 3 层。
  - 回归测试：带复制字样 5 连点（约 150–250ms）5/5；无标签 3 连点（约 300ms）3/3；无标签、点击后延迟 250ms 才写入剪贴板的 3 连点 3/3；重复提示探针读到旧内容时在 `poll35 -> NO_CHANGE` 即结束，不再占用 380ms。
  - 说明：模拟器未安装微信，无法直接复现微信小程序；以上针对小程序常见的 WebView/XWeb 不可见标签、长按菜单、自定义“已复制”提示和异步写入路径做了加固，需在真机微信中最终确认。
- 内置更新（v1.2.0）：
  - 主机侧验证镜像：`gh-proxy.com`（首选）、`ghfast.top`、`cdn.jsdelivr.net`、`ghproxy.net` 均可访问索引/APK；实测当天 gh-proxy/jsDelivr 一度返回旧缓存的 `index.json`，ghfast 返回新索引；因此应用改为取三个镜像中 `versionCode` 最高者，避免被单个 CDN 缓存误导（APK Range 请求返回 206）；当前网络直连 `raw.githubusercontent.com` 超时，因此放在镜像全部失败后的兜底，`github.com` 直链放在 APK 地址最后兜底。
  - 调试构建 v1.2.0（versionCode 3）配合本地 mock 索引（versionCode 4 / `1.2.1-test`）：首次启动自动检查并弹出“发现新版本”对话框；点“立即更新”显示进度，下载完成后 SHA-256、大小、包名、versionCode 校验通过并进入“准备安装”；点“安装”调起系统安装器（首次需要“安装未知应用”权限），确认 “Update” 后系统提示 “App installed.”，`dumpsys package` 显示 versionCode 4 / versionName `1.2.1-test`。
  - 本地 mock 使用 `adb reverse tcp:8765 tcp:8765` 经 `127.0.0.1` 下载；模拟器用户态网络直连 `10.0.2.2` 传输 8.9MB HTTP 时被提前截断，下载器正确报错并保留“重试”，生产环境使用 HTTPS 镜像。
  - 生产环境真实升级（v1.2.1）：在模拟器安装 release v1.2.0（versionCode 3）→ 启动后自动读取生产镜像索引（gh-proxy / jsDelivr 返回 versionCode 4）→ 弹出“发现新版本 v1.2.1”并显示更新说明与 6.28 MB 大小 → 点“立即更新”经 gh-proxy 镜像下载（进度 0%→30%→完成）→ SHA-256、大小、包名、versionCode 校验通过进入“准备安装” → 点“安装”调起系统安装器并确认 Update → 系统提示安装成功，`dumpsys package` 显示 versionCode 4 / versionName `1.2.1`。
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
- 第二次真机诊断日志（v1.2.3，荣耀 MagicOS + 微信小程序 → v1.2.4）：
  - 日志 23:57:47 显示：微信小程序内复制时发出 `ANNOUNCEMENT pkg=com.tencent.mm raw="复制成功"` → v1.2.3 正确入队 `COPIED_TOAST` → `探针 poll35 -> STORED`（23:57:47.965）→ `动效 显示 +1`（23:57:47.988）；说明这条路径已经被记录，该份日志中只有这一组“复制成功”播报（47.858 与 47.924 是同一次复制的重复播报）。
  - 同时发现 v1.2.3 的新噪声：探针读取后系统弹出 `NOTIFICATION_STATE_CHANGED pkg=android cls=Toast raw="“剪迹”正在访问剪贴板"`，因之前有一次桌面悬浮窗图标点击而被系统 Toast 候选误判为新的复制信号（`入队 COPIED_TOAST src=com.hihonor.android.launcher`），随后 `直接 -> NO_CHANGE`。这不会写入错误记录，但可能形成读取→隐私 Toast→再读取的循环并干扰连点。
  - v1.2.4：忽略包含“正在访问剪贴板 / pasted from your clipboard / 剪迹+剪贴板”的 Toast；读取后 800ms 内的系统 Toast 不作为复制信号；桌面/负一屏点击不作为系统 Toast 候选来源。16 个单元测试通过。
- 真机诊断日志分析（荣耀 MagicOS + 微信小程序 → v1.2.3）：
  - 用户 v1.2.2 诊断日志显示：第一次复制 `VIEW_CLICKED com.tencent.mm` 后出现 `systemui FrameLayout text=1`，被 `SYSTEM_PREVIEW` 正常捕获并显示 +1；之后复制点击 `VIEW_CLICKED com.tencent.mm cls=RelativeLayout` 后，系统只给出 `WINDOW_STATE_CHANGED systemui cls=RelativeLayout text=0`、`pkg=android cls=FrameLayout text=0` 与 `NOTIFICATION_STATE_CHANGED pkg=android cls=Toast text=1`，原逻辑既不认为它是剪贴板预览（不是 FrameLayout+内容文字），Toast 文案也不在“已复制”词表内，因此没有任何信号入队；只有切换应用触发 `APP_SWITCH` 才读到当前剪贴板，表现为“多次复制只剩最新一条”。
  - v1.2.3 新增 `SYSTEM_OVERLAY`（应用点击后 900ms 内 systemui/android 小窗口）与系统 Toast 候选（应用点击后 1.5s 内），并对点击/通知/播报记录 ≤30 字文案；模拟器回归：无标签 3 连点 3/3、带复制字样 5 连点 5/5 仍通过。荣耀真机微信路径需用户安装 v1.2.3 后确认。
- 授权状态、+1 动效与诊断（v1.2.2）：
  - 开启无障碍后顶部显示“复制检测已开启”；`adb shell am force-stop` 后 Android 会清空 `enabled_accessibility_services`，重新打开显示“开启复制检测”（OFF），Help 第 7 节说明原因与保活方式。STALE 分支（系统列表含剪迹但服务实例未存活）在模拟器上因系统立即重新绑定未能稳定复现，按代码路径与延迟复查逻辑验证。
  - Chrome 中复制后约 0.5~0.7 秒截图：屏幕右侧出现绿色 “+1” 胶囊，随后上浮淡出；未申请额外权限，不抢焦点、不拦截触摸。
  - 菜单“复制检测诊断”显示“系统授权：已开启 · 服务状态：运行中”，记录 Chrome 的 `VIEW_CLICKED`、`SYSTEM_PREVIEW`、`入队 SYSTEM_PREVIEW`、`探针 poll35 -> STORED`、`动效 显示 +1` 等条目，不含剪贴板正文。
  - 权限仍未新增 `SYSTEM_ALERT_WINDOW`；+1 窗口来自无障碍服务。
- Release 包（签名版 v1.2.4）：构建与单元测试通过；v1.2.3 的 release 包已验证 Chrome 复制检测与 “+1” 悬浮动效正常；v1.2.2 的 release 包验证了“+1”与授权状态显示，v1.2.1 的 release 包已由内置更新从生产 release v1.2.0 实际覆盖升级到 v1.2.1（同一签名、数据保留），验证了生产镜像下载、SHA-256/包名/版本校验与系统安装器全流程；剪贴板采集、连续点击、按天分组、多选合并、切换应用不回录等流程均通过；`logcat -s ClipHistory:D` 无输出。
- APK 检查：`apksigner verify` 通过（APK Signature Scheme v2）；`aapt2 dump permissions` 仅包含 `INTERNET`、`REQUEST_INSTALL_PACKAGES` 与 AndroidX 签名级权限。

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

# 本地验证更新流程时临时改版本号（debug 包会优先读取模拟器本地 mock 索引）
./gradlew :app:assembleDebug -PappVersionCode=8 -PappVersionName=1.2.5-test
```

- `local.properties` 写入本机 `sdk.dir`（已在仓库中配置为 `C:\Android\Sdk`，不要提交到版本库）。
- 技术栈：Kotlin 2.0.21、AGP 8.7.2、Jetpack Compose BOM 2024.10.01、Material 3、SQLiteOpenHelper、StateFlow；无 Room/Hilt/第三方网络库（更新使用系统 `HttpURLConnection` 与 `org.json`）。
- 发布新版本步骤：改 `app/build.gradle.kts` 的默认 `versionCode`/`versionName` → 构建 `assembleRelease` → 上传 APK 到 GitHub Release → 用实际 APK 的 `size` 与 `sha256` 更新根目录 `index.json` 的 `latest`（包括 `notes` 与各镜像 URL）→ 推送到 `main`。旧版应用会在下一次检查更新时读取新 `index.json`。
- 签名：读取项目根目录的 `keystore.properties`（`storeFile` 指向 `keystore/cliphistory-release.jks`），证书别名 `cliphistory`。`keystore.properties` 与 `keystore/` 已加入 `.gitignore`；**请妥善保存这两个文件**，丢失后无法用同一签名覆盖升级已安装的剪迹。文件缺失时 release 构建会退回 debug 签名，方便他人 clone 后直接编译。

## 目录结构

```
clip-history/
├── app/src/main/java/com/cliphistory/app/
│   ├── ClipApp.kt / MainActivity.kt
│   ├── capture/
│   │   ├── ClipWatcherService.kt    # 无障碍复制检测 + FIFO 队列 + 1px 探针 + “+1” 悬浮动效
│   │   ├── ClipboardAccess.kt       # 剪贴板读写、敏感/自身写入过滤
│   │   ├── ClipboardGuard.kt        # 防回录标记持久化
│   │   ├── CaptureDiag.kt           # 复制检测诊断环形记录（不含正文）
│   │   └── AccessibilityUtil.kt     # 系统授权 + 服务实例真实状态判定
│   ├── data/
│   │   ├── ClipEntry.kt             # 数据模型 + Retention 3 天计算
│   │   ├── ClipDatabase.kt          # SQLite 表结构
│   │   └── ClipRepository.kt        # 串行读写、去重、上限、过期清理
│   ├── update/
│   │   ├── UpdateInfo.kt            # index.json 模型与解析/校验
│   │   ├── UpdateRepository.kt      # 多镜像拉索引、下载、SHA-256 与 APK 校验
│   │   └── UpdateInstaller.kt       # FileProvider + 系统安装器 / 未知来源设置
│   ├── ui/
│   │   ├── ClipViewModel.kt         # 列表/多选/更新状态机
│   │   ├── HistoryApp.kt            # 主界面、按天分组、多选、状态卡片、诊断与更新对话框
│   │   ├── MergeSheet.kt            # 合并复制预览
│   │   ├── UpdateUiState.kt / UpdateDialog.kt  # 检查更新/下载/安装对话框
│   │   └── theme/Theme.kt
│   └── util/                        # TextMerge / TimeText / DayGroups / AppLabels
├── app/src/debug/AndroidManifest.xml # 仅 debug 允许本地 mock 索引的明文 HTTP
├── app/src/test/...                 # 16 个 JVM 单元测试
├── docs/screenshots/                # 实测截图
├── dist/                            # SHA256SUMS.txt；APK 通过 GitHub Releases 发布，不入库
├── index.json                       # 更新索引（指向最新 Release APK 与国内镜像）
├── keystore/ + keystore.properties  # 发布签名（本地保留，不进版本库）
├── research/                        # 竞品克隆、APK、mock 更新/测试页与截图（gitignore）
├── LICENSE                          # MIT
├── THIRD_PARTY_NOTICES.md           # ClipDock MIT 全文等
└── README.md
```

## 已知限制

- 仅记录 **文本**；图片、文件、Intent 等非文本剪贴板内容会跳过。
- 后台捕获依赖系统发出可识别的复制信号；极少数不产生任何上述信号且随后直接切换应用以外操作的应用可能漏记，此时打开剪迹会自动补读当前剪贴板。
- 连续点击时每次点击都会独立读取，但两次点击间隔短于约 0.1 秒时，较早内容可能已被系统剪贴板覆盖，无法保证全部保留（Android 10+ 不允许后台持续监听剪贴板变化）。
- 读取剪贴板会触发 Android 系统隐私提示（见上文）。
- 内置更新需要联网访问 GitHub 或其国内加速镜像；如果所有镜像都不可用，更新会失败并提示，不影响剪贴板记录功能。首次安装更新需要允许剪迹“安装未知应用”；系统仍会校验更新包签名，非同一签名的包无法覆盖安装。
- 强行停止剪迹、部分手机从最近任务划掉剪迹、覆盖安装/应用内更新后，Android/OEM 会关闭无障碍服务，必须由用户在系统设置里重新开启（系统安全限制，应用无法自动重新授权）。剪迹会明确显示“复制检测未运行”并给出保活建议。
- 未在实体机型上做多厂商适配；也没有在真实微信中复现小程序路径，若仍漏记，请用“复制检测诊断”导出记录反馈（其中可能包含至多 30 字的按钮/提示文案，不含剪贴板正文）。
- 分发或继续开发请遵守 `LICENSE` 与 `THIRD_PARTY_NOTICES.md`。
