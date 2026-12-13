# 微光 Glint

微光是面向小米澎湃 OS 的 LSPosed 模块，提供 **31 款息屏通知光效**，并整合锁屏微调、调试常亮和开发调试快捷开关。

[下载 Glint 1.7.4 APK](https://github.com/CatCarrot26/Glint/releases/download/v1.7.4/Glint-1.7.4.apk) · [更新记录](https://github.com/CatCarrot26/Glint/releases) · [息屏光效在线预览](https://catcarrot26.github.io/Glint/demo/) · [通知接力演示](https://catcarrot26.github.io/Glint/demo/relay.html)

<p align="center">
  <img src="docs/glint-glass.png" alt="微光 1.7.4 真机设置界面与玻璃底栏" width="270" />
</p>

## 五个功能页面

| 页面 | 功能 |
| --- | --- |
| 息屏 | 涟漪、柔光、月晕和精选共 31 款。支持应用跟色、实时预览、图标位置与样式、未读角标和前摄校准。 |
| 通知 | 动画时长、同应用触发间隔、跨应用接力、实验性前摄呼吸灯和夜间策略。 |
| 锁屏 | 固定白色状态栏、白玻璃防反色、保留壁纸组、隐藏指纹图标和堆叠通知下沉。 |
| 亮屏 | 设置自动息屏时间。USB 或无线调试连接时可保持亮屏，低亮度模式在连接结束后恢复亮度。 |
| 调试 | 开发者选项、USB 调试和无线调试快捷开关，以及系统配对入口。 |

界面使用 Miuix。玻璃底栏只显示图标，支持点击、沿底栏拖动及正文横滑。右上角「关于」提供版本、框架状态、项目链接和权限说明。

## 通知如何播放

主动画可设为 3–9 秒，默认 8 秒。同一应用从开播起至少等待一个动画周期，可再加 0–60 秒，默认额外等待 4 秒。其他应用等待当前动画结束后接力。主副图标同步淡入淡出。数字角标优先使用通知携带的数量，缺失时可显示去重后的有效通知条数。

[查看息屏光效演示](docs/glint-showcase.gif) · [对比极光提案](https://catcarrot26.github.io/Glint/demo/relay.html#horizon)

## 安装与配置

1. 安装 APK。当前包要求 Android 16 或以上，息屏和锁屏功能面向小米澎湃 OS，需要支持 Xposed API 102 的 LSPosed。
2. 在 LSPosed 启用微光，勾选 **系统界面**（`com.android.systemui`）和 **息屏与锁屏编辑**（`com.miui.aod`），随后重启手机。
3. 在系统「个性化 → 息屏与锁屏 → 息屏通知光效」中选原蓝光样式对应的位置，再回微光选择光效。锁屏类开关修改后需重启。
4. 若使用「亮屏」，先关闭独立亮屏助手的常亮开关，再按需授予微光悬浮窗、修改系统设置与通知使用权。澎湃 OS 上允许微光后台自启动，以便重启和更新后恢复监听。

## 权限与兼容

- 调试快捷开关在手动切换时请求 Root。电脑授权和无线配对由系统处理。
- 无线常亮只检查系统调试通知的来源和编号。空闲且通知监听已绑定时释放额外前台服务，监听不可用时保留 USB 前台兜底。
- 新版已在小米 17 系列手机验证底栏操作和 USB 常亮，实际无线连接及长期待机功耗待验证。息屏提亮取决于系统提供的亮度接口。

## 项目依赖

设置界面使用 Miuix 0.8.8，模块依赖 libxposed API 102。[Miuix](https://github.com/compose-miuix-ui/miuix) · [libxposed 许可](licenses/libxposed-Apache-2.0.txt)
