# Pitwall 赛道遥测 v2.9.2

支持《极限竞速 Motorsport》（2023）、《极限竞速：地平线 5》和《极限竞速：地平线 6》。在 **设置 → 游戏连接 → 更换游戏** 切换，三个游戏共用自定义仪表方案。

## 选择下载包

| 设备 | 文件 | 使用方法 |
| --- | --- | --- |
| 安卓手机 / 平板 | [下载 APK · 21.3 MiB](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.2/Pitwall-Android-2.9.2.apk) | Android 8.0 起，沿用原包名和签名。已有同签名版本可覆盖升级。 |
| iPhone / iPad | [下载未签名 IPA · 19.7 MiB](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.2/Pitwall-iOS-2.9.2-unsigned.ipa) | iOS 16 起，直接接收 UDP。**需要 Apple 签名，无法直接点开安装**。也可用 [Xcode 工程](https://github.com/Nanawei777/pitwall-forza-telemetry/tree/v2.9.2/ios) 自行签名。 |
| iPhone / iPad 的 Safari | [下载 Windows 转发器 · 36.1 MiB](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.2/Pitwall-Safari-2.9.2-Windows-x64.zip) | Windows x64 解压运行，内含 Java 运行时。手机用 Safari 打开窗口中的局域网网址，无需安装 IPA。 |

[下载 SHA-256 校验文件](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.9.2/SHA256SUMS.txt) · [中文连接教程](https://github.com/Nanawei777/pitwall-forza-telemetry#connect) · [完整源码 ZIP](https://github.com/Nanawei777/pitwall-forza-telemetry/archive/refs/tags/v2.9.2.zip)

## 本版更新

- 增加地平线 5 和 6 的 324 字节遥测支持。两个游戏包长相同，请手动选择。切换前请先完成当前圈，已保存记录会保留。
- 修复换挡时短暂显示 11 的问题。过渡码显示 N，倒挡显示 R，10 挡仍正常显示。
- 新增 iOS 原生接收，支持 iPhone 和 iPad。修复状态栏、灵动岛和底部手势条遮挡。
- 自由组合 28 种仪表，包括拟真转速表、时速表、超大挡位和三种方向盘。支持自选主色与强调色、独立模块材质和整页背景。
- 编辑仪表时点按只选中或编辑，移除需要单独确认。复盘返回后保留列表位置，旧圈速及驾驶日志可继续读取。

## 快速连接

手机与游戏设备接入同一局域网。游戏中开启 Data Out。原生应用填手机 IPv4，Safari 模式填转发器电脑 IPv4。Motorsport 选 Dash / Car Dash，默认 UDP 5300。**地平线 6 建议两端使用 5301**，Safari 包提供 `Start-FH6.cmd`。

地平线仅保存有计时依据的完成圈及可用轨迹。游戏没有胎耗和赛道布局编号，不提供基于布局的最快圈排名、底图匹配及双圈对比。自由漫游不生成虚假圈速。

公开版含 73 个布局名称、4 张车型专图和已公开的标定与参考资料。可导入自己的车图。未包含私人图包、签名密钥或驾驶记录。

已在 Android 16 模拟器、iPhone 16 Pro 模拟器和 Windows WebKit 使用合成数据测试。未进行真机或 PC / Xbox 实际游戏联调。[查看 iOS 构建记录](https://github.com/Nanawei777/pitwall-forza-telemetry/actions/runs/49254151125)
