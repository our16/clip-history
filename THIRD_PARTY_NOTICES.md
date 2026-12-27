# Third-party notices / 第三方说明

本应用是独立编写的 Kotlin / Jetpack Compose 项目。以下列出参考过的公开项目与第三方组件。

## ClipDock（MIT）

- 仓库：https://github.com/MistPeakLab/ClipDock
- 用途：本应用的“1 像素无障碍焦点探针 + 无障碍复制信号识别 + 防抖合并”方案参考并改写了
  ClipDock 的公开实现（`ClipService.kt` 等，MIT 许可）。本应用没有打包 ClipDock 的界面、
  文库、小部件、悬浮球、加密或备份代码。
- 许可全文：

```
MIT License

Copyright (c) 2026 MistPeakLab

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Cupy（GPL-3.0，仅思路参考）

- 仓库：https://github.com/dagimg-dot/Cupy
- 本应用在设计焦点探针时阅读了其公开的 `spec/capture.md` 与实现思路（GPL-3.0）。
  未复制 Cupy 的源码、资源或数据库结构；`research/` 下的分析用克隆不参与构建，
  也不会进入 APK 或发布包。

## 其他调研项目（未使用其代码）

- Klipino（GPL-3.0）：后台记录依赖 Shizuku。
- easy-clipboard：IME + PROCESS_TEXT + 前台服务 + 可选 Shizuku 多路径方案。
- Copypus（MIT）：无障碍捕获与丰富的图片/收藏功能。
- ClipShare（GPL-3.0）：Flutter 跨设备同步，包含网络与日志/隐藏 API 方案。

## AndroidX / Jetpack Compose / Kotlin

构建时通过 Gradle 引入的 AndroidX、Material 3、Jetpack Compose、Kotlin 标准库与
kotlinx-coroutines 均按其各自许可（Apache License 2.0 等）分发，详见各依赖的 POM 与
APK 内的 `META-INF` 许可文件。
