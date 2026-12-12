# 微光 Glint

> 把小米澎湃 OS 祖传的那一条「蓝光波纹」，换成 16 款可换的克制系息屏光效。
> LSPosed 模块 · 适用于 HyperOS / Android 16（`minApiVersion=102`）

<p align="center">
  <img src="docs/glint-showcase.gif" alt="微光息屏光效演示" width="760" />
</p>

<p align="center">
  <a href="#下载">下载</a> ·
  <a href="#在线预览">在线预览</a> ·
  <a href="#主要功能">主要功能</a> ·
  <a href="#ai-agent-全流程协作开发">开发过程</a> ·
  <a href="#创意征集">创意征集</a>
</p>

---

## 为什么会有微光

HyperOS 的息屏通知动画（`com.miui.aod` 的「蓝光波纹」）多年没动过：一条从屏幕中央扩散的白光，看完就没了。它不难看，但也没有任何个性——你的通知长什么样，和你手机里装了什么 App 完全无关。

微光做了三件事：

1. **把「祖传动画」变成 16 款可换的样式。** 涟漪、柔光、月晕挖孔三大系，全部基于原生 `Canvas` 重绘，不新增窗口、不常驻服务、不接管系统的息屏唤醒锁。
2. **让 App 图标跟着光效一起出现。** 以前息屏只有一团白光，现在能一眼看到「是微信还是邮件」——图标与光效共用同一个帧时钟，同步淡入淡出。
3. **把光效交给大家来长。** 这份仓库里的每一款样式都欢迎被推翻重做，[创意征集](#创意征集) 长期有效。

---

## 主要功能

### 1. 16 款克制系息屏光效（8 秒柔和单峰呼吸）

全部为原生 `Canvas` 绘制，同一套 8 秒单峰呼吸节奏（`0 → 30% 峰值 → 1`），不闪烁、不突变。

| 分类 | 光效 | 一句话 |
| --- | --- | --- |
| 涟漪 · 纯羽化径向水波，无硬线 | `静水三环` `雨落双涟` `纵屏丝绸波` `柔雾声波晕` `顶孔坠滴波` `月泉涌波` | 从通知中心荡开的柔光水波，三环错峰、纵向拉伸或自顶孔坠落 |
| 柔光 · 贴边 | `左右柔光` `R角流光` | 双侧溢出式柔光；沿屏幕真实 `RoundedCorner` 半径跑一圈光带 |
| 月晕 · 贴挖孔 | `底部月晕` `顶部月晕` `顶孔星环` `星环微涟` `月华倾瀑` `挖孔双涟` `星月同辉` `天光星环` | 紧贴前置挖孔的月华与星环，含上下月晕、月华倾瀑与星月同辉 |

<p align="center">
  <img src="docs/glint-all-effects.png" alt="16 款光效总览" width="620" />
</p>

### 2. 全光效通用「跟随 App 色彩」

自动从最新通知来源图标中提取主色调（16×16 采样 + HSV 分桶加权，忽略低饱和/低亮度像素），提供 3 档色彩模式：

- `纯白` —— 纯粹月白微光
- `微彩渗色` —— 保留纯白高光核心，边缘柔和渗出 App 主题色（默认推荐）
- `全彩跟随` —— 以 App 主题色为主调，兼顾高光通透度

<p align="center">
  <img src="docs/glint-color-modes.gif" alt="三档色彩模式对比" width="760" />
</p>

### 3. App 来源图标同步显示

- **同步淡入淡出**：图标与光效共用 `NotificationAnimationView` 的 `Choreographer` 帧时钟，不是两个动画拼在一起，所以不会闪烁，也不需要额外定时器。
- **4 种展示风格**：`轻浮晶体晕`、`素白→显色`、`纯白剪影`、`原版淡入`。
- **3 种独立落位**：`中上 39%`、`正中 50%`、`顶孔下方`——与光效样式、色彩模式严格解耦，任意组合。
- **自适应多通知聚合**：按包名去重、按最新时间排序。1 条居中单显；2–5 条主图标居上 + 下方微弧托盘自适应缩排；6 条以上自动收敛为 3 个微缩图标 + 磨砂 `+N` 标。

### 4. 澎湃全系挖孔屏自动适配

- **通用挖孔探测**：优先读取 `DisplayCutout.getCutoutPath()` 的真实孔位（`boundingRect` 上边距 > 4px 时视为可信）；针对澎湃的顶边矩形挖孔，自动读取 `com.android.systemui` 的 `status_bar_padding_top` / `status_bar_padding_bottom` 与 `boundingRectTop` 推算孔心，居中、偏左、偏右挖孔机型都能贴准。
- **±px 微调**：设置页提供位置与半径的像素级补偿，个别机型的 override 参数不准也不用改代码。

### 5. 息屏动画提亮（解决「动画过暗」）

暗光环境下系统会把 Doze 硬件亮度压到最低档（约 1 nit），动画再白也是灰的。微光在动画播放期间临时切到 `DreamServiceUtils.getDefaultHighBrightness()`，动画结束自动恢复原亮度，且不会把恢复值写坏系统状态。

### 6. 桌面与锁屏细节

- 固定白色状态栏（桌面与锁屏）
- 白玻璃防反色（锁屏时钟与快捷图标保持浅色观感）
- 保留壁纸组（突破 20 组历史上限的清理）
- 隐藏指纹图标（保留按压解锁）
- 堆叠通知下沉（允许通知向下延伸到指纹区域）

### 7. 内置实机同源实时预览

设置页里那台小手机不是示意图：它跑的是与息屏端完全相同的 `PulseRenderer`，60fps 实时预览光效、色彩、图标风格、落位、多通知聚合与提亮。改完保存即生效，**不用重启手机**（只有「桌面与锁屏 / 锁屏布局」这类开关需要重启）。

---

## 在线预览

不想装模块也想看看效果：[**在线预览 16 款光效**](https://catcarrot26.github.io/Glint/demo/) —— 页面里的渲染逻辑是 `PulseRenderer` 的浏览器复刻（`docs/demo/glint-renderer.js`），逐行对齐 Android 端的公式，可实时切换色彩模式、图标风格与落位。

---

## 动图演示

| 涟漪 / 柔光 | 涟漪 · 其余四款 |
| --- | --- |
| ![涟漪柔光](docs/glint-showcase.gif) | ![涟漪全套](docs/glint-ripple-demos.gif) |

| 月晕 · 挖孔星环 | 月晕 · 上下月华 |
| --- | --- |
| ![挖孔星环](docs/glint-cutout-demos.gif) | ![月晕月华](docs/glint-lunar-demos.gif) |

> 动图由 `docs/demo/` 里的同源 Canvas 复刻离线渲染（headless Chrome 截帧 + 合成），不依赖真机录屏，所以配色与布局可控、体积也小。
> 重新生成：`python3 docs/demo/tools/make_demos.py`（需 macOS + 已安装 Chrome + Python `Pillow`）。

---

## 下载

- **最新版**：[Releases · 微光 Glint](https://github.com/CatCarrot26/Glint/releases/latest) → 下载 `Glint-1.5.0.apk`
- 直链：<https://github.com/CatCarrot26/Glint/releases/latest/download/Glint-1.5.0.apk>

## 安装与使用

1. 安装上面的 APK（需允许「安装未知来源应用」）。
2. 在 **LSPosed**（需 Xposed API 102+）中启用「微光」，勾选作用域：
   - **系统界面**（`com.android.systemui`）
   - **息屏与锁屏编辑**（`com.miui.aod`）
3. 首次启用，或改动「桌面与锁屏 / 锁屏布局」开关后，**重启手机**生效。
4. 系统「设置 → 个性化 → 息屏与锁屏 → 息屏通知光效」中选择 **微光**（原蓝光位置）。
5. 打开 **微光** App，实时预览并切换 16 款光效、3 档色彩、4 种图标风格与 3 种落位。

> 仅适配澎湃 OS 的 MIUI/HyperOS `com.miui.aod` 与 `com.android.systemui`，其余机型/系统大概率无效。

---

## AI Agent 全流程协作开发

这个项目是一次比较完整的人机协同实践：底层逆向排障、动效美学迭代、架构抽象、编译验证、文档与演示物料，全部由我和 AI Agent 在同一会话里交替推进。

**1. 实机逆向与根因定位**

- 「息屏动画明显过暗」的痛点，最初怀疑是绘制透明度问题。Agent 直接联调实机 `logcat`、`dumpsys display`，反编译 `com.miui.aod` 字节码，定位到根因在 `MiuiDozeScreenBrightnessController`：室内弱光下触发了浮点 Doze 最低档 `3.66256E-4`，对应背光曲线只有 `1.0 nit`。于是把修复位置从「调画笔 alpha」改成「Hook `DozeService.setDozeScreenBrightness`」，动画期间临时提亮、结束无感恢复。
- 小米 17 Pro 等机型的挖孔坐标偏移，是把设备里的 `DevicesOverlay.apk`、`DevicesAndroidOverlay.apk` 拉下来，逐个核对 `status_bar_height_portrait` 与上下 padding 才定位到的，最终抽象成一套不依赖机型的挖孔探测算法。

**2. 用「可交互动效稿」代替嘴描述**

- 16 款光效定稿前，Agent 先产出一版 HTML5 Canvas 的实时动效审核稿，来回做了 6 轮视觉评审：从最开始的边缘白光，逐步长成无硬线的柔羽水波、自适应多通知微弧托盘、全光效色彩跟随，以及紧贴挖孔的星环与月华。中间淘汰掉不少「技术上能跑但观感生硬」的方案——比如细线水波、硬边托盘。
- 这次 README 里的动图也是同一套思路的延续：把 `PulseRenderer` 1:1 移植成浏览器可跑的 Canvas 版本（`docs/demo/`），再用 headless Chrome 截帧合成 GIF。好处是不用反复真机录屏，改一版样式几秒钟就能看到动图。

**3. 单一渲染引擎与自动化交付**

- 所有光效与自适应图标集群被抽成无第三方依赖的共享类 `PulseRenderer`，同时服务三处：`SystemUI` 的真实息屏、`com.miui.aod` 的系统预览页、`SettingsActivity` 的内置预览。三处所见即所得，不会出现「预览好看、真机走样」。
- 交付链路是 `aapt2` + `javac 21` + `d8` + `apksigner` + `adb` 的脚本闭环（`build-glint.sh`），从改一行代码到装机验证是秒级的，因此敢在真机上高频试错。

---

## 创意征集

这一版的光效基本都是「克制系」：低亮度、无硬边、不抢息屏的安静感。但审美这件事没有标准答案，所以：

**如果你有想要的动画创意，欢迎直接提出来——文字描述、手绘草图、参考动图、甚至一句「我想要像水滴落在湖面那种」都可以。**

- 提 Issue：<https://github.com/CatCarrot26/Glint/issues> （标题写 `[光效创意]`）
- 或者在发布帖下面直接回复

被采纳的创意会进入下一版的 `PulseRenderer`，并在 README 里署上你的名字。

---

## 已知限制

- 只适用于澎湃 OS 的 `com.miui.aod` / `com.android.systemui`，其他 ROM 不在适配范围。
- 「桌面与锁屏」「锁屏布局」类开关需要重启生效；光效、色彩、图标、落位是即时生效的。
- 息屏提亮依赖 `DreamServiceUtils.getDefaultHighBrightness()`，个别系统版本若改了该接口会退化为不提亮（动画仍正常播放）。

## 开源许可

- 本项目依赖 [`libxposed`](https://github.com/LibXposed/libxposed) API 102，许可文本见 [`licenses/libxposed-Apache-2.0.txt`](licenses/libxposed-Apache-2.0.txt)。
- `docs/demo/` 下的 Canvas 复刻代码仅用于预览与文档演示，与 APK 内的 Java 实现同源同公式。
