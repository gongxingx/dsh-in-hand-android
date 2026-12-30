# 掌上 DSH · Android 客户端

**掌上 DSH**（dsh-in-hand）的 Android 原生客户端。把 DSH（DeepSeek Harness）的“掌上 DSH”网页包进一个原生 App：
在手机或平板上随时查看电脑上 DSH 的任务进度、切换会话、发消息、上传截图/文件——**在同一个局域网内直连，或者通过 WireGuard 隧道远程使用**。

仓库只放客户端本体（源码 + 最新 APK），配套插件与中继见下方“依赖”。

## 为什么要做这个 App（解决的痛点）

掌上 DSH 本身是一个网页（PWA），手机浏览器也能打开；但实际在手机上用下来有两大痛点：

1. **网页 UI 在手机上不友好** —— 掌上 DSH 的网页是按桌面/平板优先设计的，手机小屏上字小、信息挤；浏览器自己的地址栏、工具栏、手势条又占地方，像是"在电脑页面里硬塞进手机"。
2. **切换会话很麻烦** —— 会话列表藏在页面内部，找会话、点开、再切回的过程路径长；在浏览器里来回点更不顺手。

**所以我们做了这个 Android 原生外壳**：把掌上 DSH 的网页装进全屏 WebView（去掉浏览器 UI），再用原生组件补上短板：

- 悬浮球 + 毛玻璃侧边栏 → 一键列出最近会话、点一下就切换，**不用再进网页里翻**
- 原生扫码配对、相机/相册（含截图）/文件上传、相册权限申请
- 局域网直连 / WireGuard 隧道远程，两种线路随时切换
- 平板适配（平板上也在用）

## 功能

- 内嵌掌上 DSH 页面（WebView），实时显示 DSH 的任务/会话
- **毛玻璃侧边栏**：最近会话列表一键切换、刷新、切换线路、退出配对；显示凭证有效期
- **可拖动玻璃悬浮球**：半透明、位置记忆、点击打开侧边栏
- **配对**：应用内相机扫码（自动识别即配对）或 6 位配对码手动配对
- **附件**：拍照 / 相册（含系统截图）/ 导入文件，支持多选上传
- 相册权限申请、平板尺寸适配
- 凭证 180 天有效期，每次使用自动滑动续期
- 会话列表**分页加载**：打开抽屉先加载 6 个会话，底部点「加载更多」再取下一批（更快、不卡）

## 截图

| 配对页 | 主界面（悬浮球） | 毛玻璃侧边栏 |
|---|---|---|
| ![配对页](screenshots/pairing.png) | ![主界面](screenshots/home.png) | ![抽屉](screenshots/drawer.png) |

> 截图为实机运行效果；其中的个人内容已做打码处理（任务名/会话标题已模糊、地址为示例地址）。

## 使用场景

1. **在家（同一局域网直连）**：手机/平板和电脑连同一个 Wi-Fi，直接填电脑的局域网地址（如 `http://<电脑局域网IP>:3099`）
2. **外出（WireGuard 隧道）**：手机/平板连上家里的 WireGuard 隧道，填隧道内的地址（如 `http://<隧道IP>:3099`）即可远程访问

两种方式都在配对页切换（侧边栏 → “切换线路”）。

## 依赖 / 前置条件

App 是“外壳”，实际能力来自下面这条链路：

```
手机 App ──(局域网直连 或 WireGuard 隧道)──▶ dsh-in-hand-relay 中继 ──▶ DSH Web (dsh-in-hand 插件)
```

1. **DSH**（DeepSeek Harness）在电脑上运行，并开启 Web 服务
2. **dsh-in-hand 插件**（“掌上 DSH”数据/页面，提供 `/taskwatch/*` 接口）  
   https://github.com/dingchenhui0618-arch/dsh-in-hand
3. **dsh-in-hand-relay 中继**（按白名单转发任务/对话/控制面，带令牌鉴权，默认端口 `3099`）  
   https://github.com/dingchenhui0618-arch/dsh-in-hand-relay
4. **网络**：手机与电脑在同一局域网，或接入同一 WireGuard 组网（远程场景）
5. **Android 7.0+**（minSdk 24），需要相机（扫码/拍照）、相册与网络权限

## 使用步骤

1. 在电脑上启动 DSH web + dsh-in-hand 插件 + 中继，并打开中继的配对页（本机 `http://127.0.0.1:3099/taskwatch/pair`）
2. 确认网络：同一局域网（直连）或 WireGuard 隧道已连上（远程）
3. 安装并打开 App → 配对页：
   - **扫码**：点「扫描电脑上的配对二维码」，对准电脑上的二维码，识别到即自动配对（二维码一次性、60 秒有效）
   - **手动**：填服务器地址（局域网/隧道地址，端口 `3099`）+ 6 位配对码（2 分钟有效）
4. 配对成功后进入掌上 DSH 页面；点🫧悬浮球 → 侧边栏可切换会话 / 刷新 / 切换线路 / 退出配对 / 看凭证还剩多少天
5. 页面底部可发消息、📷 拍照、🖼 选择图片（含手机截图）、📎 导入文件

## 构建

- JDK 11+、Android SDK（platform-34、build-tools 34.0.0）
- zxing-core 3.5.3（已附在 `libs/`）
- 无 Gradle：手工 aapt2 → javac → d8 → zipalign → apksigner

```bash
aapt2 compile --dir res -o res.zip
aapt2 link -o res.apk -I android.jar --manifest AndroidManifest.xml --java gen res.zip
javac -source 11 -target 11 -classpath android.jar:libs/zxing-core.jar \
      -d classes gen/com/gong/dshviewer/R.java src/com/gong/dshviewer/*.java
d8 --lib android.jar --release --min-api 24 --output . \
      $(find classes -name '*.class') libs/zxing-core.jar
aapt add res.apk classes.dex
zipalign -f 4 res.apk aligned.apk
apksigner sign --ks <你的签名密钥> --out dsh.apk aligned.apk
```

> 源码里的默认中继地址为示例地址（`192.168.1.2` / `10.8.0.2`），实际使用请在配对页填写你自己的地址。

## 最新安装包

仓库根目录：`dsh-in-hand-android-v0.2.apk`

## 致谢

- [dsh-in-hand](https://github.com/dingchenhui0618-arch/dsh-in-hand) / [dsh-in-hand-relay](https://github.com/dingchenhui0618-arch/dsh-in-hand-relay)（掌上 DSH 上游）
- ZXing core（Apache-2.0，扫码识别）
