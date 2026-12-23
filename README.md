# MY VPN

面向本人、家人和明确受邀朋友使用的 Android VPN 项目。

## 当前进度

- Android Kotlin 客户端已集成 WireGuard 隧道库。
- 已实现 WireGuard 配置文件导入、Android VPN 授权流程，以及连接/断开控制界面。
- GitHub Actions 已成功编译并上传 debug APK；这只证明代码可编译，尚不代表真实服务器连接已验证。
- 已新增 Ubuntu WireGuard 服务端初始化脚本：`server/bootstrap-wireguard.sh`。
- 已新增服务端设备命令行管理工具：`server/manage-device.sh`，支持单设备添加、查看和撤销；可选生成二维码。
- 尚未开通或部署 VPS；设备管理脚本尚未在真实 VPS 上执行验证。
- 网页管理后台、Android App 自动注册、完整 DNS/IPv6 防泄漏测试仍未完成。

## 技术路线

- Android：Kotlin
- VPN 协议：WireGuard
- 服务器目标：台湾地区，优先台北；部署前核实服务商条款及实际出口地。
- 内网规划：10.66.0.0/24，服务器 10.66.0.1，客户端从 10.66.0.2 分配。
- UDP 51820
- CI：GitHub Actions，JDK 17、Gradle 8.13、Android Gradle Plugin 8.11.1。

## 服务端与设备管理

查看 [server/README.md](server/README.md) 了解 Ubuntu 24.04 部署、添加设备、查看设备和撤销设备的步骤。设备配置含客户端私钥，必须保存在受保护的设备/服务器中，不得上传 GitHub 或公开分享。

## 安全要求

- 不把服务器私钥、客户端私钥、访问令牌或签名密钥提交到仓库。
- 每台设备使用独立密钥，支持单独撤销。
- 服务端脚本不会清空现有防火墙或更改 SSH；仍需在 VPS 云防火墙放行 UDP 51820。
- 当前客户端配置示例仅处理 IPv4；未完成 DNS、IPv6、断线保护与网络切换测试前，不宣称具备防泄漏能力。
- 本项目只面向本人、家人及受邀朋友的私密使用，不配置成公开代理。
- 正式使用前建议将仓库设为私有。

## 构建

在 GitHub 的 Actions 页面打开成功的 Android APK Build 工作流，从 Artifacts 下载 debug APK。首次安装和真实 VPN 连接仍需在 Android 设备及实际服务器上测试。
