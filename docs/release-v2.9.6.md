# Pitwall 赛道遥测 v2.9.6

最高转速为 8000 RPM 时，默认红线为 7600 RPM。换挡灯全亮、转速表红区起点和可选的屏幕闪红提醒共用这个值。

手动保存的单车红线继续生效。如需改回 95%，点开放大的换挡灯或转速表，点右上角「红线 → 恢复默认」。

| 平台 | 下载 | 使用说明 |
| --- | --- | --- |
| 安卓手机与平板 | [Android APK](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.6/Pitwall-Android-2.9.6.apk) | Android 8.0 起。沿用原包名和签名，直接覆盖升级，保留原有记录。 |
| iPhone 和 iPad | [未签名 IPA](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.6/Pitwall-iOS-2.9.6-unsigned.ipa) | iOS 16 起，安装需要 Apple 签名。也可用 [Xcode 项目](https://github.com/Nanawei777/pitwall-forza-telemetry/tree/v2.9.6/ios) 签名运行。 |
| Safari | [Windows x64 转发器 ZIP](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.6/Pitwall-Safari-2.9.6-Windows-x64.zip) | 解压到电脑运行，手机在 Safari 打开控制台显示的局域网地址。 |

[SHA-256 校验](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.6/SHA256SUMS.txt) · [中文连接说明](https://github.com/Nanawei777/pitwall-forza-telemetry#connect) · [源码 ZIP](https://github.com/Nanawei777/pitwall-forza-telemetry/archive/refs/tags/v2.9.6.zip) · [历史版本 2.9.5](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/tag/v2.9.5)

公开版含 4 张车型专图和 73 个赛道布局名称。请直接覆盖安装安卓更新，不必卸载旧版。

Android 16 模拟器已从 2.9.5 覆盖升级，原来的 7180 RPM 和闪红开关保留。点「恢复默认」后按最高转速的 95% 提示。iOS 设备和模拟器编译均已通过，安装 IPA 仍需签名。已用合成遥测验证 7599 和 7600 RPM 的临界点、三种灯组、切车、恢复默认和手动红线持久化。尚未用实体手机和实际游戏验证。[iOS 构建记录](https://github.com/Nanawei777/pitwall-forza-telemetry/actions/runs/49790007260)
