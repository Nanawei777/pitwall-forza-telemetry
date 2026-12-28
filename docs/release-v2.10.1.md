# Pitwall 赛道遥测 v2.10.1 · Stream Dock N4 v0.8.4

手机现在可以接收五款游戏的遥测。极限竞速系列继续使用 Data Out，新增的两款游戏通过 Windows 上的 **Stream Dock N4 插件 0.8.4** 转发。新游戏主要用于实时仪表，支持的读数取决于游戏提供的数据。

**换挡灯分两步提示。** 默认在红线的 95% 亮满并保留原色，到 100% 才整排闪红。例如车辆上限为 8000 RPM，7600 RPM 时仍能看到原来的灯色，达到 8000 RPM 后开始闪红。未手动设置时使用遥测上限，旧版保存的单车红线继续生效。可在放大的换挡灯或转速表中选择「红线 → 恢复默认」。

**N4 旋钮和按键。** 旋转设置红线，按下清除手动值，恢复当前车辆上限。没有有效上限时可以手动设定。按键能显示挡位、车速、转速、当前圈、上一圈和最快圈。胎温、轮胎剩余寿命仅在游戏提供对应数据时显示。

## 下载与安装

| 平台 | 下载 | 使用说明 |
| --- | --- | --- |
| 安卓手机与平板 | [Android APK](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.10.1/Pitwall-Android-2.10.1.apk) | Android 8.0 起，沿用原包名与签名。请直接覆盖升级。 |
| iPhone 和 iPad | [未签名 IPA](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.10.1/Pitwall-iOS-2.10.1-unsigned.ipa) | iOS 16 起，安装需要 Apple 签名。也可用 [Xcode 工程](https://github.com/Nanawei777/pitwall-forza-telemetry/tree/v2.10.1/ios) 签名运行。 |
| Safari | [Windows x64 转发器 ZIP](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.10.1/Pitwall-Safari-2.10.1-Windows-x64.zip) | 解压后运行 `Start-Pitwall.cmd`，在手机打开窗口中的局域网网址。地平线 6 可用 `Start-FH6.cmd`。 |
| Stream Dock N4 | [插件 0.8.4 ZIP](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.10.1/Pitwall-N4-0.8.4.zip) | 退出 Stream Dock，解压后运行 `Install.cmd`，看到 27/27 后重新打开。 |

[SHA-256 校验](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.10.1/SHA256SUMS.txt) · [中文连接说明](https://github.com/Nanawei777/pitwall-forza-telemetry#connect) · [源码 ZIP](https://github.com/Nanawei777/pitwall-forza-telemetry/archive/refs/tags/v2.10.1.zip) · [历史版本 2.9.6](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/tag/v2.9.6)

## 连接提示

- BeamNG.drive 由 Pit House 接收 UDP 4450，转发至本机 4451。AC EVO 进入驾驶后由插件读取共享内存。
- 在插件中开启手机转发，原生版填手机 IP，电脑本机运行 Safari 转发器时填 `127.0.0.1`，默认端口 5300。勾选「手机跟随 N4 红线」即可同步两款新游戏的红线。方向盘灯仍由 Pit House 控制。
- 公开版含 4 张车型专图和 73 个赛道布局名称。已用合成数据检查遥测解析、仪表界面和红线触发条件，尚未完成五款游戏与全部实体设备的组合实测。
