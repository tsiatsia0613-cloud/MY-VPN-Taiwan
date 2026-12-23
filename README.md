# MY VPN Taiwan

面向本人、家人和受邀朋友的台湾节点 Android VPN 项目。

## 当前阶段

- Android Kotlin 工程骨架已建立。
- GitHub Actions 已配置 debug APK 自动构建。
- 当前界面仅为初始化占位页，**尚未实现 WireGuard 隧道、服务器端 API 或管理后台**。
- 尚未购买或部署台湾服务器，尚无可用 APK。

## 技术路线

- Android：Kotlin
- VPN 协议：WireGuard（后续集成）
- 初期服务器：台湾地区，优先台北；部署前先核实服务商允许 VPN/WireGuard。
- 内网规划：10.66.0.0/24，服务器 10.66.0.1，客户端从 10.66.0.2 分配。
- UDP 51820
- CI：GitHub Actions，JDK 17、Gradle 8.13、Android Gradle Plugin 8.11.1。

## 安全要求

- 不把服务器私钥、客户端私钥、访问令牌或签名密钥提交到仓库。
- 每台设备独立密钥，可单独撤销。
- 未完成 DNS、IPv6、断线保护与网络切换测试前，不宣称具备防泄漏能力。
- 正式开发时将仓库设为私有。

## 构建

在 GitHub 的 Actions 页面运行 Android APK Build，成功后从工作流 Artifacts 下载 debug APK。首次构建结果需要实际检查，不能把构建配置视为已验证。