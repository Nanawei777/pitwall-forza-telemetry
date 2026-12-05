# 游戏内双边赛道宽度标定

标定数据由 Nanawei777 在《极限竞速 Motorsport》（2023）中采集。每个布局分别沿赛道左边缘和右边缘跑圈，再根据两侧轨迹生成路面边界。沿线宽度来自对应采样点之间的距离，适用于游戏内走线对照，采样偏离边缘会影响估算结果。

| 赛道布局 | 遥测布局 ID |
| --- | ---: |
| 纽博格林北环（Nürburgring Nordschleife） | 32 |
| 霍根海姆全布局（Hockenheimring Full Circuit） | 250 |

原始标定包的格式为 Pitwall `.pitmaps`，内容为布局 ID 和游戏内双侧边界坐标。SHA-256 为 `6290b880e89f4abfbe679023f148479b0771031782e9110cf71f76ce1d350d2f`。

- [下载原始标定包](https://github.com/Nanawei777/pitwall-forza-telemetry/raw/refs/heads/main/calibrations/pitwall-track-layouts.pitmaps)
- [下载 Android 标定版](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/android-v2.6.4/Pitwall-Telemetry-Calibrated.apk)，安装后打开「圈速记录 → 赛道图」。
- [下载 iPhone 标定版 Windows 转发器](https://github.com/Nanawei777/pitwall-forza-telemetry/releases/download/iphone-v1.0.0/Pitwall-iPhone-Windows-Calibrated.zip)，在 Windows 启动转发器后，用 iPhone 的 Safari 打开「赛道」。

从源码构建时，将原始文件用作 Android 或 iPhone 构建脚本的 `-TrackLayouts` 参数。标定版安装包已内置这份数据。
