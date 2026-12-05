# Pitwall 赛道遥测

面向《极限竞速 Motorsport》（2023，俗称《极限竞速 8》）的开源遥测仪表。支持 PC 和 Xbox 版游戏发出的 Data Out。此项目由玩家维护，与 Microsoft、Turn 10 和相关车辆厂商没有隶属关系。

## 下载与连接

| 版本 | 发布文件 | 连接方式 |
| --- | --- | --- |
| Android 2.6.4 | [下载 APK](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/tag/android-v2.6.4) | Android 8.0 及以上。应用直接接收游戏的 UDP 遥测。 |
| iPhone 1.0.0 | [下载 Windows 转发器](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/tag/iphone-v1.0.0) | Windows x64 转发器接收 UDP。iPhone 通过 Safari 查看，可添加到主屏幕。 |

手机与运行游戏的设备接入同一局域网。在游戏中启用 **Data Out**，选择 **Dash / Car Dash（车辆仪表板）**，端口默认 **5300**。

- **Android**。安装 APK，打开「设置 → 游戏连接」，将游戏目标 IP 填为页面显示的手机 IPv4 地址。圈速保存在手机上。
- **iPhone**。在 Windows 电脑解压 ZIP，打开 `Start-Pitwall.cmd`。游戏目标 IP 填转发器电脑的 IPv4 地址。iPhone 用 Safari 打开转发器窗口显示的网址。使用期间保留转发器窗口，圈速保存在电脑上。详见 [iPhone 使用和构建说明](iphone/README.md)。

[Forza Data Out 格式](https://support.forza.net/hc/en-us/articles/21742934024211-Forza-Motorsport-Data-Out-Documentation)

## 功能

- 实时显示车速、挡位、转速、踏板、轮胎温度、胎面剩余和 G 力。可分别开关模块和滑移黄光。游戏暂停时保留最后一帧。
- 按赛道布局和车型保存圈速，可筛选记录、查看最快圈、对比、逐圈删除和回放走线。倒带后的重新驾驶会覆盖被撤销的记录。
- 走线以绿色实线显示油门、虚线显示滑行、红色实线显示刹车。横屏查看日志时，地图固定在左侧，右侧曲线独立滚动。两版都支持竖屏。
- 公开版内置 73 个布局名称和 5 个现实赛道的宽度参考。缺少底图时仍可查看实跑走线。Android 和 iPhone 都支持为车型设置替换图片。

## 游戏赛道宽度标定

内置标定版包含 **纽博格林北环（Nordschleife，布局 32）**和**霍根海姆全布局（Full Circuit，布局 250）**。数据由 Nanawei777 在《极限竞速 Motorsport》中分别沿左右赛道边缘跑圈取得，用于对照游戏中的实际走线。宽度会随路段变化，是两条边界采样轨迹之间的估算距离。

- [Android 2.6.4 标定版 APK](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/android-v2.6.4/Pitwall-Telemetry-Calibrated.apk)
- [iPhone 1.0.0 标定版 Windows 转发器](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/iphone-v1.0.0/Pitwall-iPhone-Windows-Calibrated.zip)
- [标定数据说明与原始文件](calibrations/README.md)

## 从源码构建

使用 Windows、PowerShell 和 JDK 17。Android 另需 Android SDK Platform 36 与 Build Tools 36.0.0。

```powershell
.\build.ps1 -Jdk 'C:\path\to\jdk-17' `
    -PlatformJar 'C:\path\to\sdk\platforms\android-36\android.jar' `
    -BuildTools 'C:\path\to\sdk\build-tools\36.0.0' -Verify

.\iphone\build.ps1 -Jdk 'C:\path\to\jdk-17'
```

Android 源码位于 `app/`。iPhone 的网页和 Windows 转发器位于 `iphone/`，共用 Android 项目的遥测解析、日志和赛道匹配逻辑。Android 本地构建会用自己生成的签名，覆盖已有安装需沿用原签名。

构建标定版时，在对应命令追加 `-TrackLayouts .\calibrations\pitwall-track-layouts.pitmaps`。

## 许可

项目原创源码和文档采用 [MIT 许可证](LICENSE)。第三方资料按各自许可证使用，见 [素材出处与许可](THIRD_PARTY.md)。
