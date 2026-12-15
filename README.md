# Try on the clothes

Android 10+ 离线试衣原型，Java + Android View。通过系统文件选择器导入正面照和透明 PNG 上衣，单指移动、双指缩放，点居中复位恢复位置。合成 JPEG 保存在 Pictures/TryOn，最长边 2048 像素。无需联网权限。衣服背景会保留，无法模拟衣料垂坠或判断真实尺码。退出后不保存草稿。

## 构建与测试

JDK 17、Gradle 8.9、Android SDK 35。未附 Gradle Wrapper，使用本机 Gradle 执行 gradle :app:assembleDebug :app:lintDebug。GitHub Actions 在推送时执行相同命令，成功后从 Android Debug 的 Artifacts 下载测试包。不同构建的临时签名可能不同。

## 开发计划

1. 0.1 验收。在 Android 10 和 17 测试取消选图、横竖屏、双指切换单指、复位及重复保存。核对相册图片和预览位置一致，原图不变。
2. 0.2 衣橱。加入衣服裁剪、旋转、背景去除和本地草稿，验证重启恢复与删除。
3. 0.3 自动对齐。先支持正面上衣，按肩部关键点定位，识别失败保留手动调整。
4. 1.0 发布。评估端侧 AI 试穿的速度和内存，云端方案需先征得照片上传授权。完成兼容性测试，配置稳定签名后发布 GitHub Release。密钥不入库。
