# 浮窗工坊（FloatCraft）

一个 Android APK 静态注入器：选择一个 APK，注入悬浮窗与一组进程内工具，重签名后输出可安装包。

> ⚠️ 仅用于你拥有或已获授权修改的应用。请勿用于未授权的第三方应用。

## 功能

- 注入悬浮球，点击弹出工具列表：内存工具 / 图片查看器 / 文件 / 网络监听
- 内存工具：搜索（BYTE/DWORD/QWORD/FLOAT/DOUBLE）、再次搜索、变化/区间筛选、改值、冻结、收藏
- 图片查看器：扫描进程内存里的 PNG/JPEG/WebP + 当前界面 ImageView，支持保存
- 文件：打开的文件（/proc/self/fd）、内存映射、应用目录，支持预览/导出
- 网络监听：可选，dex patch 钩住 `OkHttpClient.Builder#build()`，用动态代理装 Interceptor
- MCP Server：注入后的 App 内置 `0.0.0.0:8899/mcp`（JSON-RPC 2.0），27 个工具
- 外观：球大小/透明度/位置记忆、图标选择、背景图、亮/暗主题、菜单排序、动画
- 输出：MediaStore 存到 `Download/BOInject/`（Android 10+ 免权限）

## 目录

```
app/          注入器 App（Compose + Java core）
payload/      注入到目标 App 的代码（悬浮窗和工具）
core/         早期核心代码副本（参考）
testapp/      竖屏测试宿主
testapp_land/ 横屏测试宿主
testlab/      专用测试靶场（含 OkHttp，可测网络监听）
tools/        图标生成脚本
config/       注入配置 JSON
poc/          本地 JVM 验证脚本
libs/         第三方 jar（APKEditor、apksig）
```

## 构建

环境：本仓库在手机 proot Ubuntu（aarch64）上开发，见 `/root/workspace/DEVELOPMENT.md`。

1. payload：
   ```bash
   cd payload
   javac -source 8 -target 8 -bootclasspath <android.jar> -d out src/com/inject/*.java
   d8 --min-api 21 --lib <android.jar> --output out $(find out -name '*.class')
   cp out/classes.dex ../app/src/main/assets/payload.dex
   ```
2. native 库：`payload/jni/mem.c`（arm64）、`mem32.c`（armv7 freestanding）
3. 注入器 App：
   ```bash
   gradle9 assembleRelease
   ```
   正式签名需要你自己放 `app/release.jks`，并修改 `app/build.gradle` 里的 signingConfigs。
4. 测试靶场：`cd testlab && ./build.sh`

## MCP

注入后的 App 在前台时监听 `http://<手机IP>:8899/mcp`，无 token（同网段可直连，仅用于授权调试）。

```bash
curl -X POST http://<手机IP>:8899/mcp -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"ping","arguments":{}}}'
```

`tools/list` 返回 27 个工具：ping、app_info、memory_search/read/write、freeze_*、net_requests、
list_images/image_debug/image_bytes、list_files/read_file、overlay_show/hide、http_request、
ui_tree、clipboard_get/set、app_state、prefs_list/get、shell、string_search、crash_log、net_clear。

## 限制

- 不支持 `.apks` / `.xapk` 拆分包
- 加固/完整性校验的包可能闪退；本工具不提供绕过运行时保护的功能
- 服务端权益/服务端校验无法本地修改
- MCP Server 随宿主进程存活，进程被杀后需重新打开 App
