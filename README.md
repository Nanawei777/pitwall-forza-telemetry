<h1 align="center">Pitwall 赛道遥测</h1>
<p align="center"><strong>v2.10.1</strong>　·　极限竞速 Motorsport　/　地平线 5　/　地平线 6　/　BeamNG.drive　/　Assetto Corsa EVO</p>

<p align="center">
  <a href="https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.10.1/Pitwall-Android-2.10.1.apk"><img src="docs/v2.9.2/android.svg" width="218" alt="下载安卓 APK"></a>
  <a href="https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.10.1/Pitwall-iOS-2.10.1-unsigned.ipa"><img src="docs/v2.9.2/ios.svg" width="218" alt="下载iOS 未签名 IPA"></a>
  <a href="https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.10.1/Pitwall-Safari-2.10.1-Windows-x64.zip"><img src="docs/v2.9.2/safari.svg" width="218" alt="下载Safari 转发器 Windows ZIP"></a>
</p>

<p align="center">
  <a href="https://github.com/Nanawei777/pitwall-forza-telemetry/releases/tag/v2.10.1">更新日志</a>　·　<a href="#connect">连接教程</a>　·　<a href="https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.10.1/SHA256SUMS.txt">SHA-256 校验</a>　·　<a href="https://github.com/Nanawei777/pitwall-forza-telemetry/archive/refs/tags/v2.10.1.zip">源码 ZIP</a>
</p>

把手机固定在方向盘旁，实时查看车速、挡位、转速、轮胎和踏板。跑完后，点选地图或曲线即可回到对应位置，查看当时的制动、转向和给油。

| 设备 | 直接下载 | 安装方式 |
| --- | --- | --- |
| 安卓手机、平板 | [Android APK](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.10.1/Pitwall-Android-2.10.1.apk) | Android 8.0 起。保留原包名与签名，旧版用户可覆盖升级。 |
| iPhone、iPad | [iOS 未签名 IPA](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.10.1/Pitwall-iOS-2.10.1-unsigned.ipa) | iOS 16 起。**需要 Apple 签名，不能直接点开安装**。可使用 [Xcode 工程](ios/README.md) 签名运行。 |
| iPhone、iPad 的 Safari | [Windows x64 转发器 ZIP](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.10.1/Pitwall-Safari-2.10.1-Windows-x64.zip) | 无需安装 IPA。电脑运行转发器，手机在 Safari 打开局域网地址。已内置 Java 运行时。 |
| Stream Dock N4 | [插件 0.8.4 ZIP](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/v2.10.1/Pitwall-N4-0.8.4.zip) | Windows 电脑解压运行 Install.cmd。两款新游戏需配套使用。 |

## v2.10.1 · 接入 BeamNG.drive 和 Assetto Corsa EVO

手机现在可以接收五款游戏的遥测。极限竞速系列继续使用 Data Out，新增的两款游戏通过 Windows 上的 **Stream Dock N4 插件 0.8.4** 转发。新游戏主要用于实时仪表，支持的读数取决于游戏提供的数据。

**换挡灯分两步提示。** 默认在红线的 95% 亮满并保留原色，到 100% 才整排闪红。例如车辆上限为 8000 RPM，7600 RPM 时仍能看到原来的灯色，达到 8000 RPM 后开始闪红。未手动设置时使用遥测上限，旧版保存的单车红线继续生效。可在放大的换挡灯或转速表中选择「红线 → 恢复默认」。

**N4 旋钮和按键。** 旋转设置红线，按下清除手动值，恢复当前车辆上限。没有有效上限时可以手动设定。按键能显示挡位、车速、转速、当前圈、上一圈和最快圈。胎温、轮胎剩余寿命仅在游戏提供对应数据时显示。

[N4 安装与设置](StreamDock/README.md) · [更新说明](docs/release-v2.10.1.md)

![Pitwall 手机仪表和 N4 按键、灯带示例，使用演示数据](docs/pitwall-n4.png)

## v2.9.5 · 逐车红线、圈速等级与比赛末圈

**设置换挡转速**　点换挡灯、车辆仪表或转速表放大，点右上角「红线」。可以直接输入 RPM，也可用 ±100 或 ±500 微调，然后点「保存红线」。按游戏和车型记忆，同一车型的不同改装共用一条红线。没有连接车辆时，可以从「设置 → 提醒与记录 → 换挡红线」选择有记录的车型。演示单独保存。

**联动换挡提示**　开启「设置 → 提醒与记录 → 红线闪红光」后，到达设定值时屏幕边缘闪红，换挡灯全亮，转速读数变红。转速表红区同步移动。回落、暂停或断流后停止闪红。开关默认关闭，不影响仪表本身。当前版以遥测上限或手动设置为红线。

