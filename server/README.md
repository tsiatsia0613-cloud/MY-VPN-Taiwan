# MY VPN — 服务端部署与设备管理

本目录包含 WireGuard 初始化和私密设备管理脚本，面向本人及明确受邀的家人、朋友。

## 1. 初始化服务端

先准备 Ubuntu 24.04 VPS，并确认服务商允许私人 WireGuard 使用。执行：

```bash
sudo apt-get update
sudo apt-get install -y curl
curl -fsSL https://raw.githubusercontent.com/tsiatsia0613-cloud/MY-VPN-Taiwan/main/server/bootstrap-wireguard.sh -o /tmp/my-vpn-bootstrap.sh
sudo bash /tmp/my-vpn-bootstrap.sh
```

在 VPS 云防火墙/安全组放行 UDP 51820。脚本不会更改 SSH 或清空现有防火墙规则。

## 2. 添加设备

将管理脚本下载到 VPS：

```bash
curl -fsSL https://raw.githubusercontent.com/tsiatsia0613-cloud/MY-VPN-Taiwan/main/server/manage-device.sh -o /usr/local/sbin/my-vpn-device
sudo chmod 700 /usr/local/sbin/my-vpn-device
```

为每台设备分配唯一 ID，并使用服务器公网 IP 或域名：

```bash
sudo bash /usr/local/sbin/my-vpn-device add phone01 "我的安卓手机" 你的服务器公网IP:51820
```

脚本会为该设备单独生成密钥、分配 VPN 地址、将公钥加入运行中的 WireGuard，并将客户端配置保存在服务器：

`/etc/wireguard/clients/phone01.conf`

配置文件权限为 600，包含客户端私钥，属于敏感凭据。若服务器安装了 `qrencode`，添加设备时会在终端显示二维码；只能让对应设备扫描，不要截图公开或转发。

可选安装二维码工具：

```bash
sudo apt-get install -y qrencode
```

## 3. 查看设备

```bash
sudo bash /usr/local/sbin/my-vpn-device list
```

## 4. 撤销设备

设备遗失或不再授权时：

```bash
sudo bash /usr/local/sbin/my-vpn-device revoke phone01
```

该命令会从运行中的 WireGuard 移除对应公钥，并从服务端配置和设备登记表中删除该设备记录及客户端配置文件。已复制出去的配置仍应视为泄露风险；撤销后不能再通过服务器建立隧道。

## 重要限制

- 此脚本是服务器端命令行管理工具，不是网页后台，也尚未与 Android App 自动配对。
- 当前客户端配置只路由 IPv4（`0.0.0.0/0`），不包含 IPv6 默认路由。部署前必须另行完成 IPv6 防泄漏策略与测试；不能宣称已具备完整防泄漏保护。
- `AllowedIPs = 0.0.0.0/0` 会把 IPv4 流量导入 VPN；DNS 使用 1.1.1.1，可通过 `WG_DNS` 覆盖。
- 脚本尚未在真实 VPS 上执行验证。先在新建测试服务器验证，不要直接在承载重要业务的服务器上运行。
- 仅限私密邀请制使用，不配置为公开代理。
