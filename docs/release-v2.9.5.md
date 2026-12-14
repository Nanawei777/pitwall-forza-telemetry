# Pitwall 赛道遥测 v2.9.5

**设置换挡转速**　点换挡灯、车辆仪表或转速表放大，点右上角「红线」。可以直接输入 RPM，也可用 ±100 或 ±500 微调，然后点「保存红线」。按游戏和车型记忆，同一车型的不同改装共用一条红线。没有连接车辆时，可以从「设置 → 提醒与记录 → 换挡红线」选择有记录的车型。演示单独保存。

**联动换挡提示**　开启「设置 → 提醒与记录 → 红线闪红光」后，到达设定值时屏幕边缘闪红，换挡灯全亮，转速读数变红。转速表红区同步移动。回落、暂停或断流后停止闪红。开关默认关闭，不影响仪表本身。未设置时沿用最高转速的 96% 作为提示值。游戏只提供当前转速和最高转速，默认值可能与游戏画面不同。不会自动学习或覆盖你的设置。

**圈速与末圈**　列表、详情和对比选择页显示每圈的车辆性能等级与 PI。旧圈没有记录的字段显示「—」。按游戏的 PI 分段显示等级，同时保存遥测等级编号。最快圈与清理分组规则保持不变。修复计时先清零、正式成绩稍后才到或赛后继续发包时的部分漏记。停在列表顶部时新成绩置顶，下翻后仍保留阅读位置。

| 平台 | 下载 | 使用说明 |
| --- | --- | --- |
| 安卓手机与平板 | [Android APK](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.5/Pitwall-Android-2.9.5.apk) | Android 8.0 起。沿用原包名和签名，直接覆盖升级，保留原有记录。 |
| iPhone 和 iPad | [未签名 IPA](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.5/Pitwall-iOS-2.9.5-unsigned.ipa) | iOS 16 起，安装需要 Apple 签名。也可用 [Xcode 项目](https://github.com/Nanawei777/pitwall-forza-telemetry/tree/v2.9.5/ios) 签名运行。 |
| Safari | [Windows x64 转发器 ZIP](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.5/Pitwall-Safari-2.9.5-Windows-x64.zip) | 解压到电脑运行，手机在 Safari 打开控制台显示的局域网地址。 |

[SHA-256 校验](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.5/SHA256SUMS.txt) · [中文连接说明](https://github.com/Nanawei777/pitwall-forza-telemetry#connect) · [源码 ZIP](https://github.com/Nanawei777/pitwall-forza-telemetry/archive/refs/tags/v2.9.5.zip) · [历史版本 2.9.4](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/tag/v2.9.4)

公开版含 4 张车型专图和 73 个赛道布局名称。请直接覆盖安装安卓更新，不必卸载旧版。

## 验证与限制

- Android 16 模拟器，1200 × 2670。由 2.9.4 覆盖升级，旧驾驶日志可打开。使用合成 UDP 数据，第一圈 S 795，第二圈 R 867。末圈未增加圈号，计时清空后重复发送正式结果，11.996 秒只入库一次，复盘可打开。
- 模拟器保存 7180 RPM 后冷启动，验证闪红开关和放大后的快捷入口。浏览器另测 7199、7200、7300 RPM、三种灯组、暂停、断流、切换车辆、游戏和演示隔离。通过 8 种窗口尺寸、列表位置和双指复盘回归。
- Android 协议与圈速测试覆盖 311、331、324 字节、暂停、倒转、结束数据延迟、重复结算和估算圈。WebKit 测试覆盖转发器、等级持久化、复盘和恢复车图。
- 游戏没有提供可确认的成绩或越线证据时，不会把断流、暂停或退出直接算成完圈。安卓有越线证据但缺正式成绩时可保存估算圈，不计入最快圈。无法补回升级前从未写入的圈。
- 本次未连接小米 15、实体 iPhone、PC 或 Xbox 上的实际游戏。iOS 未签名包沿用已核对的原生可执行文件，更新界面、记录逻辑与版本信息。未验证本版 Xcode 编译和签名安装。[查看 iOS 自动构建](https://github.com/Nanawei777/pitwall-forza-telemetry/actions/runs/49345483750)
