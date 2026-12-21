# 听澜 (Auralis)

基于开源本地音乐播放器 [Gramophone](https://github.com/FoedusProgramme/Gramophone) 深度定制的安卓音乐播放器，无缝整合自建 **[go-music-dl](https://github.com/guohuiyuan/go-music-dl)** 服务。

## 核心特性

* **极简优雅界面**：Material 3 动态取色，首页默认精简为 **「歌曲 | 推荐歌单 | 下载 | 播放列表」** 4 个核心标签页。
* **本地搜索自动兜底 `music-dl`**：搜索优先秒出本地曲库，本地无结果时自动请求服务端 `music-dl`（支持按音源芯片一键筛选）。
* **1 秒极速自动换源**：遇到 VIP / 版权受限 / HTTP 404 时 0ms 快速失败并自动调用 `/switch_source` 换源续播，支持在线逐行滚动歌词。
* **灵活鉴权**：自动兼容单密码反代网关（如 `/__login`）与 `go-music-dl` 原生账号密码登录，全链路自动透传 Cookie（搜索、歌单、流播放、下载、封面图）。
* **收藏与歌单生态**：
  * 首页「推荐歌单」支持每日推荐、服务端歌单、已登录平台账号歌单；
  * 顶部云端中心支持本机收藏、服务端歌单 CRUD、全网搜歌单、粘贴网易云/QQ/B站链接解析。
* **下载品质选择 + 双保险歌词**：
  * 支持按音源动态选择下载品质（自动最高 / 母带 / Hi-Res / 无损 FLAC / 320k / 128k）；
  * 首页「下载」Tab 实时显示字节级进度条、已下载文件列表与「补全歌词」一键批量补齐 `.lrc`；
  * 下载至 `/sdcard/Music/music-dl/`，同时具备 **音频内嵌标签 + 同目录同名 `.lrc` 文件 + 本地离线歌词缓存**。

## 快速使用

1. 前往 [Releases](../../releases) 下载最新 `Tinglan-Auralis-*-release.apk`（约 14 MB）安装；
2. 打开右上角菜单 → **设置 → Music-DL 服务**；
3. 填入你的 `music-dl` 服务器地址（如 `https://your-domain.com/music`）及登录密码，点击 **保存并测试连接** 即可使用。

## 开源协议

本项目基于 [Gramophone](https://github.com/FoedusProgramme/Gramophone) 二次开发，遵循 **GNU General Public License v3.0 (GPL-3.0)** 协议开源。