**圈速与末圈**　列表、详情和对比选择页显示每圈的车辆性能等级与 PI。旧圈没有记录的字段显示「—」。按游戏的 PI 分段显示等级，同时保存遥测等级编号。最快圈与清理分组规则保持不变。修复计时先清零、正式成绩稍后才到或赛后继续发包时的部分漏记。停在列表顶部时新成绩置顶，下翻后仍保留阅读位置。

| 设置当前车型 | 到达 7180 RPM | 末圈与车辆等级 |
| :---: | :---: | :---: |
| ![调整换挡红线](docs/v2.9.5/redline.png) | ![红线灯组和边缘提醒](docs/v2.9.5/shift.png) | ![每圈 PI 与末圈](docs/v2.9.5/laps.png) |

截图取自 Android 16 模拟器，使用合成遥测。[更新说明和验证范围](docs/release-v2.9.5.md)

## v2.9.4 · 双指缩放复盘曲线，恢复默认车图

**复盘长赛道**　打开带驾驶日志的圈速，在车速、踏板或转向曲线上双指张合。所有曲线会显示同一段赛道。放大后左右拖动查看相邻弯道，轻点曲线定位到地图。上下滑动仍可浏览其他读数。点右上角的「倍数 · 全圈」恢复完整视图，点「放大」可单独查看一项。

**恢复默认车图**　在实时仪表的「轮胎状态」右上角点「车图 ›」，选择「恢复默认车图」，核对车型后点「确认恢复」。也可从「设置 → 仪表外观 → 恢复默认车图」进入。只清除该车型在应用里保存的图片，保留相册原图和其他车型的设置。缺少专属车图时显示通用图。

| 安卓 · 同一弯道的三组曲线 | 21 公里测试圈 · 放大 56 倍 | 安卓 · 恢复车图 |
| :---: | :---: | :---: |
| ![车速踏板转向联动](docs/v2.9.4/chart-zoom.png) | ![双指缩放至约 380 米](docs/v2.9.4/long-track.png) | ![恢复当前车辆的车图](docs/v2.9.4/restore-car.png) |

左右两图来自 Android 16 模拟器，中图来自浏览器触控测试。均使用模拟数据。[本次更新与验证范围](docs/release-v2.9.4.md)

## 按游戏查看圈速

在 **圈速记录** 标题下点选 **全部游戏 / Motorsport / 地平线 5 / 地平线 6**。每次启动默认显示当前接收游戏的记录。查看另一款游戏的历史圈速不会切换接收源，也不会中断采样。演示数据独立显示。

切换游戏筛选会清除旧的车型、赛道和勾选状态。清理前请核对确认框中的游戏和圈数。地平线可以按车型筛选，旧版缺少布局编号的 Motorsport 记录仍归在 Motorsport 下。[详细更新说明](docs/release-v2.9.3.md)

## 运行截图

| 圈速筛选 · 安卓 | 实时仪表 · iPhone | 走线复盘 · 安卓 |
| :---: | :---: | :---: |
| ![安卓圈速记录顶部的四个游戏选项](docs/v2.9.3/lap-games.png) | ![iPhone 上的地平线 6 仪表和转向输入](docs/v2.9.2/ios-horizon.png) | ![安卓上的采样走线和车速曲线](docs/v2.9.2/android-review.png) |

