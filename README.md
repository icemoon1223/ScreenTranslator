# 屏译 (ScreenTranslator)

跨应用全局屏幕实时翻译工具（Android Kotlin + Jetpack Compose + Material 3），支持 Android 10 (API 29) 及以上版本。

## 核心功能

- **全局悬浮球**：基于 `SYSTEM_ALERT_WINDOW`，可自由拖动、自动贴边吸附；单击全屏翻译，长按展开快捷菜单（切换离线/AI 引擎、切换提取模式、返回主界面、关闭悬浮球）。
- **双轨文字提取**：
  - 优先：`AccessibilityService` 读取前台 App 原生可见文本节点及屏幕坐标（`Rect`），速度快、省电。
  - 兜底：`MediaProjection` 截屏 + Google ML Kit Text Recognition v2（支持中、英、日、韩离线识别）。
- **双模式翻译引擎 + 内存缓存**：
  - 离线快译：Google ML Kit Translation，支持首页提前下载/删除语言包，断网可用。
  - AI 精翻：直连 Gemini REST API（支持自定义 API Key 与模型切换，Key 经 Android Keystore AES-256-GCM 加密后保存至 DataStore）。
  - 内存 LRU 缓存：避免重复翻译相同文本。
- **原位译文覆盖层**：在原文坐标位置覆盖半透明圆角卡片，点击空白或按返回键立即关闭，长按任意译文卡片即可复制。

## 使用 GitHub Actions 云端打包下载 APK

1. 在 GitHub 上新建一个仓库（Public 或 Private 均可）。
2. 将本项目根目录下的所有文件（包括隐藏目录 `.github/workflows/build-apk.yml`）上传/推送到仓库的 `main` 分支：
   ```bash
   git init
   git add .
   git commit -m "feat: initial ScreenTranslator project"
   git branch -M main
   git remote add origin https://github.com/你的用户名/你的仓库名.git
   git push -u origin main
   ```
3. 打开 GitHub 仓库页面，点击顶部 **Actions** 标签。
4. 等待 **Build Android Debug APK** 工作流运行完成（变绿 ✓）；也可以手动点击左侧该工作流 → 右侧 **Run workflow** 触发。
5. 点击进入已完成的运行记录，滚动到页面底部 **Artifacts** 区域，点击 **ScreenTranslator-debug-apk** 下载压缩包。
6. 解压后得到 `app-debug.apk`，发送到手机即可直接安装（Debug 版无需签名证书）。
