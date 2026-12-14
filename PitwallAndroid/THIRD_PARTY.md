# 素材出处与许可

项目根目录的 MIT 许可证适用于本项目原创代码和文档。以下独立资料沿用原许可。

| 资料 | 出处与许可 |
| --- | --- |
| 赛道与车名表 | [Forza Motorsport Cars & Tracks Ordinals IDs](https://github.com/bluemanos/forza-motorsport-car-track-ordinal/tree/7989547cb5ac61dc1a7b6c1d5bc14a75beb6df90)，MIT。原许可位于 `app/src/main/res/raw/fm8_catalog_license.txt`。 |
| 银石大奖赛、纽博格林 GP、霍根海姆全布局、布兰兹哈奇大奖赛的现实宽度参考 | [TUMFTM racetrack-database](https://github.com/TUMFTM/racetrack-database)，LGPL-3.0。应用在运行时读取独立 CSV。原始数据及原许可位于 `app/src/main/assets/real-track-widths/`。 |
| 巴瑟斯特边线 | [TUMRT 三维原始数据](https://github.com/TUMRT/sampling_based_3D_local_planning/blob/6a8547df3121d46b4cb3ad76ea0501bc8f3f7be2/data/track_bounds/mpcb_bounds_3d.csv)，GPL-3.0。应用在运行时读取独立 CSV，保留原始数据和原许可。 |
| 六个全布局的逐段现实宽度参考 | [Track Atlas](https://pages.tobi.lutke.com/track-atlas/)，几何含 © OpenStreetMap contributors，ODbL 1.0。地图来源、影像年份和覆盖情况见 [TRACK_ATLAS.txt](app/src/main/assets/real-track-widths/TRACK_ATLAS.txt)。 |
| 12 个布局的等宽示意 | FIA、INDYCAR、赛道运营方和 Porsche Track Experience 公布的宽度与圈长。来源和绘制口径见 [PUBLISHED_WIDTHS.txt](app/src/main/assets/real-track-widths/PUBLISHED_WIDTHS.txt)。 |
| 纽北、纽博格林 GP 和斯帕经纬度中心线 | © OpenStreetMap contributors，[ODbL 1.0](https://www.openstreetmap.org/copyright)，经 [Racetrack Atlas 数据](https://racetrackatlas.com/assets/circuits/geometry.json) 取得。 |
| 纽博格林正射影像 | © GeoBasis-DE / LVermGeoRP (2026)，[dl-de/by-2-0](https://www.govdata.de/dl-de/by-2-0)，[官方来源](https://lvermgeo.rlp.de/geodaten-geoshop/open-data)。Daten bearbeitet，图像以 EPSG:3857 裁切并拼接。 |
| 斯帕正射影像 | Service public de Wallonie (SPW)，Orthophotos 2024（2026-01-15），[官方数据与 CC BY 4.0 许可](https://geoportail.wallonie.be/catalogue/a12b5915-e56e-4827-8e4c-1f774934a2b1.html)。图像以 EPSG:3857 裁切并缩小。 |
| Android 影像默认对齐点 | [SimHub Live Map 社区坐标参考](https://github.com/vgarcia007/simhub-live-map#track-data-for-clients)，为实际报出的少量配对坐标。 |
| Windows 转发器的 Java 运行时 | Zulu OpenJDK。逐模块许可和第三方声明位于发行 ZIP 的 `runtime/legal/`。 |

车辆顶视图含生成素材和用户提供的图包，品牌和车型名用于辨识车辆。Nanawei777 提供的两份游戏内赛道宽度标定见 [标定数据说明](../calibrations/README.md)。发行附件随附的独立图包与布局素材遵循各自来源的使用条款，项目原创源码采用 MIT。

## 2.9.1 新增材质和方向盘

应用内的 finish-carbon.png、finish-ceramic.png、finish-smoke.png 和 wheel-gt.png、wheel-formula.png、wheel-rally.png 为本次更新生成的位图。生成的方向盘保留透明通道，没有使用汽车厂商产品照片。碳纤维参考 [Fibre Glast 3K 2×2 斜纹资料](https://cdn.fibreglast.com/downloads/00101-C.pdf) 和 [Easy Composites 2×2 织物](https://www.easycomposites.us/200g-22-twill-3k-carbon-fiber-cloth) 的织法及明暗关系。参考网站的图像未打包进应用。
