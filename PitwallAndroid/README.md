# Pitwall 赛道遥测 · Android 2.9.4（37）

## v2.9.4 · 双指缩放复盘曲线，恢复默认车图

**复盘长赛道**　打开带驾驶日志的圈速，在车速、踏板或转向曲线上双指张合。所有曲线会显示同一段赛道。放大后左右拖动查看相邻弯道，轻点曲线定位到地图。上下滑动仍可浏览其他读数。点右上角的「倍数 · 全圈」恢复完整视图，点「放大」可单独查看一项。

**恢复默认车图**　在实时仪表的「轮胎状态」右上角点「车图 ›」，选择「恢复默认车图」，核对车型后点「确认恢复」。也可从「设置 → 仪表外观 → 恢复默认车图」进入。只清除该车型在应用里保存的图片，保留相册原图和其他车型的设置。缺少专属车图时显示通用图。

## 圈速记录里的游戏筛选

在「圈速记录」标题下直接选择 **全部游戏 / Motorsport / 地平线 5 / 地平线 6**。首次进入时跟随「设置 → 游戏连接」里选定的游戏。这里的筛选只影响历史记录，不切换数据源，也不会结束正在记录的圈。演示圈独立显示，退出演示后可筛选真实记录。

从复盘返回后会保留原来的筛选和滚动位置。切换游戏筛选会重置车型、赛道、最快圈及之前的勾选。清理日志时请核对确认框里的游戏、范围和圈数。选择“全部游戏”后清理可能涉及多个游戏。地平线没有布局编号，可按车型筛选。旧版缺少布局编号的 Motorsport 记录仍归在 Motorsport 下。

公开版含 4 张专车图、73 个布局名称、随包标定及可再分发的现实宽度参考。未附完整素材包，audit.py 和涉及完整赛道文件的测试仅供持有原始资料时使用。支持 Android 8.0 起，建议先更新 Android System WebView。全新离线 HTML、CSS、JavaScript 组件与原生 Android 宿主，无远程页面，无需 Node 服务或电脑中转。继承原有本机协议、圈速状态机、SQLite v6、地图配准、图包和日志编解码。未使用原版 Android View 编辑器。

## 2.9.3 的游戏选择

在「设置 → 游戏连接 → 更换游戏」切换。Motorsport 接收 Dash 311 或 331 字节。地平线 5 与 6 的 324 字节包按手动选择的游戏归档。地平线 6 建议双方使用 5301。未计时的自由驾驶只显示实时仪表。地平线不支持布局和胎耗，车型按编号区分，记录按游戏隔离，不参与按布局对比与最快圈清理。数据库负数布局键 -5 和 -6 只作归档区分。换挡过渡值 11 显示 N。

## 构建

需要 PowerShell 7、JDK 17、Android Platform 36、Build Tools 36。进入本目录执行

```powershell
.\build.ps1 -Jdk C:\jdk17 -PlatformJar C:\sdk\platforms\android-36\android.jar -BuildTools C:\sdk\build-tools\36.0.0 -Verify
node checks/ui-check.cjs
```

本机原签名目录含 pitwall.p12 和 password.txt，不打入源码包。脱离原工作区独立开发时，去掉 -SigningDirectory 会使用当前项目的 .signing 或生成新密钥。新密钥无法覆盖原安装。不要卸载有历史数据的旧包。构建产物 Pitwall-Telemetry.apk。资源审计可运行 python checks/audit.py 原始赛道资料目录，需 Pillow。

## 开发导航

- app/src/main/assets/ui/layout.js 管理网格、八套预设、分配和交换、旧偏好迁移。保存格式为 pitwall.ui.1，每个方案共享模块外观，通过 wide 与 tall 分别持久化坐标。legacyKeys 固定旧版顺序，不随新读数改名。
- instruments.js 提供 register 注册方法。参数依次为稳定 ID、中文名、最小网格尺寸、三种样式、绘制函数和可选通道。每帧都收到界面尺寸、主题、方案、样式和读数。新读数需同步 PitBridge.frame 的通道顺序、格式函数和容量测试。超过网格容量时编辑器拒绝放入。
- motorsport.js 以 register 注册七个独立模块，使用局部坐标绘制。拟真表盘按尺寸、量程和外观缓存静态刻度，采样刷新只叠加指针和读数。转向通道为 v[8]，范围 -1 至 1，冻结状态由 frame[1] 决定，未连接时没有 frame[9]。不从角速度或其他字段推测实际转角。
- appearance.js 管理每个方案的 primary、accent、skin 和 background。背景图片通过 Android 文件选择器保存到应用私有目录，配置中仅记录编号。默认配色为空时继承原主题。复制方案时可以共用背景，提交方案集后仅回收已无方案引用的私有背景副本。
- app.js 管理导航、方案草稿、撤销、落盘、指针操作、设置和筛选。pit.css 管理界面配色、卡片材质和响应式布局。review.js 独立处理地图投影、双圈对齐结果、损时、曲线和回放。
- app/src/main/java/io/pitwall/fmtelemetry 内，MainActivity 负责本地页面、手势区、文件导入导出。PitBridge 对接网络、采样快照、图库与数据库。MapService 优先读取本机标定，再查随包标定与参考资料。LapLog v4 增加四轮悬架，兼容 v1–3。保留原日志和自定义车图文件名。
- checks/TelemetryCheck.java 由构建脚本执行。checks/send-dash.cjs 从原始资料目录读取 Pitwall-73-layouts.json，参数 laps 300 laps.bin 可生成加长度前缀的合成数据。将 checks/ReplayPackets.java 另行编译为 DEX 后在测试模拟器使用 app_process 运行，参数为样本路径与发包间隔毫秒。驱动仅向模拟器自身 127.0.0.1 的 UDP 5300 发送，不在正式 APK 中。


## 2.9.1 外观数据

应用配色沿用 theme 预设，另加可选 colors 对象和 recentPairs。方案内的 primary、accent 和 grain 分别表示主色、强调色、纹理强度。模块 looks[id] 数组的第 3 个值兼容旧预设字符串和自选颜色对象，第 4 个值为可选强度。缺失的颜色和强度逐项向上继承。修改时先写入草稿，应用配色单独提交。

模块纹理由 pit.css 中的静态背景层控制，避免对每帧做图像滤镜。模块缩略图复用同一套材质。方向盘在 motorsport.js 的 wheelModels 内配置图片、像素轴心和旋转包围半径。换图时同步更新 MainActivity 静态资源白名单和图片检查。

## 回归

在项目目录运行 node checks/ui-check.cjs。安装 Playwright 及 Edge 的开发机还可运行 node checks/web-check.cjs。后者将页面请求限定在本机测试夹具，用浏览器模拟手势和窗口安全区，无需连接游戏。测试覆盖模块点按、删除确认、拖动、互换、缩放、撤销、方案保存、长列表返回定位和转向输入。Android 端的实际测试范围见交付文件中的测试结果。
