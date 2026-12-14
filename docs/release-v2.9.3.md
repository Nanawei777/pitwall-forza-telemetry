# Pitwall 赛道遥测 v2.9.3

在 **圈速记录** 标题下点选 **全部游戏、Motorsport、地平线 5、地平线 6**，不用先打开赛道筛选。即使还没跑过某款游戏，也能看到对应选项。

| 平台 | 下载 | 使用说明 |
| --- | --- | --- |
| 安卓手机与平板 | [Android APK](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.3/Pitwall-Android-2.9.3.apk) | Android 8.0 起。沿用原包名和签名，直接覆盖升级，保留原有记录。 |
| iPhone 和 iPad | [未签名 IPA](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.3/Pitwall-iOS-2.9.3-unsigned.ipa) | iOS 16 起，安装需要 Apple 签名。也可用 [Xcode 项目](https://github.com/Nanawei777/pitwall-forza-telemetry/tree/v2.9.3/ios) 签名运行。 |
| Safari | [Windows x64 转发器 ZIP](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.3/Pitwall-Safari-2.9.3-Windows-x64.zip) | 解压到电脑运行，手机在 Safari 打开控制台显示的局域网地址。 |

[SHA-256 校验](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.3/SHA256SUMS.txt) · [中文连接说明](https://github.com/Nanawei777/pitwall-forza-telemetry#connect) · [源码 ZIP](https://github.com/Nanawei777/pitwall-forza-telemetry/archive/refs/tags/v2.9.3.zip) · [历史版本 2.9.2](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/tag/v2.9.2)

## 筛选与清理

- 进入圈速页时默认跟随当前接收的游戏。手动筛选只改变历史列表，不改变正在接收的游戏。更换接收游戏仍在「设置 → 游戏连接」操作。
- 从复盘返回后保留游戏筛选和滚动位置。切换筛选时清除旧勾选，车型和赛道选项只取自对应游戏。
- 清理日志或删除记录前显示游戏名称、范围和圈数。没有匹配记录时不执行清理。要跨游戏操作，请先选「全部游戏」。
- 地平线没有赛道布局编号，支持按车型筛选。旧版缺少布局编号的 Motorsport 记录仍可在 Motorsport 中找到。演示数据独立显示。
- 安卓切换接收游戏时，若旧连接尚未释放端口，会短暂重试。端口持续被占用时仍显示监听错误。

[查看安卓筛选栏截图](https://github.com/Nanawei777/pitwall-forza-telemetry/blob/v2.9.3/docs/v2.9.3/lap-games.png) · [iOS 自动检查状态](https://github.com/Nanawei777/pitwall-forza-telemetry/actions/runs/49258891447)

公开资源版包含 4 张专车图和 73 个布局名称。已通过安卓模拟器 2.9.2 覆盖升级、圈速分组、浏览器触摸与清理范围测试。本次验证使用合成数据，未连接真机或实际游戏。

iOS 的 Swift 代码和 Xcode 工程与 2.9.2 相同。此版 IPA 沿用[上版 Xcode 构建的原生程序](https://github.com/Nanawei777/pitwall-forza-telemetry/actions/runs/49254151125)，重新打包更新后的界面、筛选逻辑和版本信息。包内 Web 资源已在 WebKit 测试，安装前仍需 Apple 签名。
