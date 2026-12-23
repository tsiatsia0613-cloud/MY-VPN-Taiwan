# MY VPN

面向本人、家人和明确受邀朋友使用的 Android WireGuard VPN 项目。

## 当前进度

- Android Kotlin 客户端已集成 WireGuard 隧道库，支持配置导入、连接/断开控制。
- 已支持在手机本机生成 WireGuard 设备密钥；私钥使用 Android Keystore 加密保存在本机。
- 已支持在手机本机填写服务器参数、组装 WireGuard 配置并加密保存。
- GitHub Actions 已成功构建 debug APK。最近成功构建为 Run #25；构建成功只代表 APK 编译/打包成功，不代表服务器连接已验证。
- 已提供 Ubuntu WireGuard 服务端初始化脚本和设备命令行管理脚本。
- VPS 尚未购买或部署；服务端脚本尚未在真实服务器执行验证。
- App 尚未自动向服务器登记设备；目前需要管理员在服务器命令行登记手机公钥。
- 网页管理后台、IPv6 出口、防泄漏、DNS、断线保护及 Android Always-on VPN/Kill Switch 测试尚未完成。

## 技术路线

- Android：Kotlin
- VPN 协议：WireGuard
- 服务器目标：台湾地区，优先台北；购买前核实服务商条款和实际出口地。
- VPN 内网：10.66.0.0/24，服务器 10.66.0.1，客户端从 10.66.0.2 起分配。
- UDP 51820
- CI：GitHub Actions，JDK 17、Gradle 8.13。

## 设备开通流程

1. 在 Android App 本机生成设备密钥。
2. 只把设备公钥交给服务器管理员，绝不分享私钥。
3. 管理员运行 `server/manage-device.sh add` 登记公钥并分配设备 IP。
4. 在手机 App 填写服务器 Endpoint、服务器公钥、分配的设备 IP 和 DNS。
5. App 在本机组装并加密保存 WireGuard 配置。

详细步骤见 [服务端部署与设备管理](server/README.md)。

## 安全要求

- 服务器私钥只保存在服务器；客户端私钥只在对应手机本地生成和保存。
- 不把任何私钥、密码、访问令牌或验证码提交到 GitHub。
- 每台设备使用独立密钥，可在服务器单独撤销。
- 目前服务端只配置 IPv4 转发/NAT；客户端配置将 IPv4/IPv6 默认路由指向隧道，但 IPv6 出口尚未配置和测试，可能导致 IPv6 无法访问。完成防泄漏验证前，不宣称已具备完整防泄漏保护。
- 项目仅供本人、家人和受邀朋友私密使用，不配置为公开代理。
- 正式使用前建议将仓库设为私有。

## 构建与下载

打开 GitHub Actions，进入成功的 Android APK Build 工作流，从 Artifacts 下载 `MY-VPN-Taiwan-debug` 压缩包，解压后安装 APK。