圈速筛选截图来自 Android 16 模拟器的 2.9.3，实时仪表与走线图来自 2.9.2 的 iPhone 16 Pro 和 Android 16 模拟器。截图使用合成数据。本次 iOS 界面和 Safari 版在 Windows WebKit 测试。尚未用实体手机与 PC 或 Xbox 游戏联调。[查看 iOS 自动检查状态](https://github.com/Nanawei777/pitwall-forza-telemetry/actions/runs/49790007260)

<a id="connect"></a>

## 连接教程

### BeamNG.drive 和 Assetto Corsa EVO

退出 Stream Dock，完整解压 N4 插件包，运行 `Install.cmd`。看到 `Done` 和 `27/27` 后重新打开 Stream Dock。在手机「设置 → 游戏连接 → 更换游戏」中选择对应游戏。

| 游戏 | 电脑端接法 | 可用数据 |
| --- | --- | --- |
| BeamNG.drive | 游戏发送至 MOZA Pit House 的 UDP 4450，再由 Pit House 转发至本机 4451，供 N4 插件接收 | 车速、挡位、转速与踏板等。本接法不包含圈速、胎温和胎耗。 |
| Assetto Corsa EVO | 在 Windows 上进入驾驶，N4 插件读取游戏共享内存 | 实时仪表可用，暂不提供胎耗。 |

在插件中打开手机转发。原生应用填手机的局域网 IPv4 和接收端口，默认 UDP 5300。Safari 转发器与插件在同一电脑时填 `127.0.0.1` 和转发器的 UDP 端口。手机仍需在 Safari 打开电脑显示的完整局域网网址。

两款新游戏可勾选「手机跟随 N4 红线」。请配套更新手机端与插件，旧版插件可能把 95% 的亮满转速发给手机。MOZA 方向盘换挡灯由 Pit House 独立控制，N4 旋钮不会改写方向盘预设。

### 极限竞速系列

1. **接入同一局域网。** 手机和运行游戏的 PC 或 Xbox 连接同一路由器。原生应用需要允许访问局域网，并保持在前台。
2. **选择游戏。** 在「设置 → 游戏连接 → 更换游戏」选择当前作品。地平线两代的数据包长度相同，请手动选择。切换前请先跑完当前圈，已经保存的记录会保留。
3. **填写接收地址。** 进入游戏的 HUD 与游戏玩法设置，打开 Data Out。使用安卓或 iOS 原生版时，填应用设置页显示的手机 IPv4。使用 Safari 时，填转发器电脑的 IPv4。游戏与接收端使用相同的 UDP 端口。
4. **开始驾驶。** 看到「实时接收」后即可使用。暂停或断流时保留上一帧。暂时没有连接游戏时，可点「试用演示」，演示圈不会写入正式记录。

| 游戏 | 游戏内设置 | 建议 UDP 端口 |
| --- | --- | --- |
| [Motorsport（2023）](https://support.forza.net/hc/en-us/articles/21742934024211-Forza-Motorsport-Data-Out-Documentation) | Dash / Car Dash，331 或旧版 311 字节 | 5300 |
| [地平线 5](https://github.com/bebulli/fh5-telemetry#packet-format) | Data Out，324 字节 | 5300 |
| [地平线 6](https://support.forza.net/hc/en-us/articles/51744149102611-Forza-Horizon-6-Data-Out-Documentation) | Data Out，324 字节。按官方建议避开 5200–5300 | **5301** |

### Safari 版如何启动

在 Windows x64 电脑上完整解压 ZIP。双击 `Start-Pitwall.cmd` 使用 UDP 5300，地平线 6 可双击 `Start-FH6.cmd` 使用 5301。脚本只切换端口，仍需在页面里选游戏。

在手机 Safari 输入窗口中显示的**完整局域网网址**，保留末尾的随机路径。手机不要填 127.0.0.1。保持电脑窗口开启，每次重启使用新网址。只在可信的局域网使用，勿把 HTTP 8787 暴露到公网。数据保存在浏览器中，清除网站数据或更换电脑 IP 会影响读取。

## 仪表和复盘功能

- 增加地平线 5、6 和 iOS 原生接收。五款游戏共用仪表方案，地平线按所选游戏区分车辆和记录。
- 修复换挡时短暂显示 11 的问题。过渡码显示 N，倒挡显示 R，10 挡正常显示。
- 在「设置 → 仪表外观 → 编辑仪表」组合 28 种仪表，每种有三种样式。可选拟真表盘、超大挡位和旋转方向盘。转向读数为输入比例。
- 应用、方案和单个模块都可以搭配主色与强调色。支持整页自定义背景、碳纤维、缎面陶瓷和烟晶等材质。点按模块只选中或编辑，移除需要单独确认。
- 从复盘返回时保留列表位置。旧版圈速和驾驶日志可继续读取。iPhone 界面避开灵动岛和底部手势条。

### 计时与赛道资料

Motorsport 可按赛道布局与车型查看最快圈、对比两圈和回放走线。实线表示给油，虚线表示滑行，红色实线表示制动。估算圈不参与最快圈排名。

地平线只保存有计时依据的完成圈和可用轨迹。自由漫游不生成虚假圈速。游戏不提供胎耗与布局编号，因此不支持按布局排名、自动底图匹配和同布局双圈对比。

公开版含 73 个布局名称和 4 张车型专图。可自行导入车图，缺少可靠底图时查看实跑走线。包含 Nanawei777 沿赛道两侧实跑的纽博格林北环（布局 32）与霍根海姆全布局（布局 250）标定。[标定来源和适用范围](calibrations/README.md)

## 开发与历史版本

- [Android 构建与组件开发](PitwallAndroid/README.md) · [安卓使用指南](PitwallAndroid/中文使用指南.md)
- [iOS 原生项目、Safari 及本地测试](ios/README.md) · [发布说明](docs/release-v2.10.1.md)
- [v2.9.2 下载](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/tag/v2.9.2) · [Android 2.6.4](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/tag/android-v2.6.4) · [iPhone 1.0.0](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/tag/iphone-v1.0.0) · [全部版本](https://github.com/Nanawei777/pitwall-forza-telemetry/releases)

当前工程在 `PitwallAndroid/`、`ios/` 和 `StreamDock/`。根目录的 `app/`、`iphone/` 与旧构建脚本保留供历史版本使用。公开源码不含签名私钥、驾驶记录和私人图包。

本项目由玩家维护，与 Microsoft、Turn 10 及车辆厂商无隶属关系。原创代码与文档使用 [MIT 许可证](LICENSE)。第三方资料见 [素材出处与许可](PitwallAndroid/THIRD_PARTY.md)。
