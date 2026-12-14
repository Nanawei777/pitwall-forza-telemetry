# Pitwall 赛道遥测 · iOS 2.9.3

## 圈速记录里的游戏筛选

在「圈速记录」标题下直接选择 **全部游戏 / Motorsport / 地平线 5 / 地平线 6**。首次进入时跟随「设置 → 游戏连接」里选定的游戏。这里的筛选只影响历史记录，不切换数据源，也不会结束正在记录的圈。演示圈独立显示，退出演示后可筛选真实记录。

从复盘返回后会保留原来的筛选和滚动位置。切换游戏筛选会重置车型、赛道、最快圈及之前的勾选。清理日志时请核对确认框里的游戏、范围和圈数。选择“全部游戏”后清理可能涉及多个游戏。地平线没有布局编号，可按车型筛选。旧版缺少布局编号的 Motorsport 记录仍归在 Motorsport 下。

## iPhone 和 iPad 直接接收

1. 在 Mac 上用 Xcode 打开 `Pitwall.xcodeproj`，选择 Pitwall 目标。在 Signing & Capabilities 中选自己的 Team 并启用自动签名。如标识符已被占用，改成自己可用的 Bundle Identifier。选择 iPhone 或 iPad 并运行。目标为 iOS 16 以上，导出个人标定建议 17 以上。未签名 IPA 不能直接在手机上安装。
2. 允许局域网访问，在「设置 → 游戏连接 → 更换游戏」选择对应作品。手机与 PC 或 Xbox 接入同一局域网，游戏的 Data Out 填手机 IPv4 及相同端口，进入驾驶并保持应用前台。切换游戏会结束未存的当前圈。
3. 「设置 → 仪表外观 → 编辑仪表」调整模块、配色和背景。演示可体验两圈对比。真实记录、图片、个人标定和布局保存在本机，与安卓数据独立。退出前台会停止监听。未接收到有效数据时保留等待或冻结状态。

| 游戏 | 格式 | 记录范围 |
| --- | --- | --- |
| Motorsport 2023 | Dash / Car Dash，331 或旧版 311 字节，默认 UDP 5300 | 有效计时圈、驾驶日志、实跑路线。旧包没有布局号与胎耗 |
| 地平线 5 | Data Out，324 字节 | 有效计时圈与可用轨迹，车辆按编号显示 |
| 地平线 6 | Data Out，324 字节，建议两端改用 5301 | 同地平线 5。避免使用游戏占用的 5200–5300 范围 |

地平线两款游戏需手动区分。不支持胎耗、自动识别布局、按布局比较和底图标定。自由漫游和未发送计时或越线证据的赛事只显示能获取的读数，不推算虚假圈速。转向为归一化输入。换挡过渡码 11 和 255 显示为 N，倒挡为 R。

## 无需安装的 Safari 方式

在可信家庭局域网内，电脑进入带有 `Web` 文件夹的转发器目录。使用 Java 17 或更高版本，Windows 可运行 `Start-Pitwall.cmd`。带 runtime 的本机包可直接运行。也可以执行

```sh
java --add-modules jdk.httpserver Relay.java 5301 8787
```

参数依次为接收 UDP 和 HTTP 端口，省略时使用 5300 和 8787。在 iPhone 的 Safari 中输入电脑窗口中显示的完整局域网地址（含随机路径，勿用 127.0.0.1）。游戏填**转发器电脑的 IPv4** 和 UDP 端口。保持窗口打开。链接每次启动变化。只在受信局域网使用，勿将 HTTP 端口暴露至公网。不要和其他监听程序占用同一端口。

Safari 版按电脑地址及 HTTP 端口在浏览器本地保存。更换地址、无痕浏览或清理网站数据会影响读取。大量导入图片可能超出浏览器存储限额。浏览器和 iOS 应用数据相互独立。

## 开发

Swift 宿主用 Network.framework 收发本机网络事件，WKWebView 打开随包文件。Web/telemetry.js 负责解包、采样、倒转及对齐，bridge.js 对接宿主存储或 Safari。界面源文件在安卓目录的 assets/ui，改动后运行 `python3 ios/sync.py` 再提交生成文件。仓库版含 73 个布局名称、12 份标定或参考底图及 4 张专车图，其余可用实跑轨迹和自定义车图。素材说明见仓库内 PitwallAndroid/THIRD_PARTY.md。

```sh
node ios/Tests/protocol.cjs
node PitwallAndroid/checks/ui-check.cjs
# 另需 Playwright、WebKit 和 JDK 17
node ios/Tests/webkit.cjs
```

参考 [FH6 官方协议](https://support.forza.net/hc/en-us/articles/51744149102611-Forza-Horizon-6-Data-Out-Documentation) 与 [FH5 抓包校验](https://github.com/bebulli/fh5-telemetry#packet-format)。合成包测试无法覆盖所有游戏模式与真机权限行为。
