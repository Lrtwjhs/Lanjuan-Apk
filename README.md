<p align="center">
  <img src="docs/screenshots/banner.png?v=a96ee117" alt="揽卷 LanJuan" width="100%">
</p>

<h1 align="center">揽卷 · LanJuan</h1>

<p align="center">
  把手机变成一座随身书库 · 本地文件搜索与管理
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 7.0+">
  <img src="https://img.shields.io/badge/Java-原生实现-B07219?logo=openjdk&logoColor=white" alt="Java">
  <img src="https://img.shields.io/badge/Gradle-无需-3F6C5B" alt="无需 Gradle">
  <img src="https://img.shields.io/badge/version-1.2.1%20Beta-B03A2E" alt="版本">
</p>

## 一、这是什么

揽卷是一款 Android 本地文件搜索与管理应用。它把全盘文件索引到本机，输入关键词就能在文档、图片、音视频之间快速定位，并围绕「找到之后」提供浏览、分类、复制、移动、回收站等一整套操作。

- 完全离线：索引、搜索与文件操作都在本机完成，不上传任何文件
- 原生 Java：界面与逻辑手写，不依赖 Gradle 和第三方 UI 框架
- 轻量：APK 体积控制在数百 KB 量级，安装即用

## 二、主要功能

### 索引与搜索

- 全盘文件索引：先扫常用目录，再补扫全盘，自动跳过私有与不可读目录
- 搜索时实时返回结果，支持文件名、类型、日期、大小等条件过滤
- 五种匹配模式与相关度排序，常用目录命中可加权
- 搜索与索引都可取消，长任务不阻塞界面

### 文件管理

- 文件浏览、分类视图与文件详情
- 复制、移动、重命名、删除等常用操作
- 回收站：列表 / 四列宫格双视图，保留 60 天，可恢复或彻底删除
- 存储分析：按类别统计占用，辅助清理

### 界面

- 宣纸卡片式弹窗，统一标题、正文与按钮样式
- 朱红、玉青、墨色三套基础色，深浅两套主题
- 搜索浮层、空态、进度与操作条均按同一套视觉规范实现

## 三、界面预览

<p align="center">
  <img src="docs/screenshots/promo.png" alt="揽卷界面与功能" width="100%">
</p>

## 四、构建

不需要 Gradle，构建脚本直接调用 Android SDK 工具链：

- JDK 17
- Android SDK：platform `android-34`、build-tools `34.0.0`
- 构建脚本优先读取 `JAVA_HOME` / `ANDROID_HOME`（或 `ANDROID_SDK_ROOT`）；检测不到时，修改 `build.ps1` 顶部的 `$JavaHome`、`$SdkDir` 为你的实际路径

```powershell
# 本地编译校验，产物留在 build\
.\build.ps1

# 正式出品，按版本号路由到测试 / 正式发布目录
.\build.ps1 -Deliver
```

构建流程：`aapt2` 编译资源 → `javac` 编译源码 → `d8` 生成 dex → 打包 → `zipalign` 对齐 → `apksigner` 签名。

## 五、测试

核心逻辑（索引、搜索、匹配与排序）有一套独立的命令行测试：

```powershell
powershell -File tools\run-tests.ps1
```

测试结果输出到 `core-tests.txt`，不依赖模拟器。

## 六、目录结构

```
Lanjuan-Apk/
├── AndroidManifest.xml        应用清单（包名 com.lrtwjhs.lanjuan）
├── build.ps1                  APK 构建脚本（aapt2 / javac / d8 / zipalign / apksigner）
├── src/com/lrtwjhs/lanjuan/
│   ├── core/                  搜索、匹配、排序等核心逻辑
│   ├── data/                  文件索引与数据层
│   └── ui/                    页面、弹窗与自定义控件
├── res/                       图标、颜色、布局与 drawable
├── tests/                     核心逻辑测试
├── tools/                     测试与构建辅助脚本
└── docs/                      发版记录、UI 评审、弹窗规范与宣传图
```

## 七、版本

当前 **1.2.1 Beta**（`BuildInfo.APP_VER`，versionCode 12001）。

## 八、文档

- [v1.1.0 发版记录](docs/发版记录_v1.1.0.md)
- [弹窗规范](docs/弹窗规范.md)
- [UI 评审报告](docs/UI评审报告.md)
- [待办与决议](docs/待办与决议.md)

---

<p align="center">
  <sub>万卷归一 · 一搜即得 —— © 2026 Lrtwjhs</sub>
</p>
