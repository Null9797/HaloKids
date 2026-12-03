<div align="center">
  <img src="docs/logo.png" alt="HaloKids 的金色星星图标" width="120" height="120">
  <h1>HaloKids</h1>
  <p><strong>为孩子设计的 Android 平板桌面</strong></p>
  <p>孩子从应用小屋选应用，家长设定使用时长、休息和答题加时。</p>
  <p><a href="https://null9797.github.io/HaloKids/"><strong>官方网站</strong></a> · <a href="https://github.com/Null9797/HaloKids/releases/latest"><strong>下载正式版</strong></a> · <a href="#夸克网盘下载"><strong>网盘下载</strong></a> · <a href="INSTALL.md"><strong>安装与使用教程</strong></a> · <a href="https://github.com/Null9797/HaloKids/tree/v1.1.0"><strong>查看 1.1 源码</strong></a> · <a href="https://github.com/Null9797/HaloKids/issues/new/choose">反馈问题</a></p>
</div>

[![HaloKids 横屏首页，左侧显示时间余额，右侧为应用小屋](docs/screenshots/home-landscape.webp)](docs/screenshots/home-landscape.webp)

## 下载与安装

HaloKids 支持 **Android 8.0 及以上**，为平板的横屏和竖屏使用设计。打开最新 Release，在 **Assets（附件）**中选择 `HaloKids-版本号.apk`。

| 你要做什么 | 从这里开始 |
| --- | --- |
| 首次安装和设置 | [下载正式 APK](https://github.com/Null9797/HaloKids/releases/latest) · [夸克网盘](#夸克网盘下载) · [按教程设置](INSTALL.md) |
| 检查已有正式版的更新 | 在「家长设置 → 反馈与更新」点「检查更新」 |
| 从早期 Debug 测试包迁移 | [了解签名差异和本地设置](INSTALL.md#从测试版换到正式版) |

### 夸克网盘下载

[打开夸克网盘分享](https://pan.quark.cn/s/249a4b43041d) · [到官网一键复制分享内容](https://null9797.github.io/HaloKids/#quark-download)

打开分享页，或复制下方整段内容后打开夸克网盘 App。下载 APK 后可按[安装与使用教程](INSTALL.md)操作。 网盘文件版本以分享页为准，下载 1.1 正式版可使用 [GitHub Releases](https://github.com/Null9797/HaloKids/releases/tag/v1.1.0)。

```text
我用夸克网盘给你分享了「HaloKids...平板桌面」，点击链接或复制整段内容，打开「夸克网盘APP」即可获取。
亝低诶低诶并词哈由和无忛
/~5a743chUTX~:/
链接：https://pan.quark.cn/s/249a4b43041d
```

## 日常体验

- **应用小屋**按学习、故事和玩一会儿分组，只显示家长选择的应用。
- **时间卡**显示本段和今日余额。从小屋打开应用开始计时，回到 HaloKids 首页暂停。
- **休息与答题**可按年龄和难度设置。低龄题目支持离线朗读，达标后可在家长设定的规则内加时。
- **家长空间**使用六位数字密码，支持可用时段、临时加时、语音提醒及一次性恢复码。默认桌面和跨应用提示取决于设备系统与授权。

## 平板界面预览

| 家长空间 | 休息页 | 答题 |
| :---: | :---: | :---: |
| [![家长空间概览](docs/screenshots/guardian.webp)](docs/screenshots/guardian.webp) | [![休息页和答题入口](docs/screenshots/rest.webp)](docs/screenshots/rest.webp) | [![答题界面](docs/screenshots/quiz.webp)](docs/screenshots/quiz.webp) |

[竖屏首页](docs/screenshots/home-portrait.webp) · [反馈与更新](docs/screenshots/feedback.webp)

画面来自 MuMu 平板模拟器，底部系统导航栏已移出画面。休息和答题截图来自家长设置的预览。

## 安装帮助与反馈

[完整使用教程](INSTALL.md) · [常见问题](INSTALL.md#常见问题) · [最新发布与更新说明](https://github.com/Null9797/HaloKids/releases/latest)

遇到问题时，可在「家长设置 → 反馈与更新」复制诊断，再按 Issue 模板说明复现步骤。密码、家庭规则、应用分组和答题状态保存在平板，应用内更新读取本仓库的公开 Releases。[查看已有 Issues](https://github.com/Null9797/HaloKids/issues) · [提交反馈](https://github.com/Null9797/HaloKids/issues/new/choose)

## 源码与构建

[浏览 1.1 源码](https://github.com/Null9797/HaloKids/tree/v1.1.0) · [下载 1.1 完整源码 ZIP](https://github.com/Null9797/HaloKids/releases/download/v1.1.0/HaloKids-1.1.0-source.zip)

源码包含 Android 应用、界面与配音资源、单元测试和 Gradle 构建文件。

使用 JDK 17、Android SDK Platform 36 和仓库自带的 Gradle Wrapper。

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

[贡献说明](CONTRIBUTING.md) · [行为准则](CODE_OF_CONDUCT.md) · [发布流程](RELEASING.md) · [Apache-2.0 许可](LICENSE) · [素材与许可说明](ASSETS.md)
