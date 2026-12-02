# HaloKids

HaloKids 是为 Android 平板设计的儿童桌面。孩子从应用小屋选择应用，家长设置可见应用、使用时长、休息和答题加时。

[下载正式版](https://github.com/Null9797/HaloKids/releases/latest) · [观看 MuMu 演示](https://github.com/Null9797/HaloKids/releases/download/v0.11.6/HaloKids-0.11.6-MuMu-demo.mp4) · [提交反馈](https://github.com/Null9797/HaloKids/issues/new/choose)

![MuMu 模拟器中的 HaloKids 横屏首页](docs/screenshots/home-landscape.webp)

## 给孩子和家长

- **儿童桌面**支持横屏和竖屏。孩子在「学习」「故事」「玩一会儿」分组中看到家长选择的应用。
- **使用时间**支持单次时长、每日上限、可用时段和休息间隔。打开应用开始计时，回首页暂停。家长验证密码后可临时加时。
- **休息与答题**支持到点提醒。家长可按年龄、难度和科目设置题目。低龄选项支持离线朗读。符合规则时，答题可获得加时。
- **家长设置**使用六位密码。平板系统支持时，可以设为默认桌面。跨应用休息提示和自动返回依赖系统授权，表现随 Android 版本和固件而变。

## 安装

1. 在 [Releases](https://github.com/Null9797/HaloKids/releases/latest) 下载 `HaloKids-版本号.apk`。支持 Android 8 及以上，优先为平板设计。
2. 首次打开时按引导设置家长密码，再选应用和使用规则。系统权限可按需开启。
3. 在「家长设置 → 反馈与更新」检查版本。检测到新版后可直接下载，由 Android 确认安装。

自 0.11.6 起，GitHub 正式包使用 HaloKids 专用发布签名。安装过旧 Debug 测试包的设备需卸载旧包后再装正式版，卸载会清掉本机设置。以后的 GitHub 正式包沿用同一签名，可覆盖更新。

## 实际界面

以下画面来自 MuMu 模拟器，已去掉底部系统导航栏。休息和答题画面来自家长设置的预览。

| 竖屏首页 | 家长空间 |
| --- | --- |
| ![竖屏首页](docs/screenshots/home-portrait.webp) | ![家长设置概览](docs/screenshots/guardian.webp) |

| 休息预览 | 答题预览 |
| --- | --- |
| ![休息页和答题入口](docs/screenshots/rest.webp) | ![答题页](docs/screenshots/quiz.webp) |

## 反馈与数据

在「家长设置 → 反馈与更新」点「复制诊断信息」，再点「前往 GitHub 反馈」。诊断只包含版本、设备型号及权限状态，提交 Issue 前可自行查看和编辑。家长密码、规则、应用分组和答题状态保存在平板。检查更新访问本仓库的公开 Releases。

![反馈与更新读取正式发布](docs/screenshots/feedback.webp)

## 构建与许可

使用 JDK 17、Android SDK Platform 36 和项目附带的 Gradle Wrapper。

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

反馈和更新指向 `Null9797/HaloKids`。维护正式版本请参阅 [发布流程](RELEASING.md)。

代码采用 [Apache-2.0](LICENSE)。字体、声音等详见 [素材与许可说明](ASSETS.md)。
