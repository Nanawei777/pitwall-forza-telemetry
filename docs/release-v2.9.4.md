# Pitwall 赛道遥测 v2.9.4

**复盘长赛道**　打开带驾驶日志的圈速，在车速、踏板或转向曲线上双指张合。所有曲线会显示同一段赛道。放大后左右拖动查看相邻弯道，轻点曲线定位到地图。上下滑动仍可浏览其他读数。点右上角的「倍数 · 全圈」恢复完整视图，点「放大」可单独查看一项。

**恢复默认车图**　在实时仪表的「轮胎状态」右上角点「车图 ›」，选择「恢复默认车图」，核对车型后点「确认恢复」。也可从「设置 → 仪表外观 → 恢复默认车图」进入。只清除该车型在应用里保存的图片，保留相册原图和其他车型的设置。缺少专属车图时显示通用图。

| 平台 | 下载 | 使用说明 |
| --- | --- | --- |
| 安卓手机与平板 | [Android APK](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.4/Pitwall-Android-2.9.4.apk) | Android 8.0 起。沿用原包名和签名，直接覆盖升级，保留原有记录。 |
| iPhone 和 iPad | [未签名 IPA](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.4/Pitwall-iOS-2.9.4-unsigned.ipa) | iOS 16 起，安装需要 Apple 签名。也可用 [Xcode 项目](https://github.com/Nanawei777/pitwall-forza-telemetry/tree/v2.9.4/ios) 签名运行。 |
| Safari | [Windows x64 转发器 ZIP](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.4/Pitwall-Safari-2.9.4-Windows-x64.zip) | 解压到电脑运行，手机在 Safari 打开控制台显示的局域网地址。 |

[SHA-256 校验](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.4/SHA256SUMS.txt) · [中文连接说明](https://github.com/Nanawei777/pitwall-forza-telemetry#connect) · [源码 ZIP](https://github.com/Nanawei777/pitwall-forza-telemetry/archive/refs/tags/v2.9.4.zip) · [历史版本 2.9.3](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/tag/v2.9.3)

公开版含 4 张车型专图和 73 个赛道布局名称。请直接覆盖安装安卓更新，不必卸载旧版。

## 验证范围

- Android 16 模拟器从 2.9.3 覆盖安装，旧圈速和驾驶日志可读。双指缩放至 4.5 倍、水平平移和全圈复位通过。系统选图、确认恢复、冷启动通过，选取的原文件校验值未变。
- 浏览器触控测试使用 21 公里、10,501 个采样点的模拟圈。已验证连续缩放、上下滚动、两圈对比、回放跟随和横竖屏切换。
- Windows WebKit 已验证单车恢复、取消操作、重新打开以及其他车型图片保留。已复测解压后的 Safari 转发器。
- 未在小米 15、iPhone 或其他实体手机上测试。未连接 PC 或 Xbox 进行实机游戏验证。

iOS 未签名 IPA 沿用了 2.9.3 的原生可执行文件。Swift 和 Xcode 项目未改动，已更新并核对界面资源及版本信息。未完成本版 Xcode 编译和签名安装验证。[查看自动构建状态](https://github.com/Nanawei777/pitwall-forza-telemetry/actions/runs/49314836945)
