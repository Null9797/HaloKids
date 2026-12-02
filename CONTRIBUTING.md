# 参与贡献

感谢你对 HaloKids 的关注。HaloKids 是为儿童设计的安卓平板桌面，提交任何内容前请先注意隐私与安全要求。 

## 反馈问题 

- 请通过 Issue 模板提交，不要留空白 Issue。 

- 在「家长设置 → 反馈与更新」中复制诊断信息并粘贴到 Issue 中，提交前请检查内容。 

- 不要在 Issue、截图或录屏中包含家长密码、儿童姓名、照片或其他个人资料。 

- 兼容性问题请写明平板品牌型号、Android 版本和 HaloKids 版本号。 

## 提交代码 

1. Fork 本仓库，从 main 分支新建分支。 

2. 构建环境：JDK 17、Android SDK Platform 36，使用项目附带的 Gradle Wrapper。 

3. 提交前请运行并确保通过： 

    ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug  

4. Pull Request 中请说明改动内容、原因和测试情况；涉及界面改动请附截图。 

5. 不要提交密钥、签名文件和构建产物。 

## 行为准则 

参与本项目即表示同意遵守 [行为准则](CODE_OF_CONDUCT.md)。 
