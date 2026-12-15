# Try on the clothes Lite · 0.1.6

个人使用的 Android 10+ ARM64 离线版。应用 ID 为 io.github.baixhe.tryon.lite，与旧版的档案、衣橱和签名独立。无需联网权限，APK 已内置姿态识别、面部网格和 MI-GAN 模型。界面采用 Jetpack Compose 与 Miuix。

## 使用

- 「试衣间」可旋转或缩放数字人，选择版型和面料，点「用数字人试衣」生成正面输入，或点「选照片」用自己的正面照。
- 「衣橱」可添加和保存上衣。建议使用透明 PNG；纯色背景可点「去底」。点服装缩略图可选择真人照试穿。
- 「我的」可编辑量体、体态和面部参数。点右上角「外观」切换跟随系统、纯白或素黑。
- 「快速贴合」用于预览。调整宽长后再点一次贴合。「本地生成」使用 MI-GAN 补全衣缘，仅修改轮廓区域，不能预测尺码。保存结果使用系统文档选择器。

## 在本机构建

使用 JDK 17、Gradle 8.9、Android SDK 35。若 assets 中尚无模型，先执行 bash scripts/model.sh 下载并校验模型与许可证。再执行 gradle :app:testDebugUnitTest :app:verifyModel :app:assembleRelease :app:lintDebug。Release 产物需自行签名。源代码不包含签名私钥、用户照片或私人档案。ARM64 包不可直接在 x86_64 模拟器运行。

GitHub Actions 默认打包 ARM64 调试版，上传后用 -PtestEmulator 重新构建 x86_64 测试版。不同签名不能覆盖安装，卸载会清空本机档案。
