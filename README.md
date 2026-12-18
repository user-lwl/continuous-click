# 连点助手 · AutoClick

> 免 Root 的安卓连点工具：在屏幕上指定一个位置，自动高速连续点击，代替手指反复戳。

![Android](https://img.shields.io/badge/Android-7.0%2B-2FBF71?style=flat-square)
![Size](https://img.shields.io/badge/APK-49KB-3D7EFF?style=flat-square)
![License](https://img.shields.io/badge/License-MIT-blue?style=flat-square)
![No Root](https://img.shields.io/badge/Root-不需要-E5484D?style=flat-square)

![界面预览](docs/preview.svg)

---

## 它解决什么问题

玩游戏时经常需要在一个固定位置疯狂点击（拾取、加速、刷材料），手动点既累又慢。这个 App 用无障碍服务代替手指，稳定地按你设定的频率点击同一个点，并且**随时能停下来**。

不 Root、不需要电脑 ADB、不需要装模拟器。

## 特性

- **指定位置**：拖一个红色圆点到屏幕任意位置，点哪里由你决定
- **可调频率**：1~2000 ms 间隔，实时显示真实的“次/秒”（受系统调度限制，通常 20~80 次/秒）
- **悬浮控制条**：游戏中直接开关，不用切换应用
- **三重停止保障**：红色停止按钮 / 音量键 / 次数上限自动停
- **点穿不挡路**：开始后目标圆点自动变成“触摸穿透”，不会挡住自己发出的点击
- **零网络**：没有声明任何网络权限，不读取屏幕内容，不上传任何数据

## 安装

1. 从 [GitHub Releases](https://github.com/user-lwl/continuous-click/releases/latest) 下载 `AutoClick-v1.2.apk`
2. 传到手机安装，系统提示“外部来源应用”时允许一次
3. 支持 Android 7.0（API 24）及以上，华为 / 小米 / OPPO / vivo 均可

## 使用

1. 打开 App → 点 **① 去开启无障碍服务** → 在系统列表里找到「连点助手」并开启
2. 进入游戏，切回 App → 点 **② 显示悬浮控制条**，App 自动退到后台，控制条浮在游戏上层
3. **拖动红色圆点**到要连点的位置
4. 用 `−` / `+` 调间隔，点 **开始连点**
5. 停止：点红色 **停止**、或按一下 **音量键**、或等它达到设定次数自动停

> 控制条本身也可以拖动，别让它压在连点位置上；不想用的时候点 `—` 折叠，只剩一条和停止按钮。

### 华为 / 鸿蒙用户

系统容易把后台服务清掉，建议提前设置：`设置 → 应用 → 连点助手 → 耗电详情 → 允许后台活动`，并在最近任务里锁住应用卡片。

## 为什么必须要无障碍权限

Android 从 7.0 开始，普通应用无法向其他应用注入触摸事件。能在别的 App 之上执行点击的途径只有两条：

| 方案 | 是否需要 Root | 说明 |
| --- | --- | --- |
| 无障碍服务 + `dispatchGesture` | 不需要 | 本项目采用 |
| `input tap` / shell 命令 | 需要 | 权限门槛更高 |

本项目只使用了 `android:canPerformGestures` 能力，**没有申请读取屏幕内容**（`canRetrieveWindowContent="false"`），也不联网。全部行为都在本机完成，源码可自行审阅。

## 技术实现

```
app/src/main/java/com/om/autoclick/
├── MainActivity.java    引导页：权限检测、开启入口、机型适配提示
├── ClickService.java    核心：无障碍服务 + 悬浮控制条 + 点击循环
├── PanelLayout.java     控制条容器，拦截触摸以实现"按下即暂停"
└── MarkerView.java      目标圆点，带点击闪烁反馈
```

几个关键点：

**1. 悬浮层用 `TYPE_ACCESSIBILITY_OVERLAY`**

从无障碍服务挂出的窗口类型，**不需要 `SYSTEM_ALERT_WINDOW` 悬浮窗权限**，少一个容易被系统收回的权限，也少一次授权流程。

**2. 点击靠 `dispatchGesture` 串行链式发送**

每发手势在 `GestureResultCallback` 里发下一发，用“上一发开始时间 + 间隔”算等待时长，避免手势重叠，同时让实际频率贴近设定值。按压时长按间隔的一半自适应（5~40 ms）——太短的话，按帧采样的游戏可能捕捉不到按下状态。

**3. 目标圆点必须“触摸穿透”**

圆点悬浮窗正压在点击位置上。如果它还能接收触摸，注入的点击会先落在它身上，游戏收不到，表现为“点了没反应”。所以点开始那一刻会给圆点加上 `FLAG_NOT_TOUCHABLE`，停止时再恢复。

**4. 踩过的坑：注入手势会取消手指正在进行的触摸**

v1.0 的严重 bug 是「点开始后停不下来」。原因不是按钮坏了，而是：手指按下停止按钮的瞬间，下一发注入手势到达，系统判定当前触摸被接管，`ACTION_UP` 永远送不到按钮，点击事件被丢弃。频率越高越点不中。

v1.1 的修法是给控制条套一层 `PanelLayout`，在 `dispatchTouchEvent` 里"偷看"事件：只要 `ACTION_DOWN` 落在控制条上，立刻暂停注入（松手 150 ms 后恢复），并加 8 秒失效保护防止抬起事件丢失导致永久暂停。另外补了音量键停止和次数上限两道兜底。

## 从源码构建

不需要 Android Studio，也不需要 Gradle，直接命令行打包。

**环境要求**：JDK 17（`java`、`javac`、`keytool` 在 PATH 中）、`curl`、`unzip`。

```bash
# 1. 一次性下载构建工具链（build-tools 34 + android-33 的 android.jar，约 120MB）
bash tools/fetch_sdk.sh

# 2. 打包
bash build.sh

# 打包完成后生成已签名的 AutoClick-v1.2.apk
```

`build.sh` 内部流程：

```
aapt2 compile  →  aapt2 link（生成 R.java）  →  javac  →  d8  →  zipalign  →  apksigner
```

如果本机已装 Android SDK，可以跳过第一步，直接指定路径：

```bash
ANDROID_SDK=/path/to/Android/Sdk bash build.sh
```

签名用的是脚本自动生成的本地调试密钥 `release.keystore`（口令默认 `autoclick123`，可用 `KS_PASS` 环境变量覆盖）。**该文件已被 `.gitignore` 排除，不会提交到仓库，也不要把本地生成的密钥文件随源码压缩包对外分发。** 本地打包产出的 APK 仅用于本地安装体验，不随源码提交，正式安装包统一发布在 Releases 中；如要上架应用商店，请删除开发密钥后重新生成自己的正式密钥再打包。

## 目录结构

```
.
├── app/src/main/
│   ├── AndroidManifest.xml
│   ├── java/com/om/autoclick/     源码
│   └── res/                       图标、字符串、无障碍配置、内置 MIT 许可文本
├── build.sh                       一键构建
├── tools/
│   ├── fetch_sdk.sh               下载构建工具链
│   └── gen_icon.py                生成应用图标（纯 Python 标准库）
└── docs/preview.svg               README 配图
```

## 已知限制

- 点击频率受系统手势调度限制，间隔设成个位数毫秒实际也到不了；控制条上显示的是真实值
- 银行、支付类应用等 `FLAG_SECURE` 界面无法被注入，这是系统安全策略
- 部分游戏会检测无障碍服务或注入手势，属于对方的风控策略，本工具不提供绕过
- 屏幕旋转后目标点位置不会自动重排，建议锁定屏幕方向使用
- 只在模拟器之外的少量真机上验证过核心路径，机型差异（尤其 EMUI / HyperOS 的后台策略）可能需要手动放行

## 更新日志

**v1.2**
- 应用内新增「关于」卡片：作者信息、主页 / GitHub 链接与 MIT 许可说明
- APK 内置 MIT 许可全文，可在「关于 → 查看 MIT 开源许可」中查看
- 补充 README 隐私说明、开源许可说明与签名密钥提示

**v1.1**
- 修复「开始后停不下来」：手指触碰控制条即暂停注入；新增音量键停止；新增次数上限自动停止
- 折叠控制条时保留停止按钮
- 版本号提升，可直接覆盖安装

**v1.0**
- 首个版本：悬浮控制条、可拖动目标点、间隔调节、实时点击速率

## 免责声明

本项目仅供学习 Android 无障碍服务与手势注入技术、以及个人日常操作辅助使用。请遵守你所使用应用 / 游戏的用户协议与服务条款，因使用本工具导致的账号风险由使用者自行承担。请勿用于抢购、刷量、自动化营销等可能损害他人或平台利益的场景。

## 隐私说明

本应用未声明任何网络权限，不读取屏幕内容（`android:canRetrieveWindowContent="false"`），不收集、不上传任何个人信息。点击间隔、停止上限等设置仅保存在本机应用私有存储中，卸载即清除。

## 开源许可

本项目采用 [MIT](LICENSE) 许可证，Copyright (c) 2026 user-lwl。完整许可全文已内置到 APK 中（`app/src/main/res/raw/license.txt`），也可在应用内「关于 → 查看 MIT 开源许可」查看。

---

连点助手 · AutoClick ©2026 by user-lwl · 主页：https://www.user-lwl.cn/ · GitHub：https://github.com/user-lwl
