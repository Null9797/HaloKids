# 发布 HaloKids

应用访问 [HaloKids 的 Releases](https://github.com/Null9797/HaloKids/releases)，显示最新稳定版。家长可手动检查，儿童首页也会按日检查。

1. 在 `app/build.gradle` 中提高 `versionCode` 和 `versionName`，沿用应用 ID `studio.halohome.halokids`。
2. 使用 JDK 17、Android SDK Platform 36 及 Build Tools 36.0.0 构建和签名。

   ```sh
   ./check :app:assembleRelease
   ./tools/sign-release.sh
   ```

   签名脚本默认读取 Mac 的 `~/Library/Application Support/HaloKids/Signing`。在别的设备上用 `HALOKIDS_SIGNING_DIR` 指向包含 `halokids-release.p12` 和 `keystore.pass` 的私有目录。请把这两个文件备份到只有维护者可以访问的位置。脚本会核对首个正式版的证书指纹。

3. 提交并推送源码。在 GitHub 创建指向此提交的稳定 Release，使用 `v主.次.修订` 标签。上传 `build/local-release/HaloKids-主.次.修订.apk` 和 `SHA256SUMS.txt`。
4. 发布后核对附件的 SHA-256。在安装上一正式版的设备内检查更新，确认下载校验和 Android 安装正常。

应用核对下载长度、GitHub 提供的 SHA-256、应用 ID、版本和签名。[GitHub 附件说明](https://docs.github.com/en/rest/releases/assets#get-a-release-asset) · [Android 签名说明](https://developer.android.com/studio/publish/app-signing)
