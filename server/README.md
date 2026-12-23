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

## 2. 安全原则：私钥只在客户端生成

每台手机必须在本机生成自己的 WireGuard 私钥/公钥对。**客户端私钥绝不能发送给管理员、上传到服务器、提交 GitHub 或发到聊天中。** 管理员只接收客户端公钥。

当前 Android App 已支持导入配置并使用 Android Keystore 加密保存，但“手机本地生成密钥并自动注册”尚未实现。因此在该功能完成前，不要用旧版服务端脚本生成客户端配置，也不要把私钥交给任何人。

## 3. 添加设备（仅接受公钥）

将管理脚本下载到 VPS：

```bash
curl -fsSL https://raw.githubusercontent.com/tsiatsia0613-cloud/MY-VPN-Taiwan/main/server/manage-device.sh -o /usr/local/sbin/my-vpn-device
sudo chmod 700 /usr/local/sbin/my-vpn-device
```

设备端生成密钥后，管理员使用客户端公钥登记：

```bash
sudo bash /usr/local/sbin/my-vpn-device add phone01 "我的安卓手机" "客户端公钥"
```

脚本只把公钥加入 WireGuard，并分配唯一 VPN 地址；不会生成、读取或保存客户端私钥。登记后，客户端还需要在本机组装配置，字段包括：
- `[Interface]`: 本机私钥、脚本分配的 `Address`、DNS
- `[Peer]`: 服务端公钥、服务器公网地址与 UDP 端口、`AllowedIPs = 0.0.0.0/0`、`PersistentKeepalive = 25`

## 4. 查看与撤销设备

```bash
sudo bash /usr/local/sbin/my-vpn-device list
sudo bash /usr/local/sbin/my-vpn-device revoke phone01
```

撤销会从运行中的 WireGuard 接口移除对应公钥，并从服务端配置及登记表删除记录。已复制出去的旧配置仍应视为敏感信息；撤销后不能再通过该服务器建立隧道。

## 重要限制

- 当前脚本是服务器端命令行工具，不是网页后台，也尚未与 Android App 自动配对。
- 手机端本地密钥生成、配置组装及安全公钥注册流程仍在开发中；在该流程完成前，本说明不代表端到端自动开通已可用。
- 当前示例客户端路由仅覆盖 IPv4（`0.0.0.0/0`），不包含 IPv6 默认路由。部署前必须另行完成 IPv6 防泄漏策略与测试；不能宣称已具备完整防泄漏保护。
- DNS 示例为 1.1.1.1，可通过 `WG_DNS` 覆盖。
- 脚本尚未在真实 VPS 上执行验证。先在新建测试服务器验证，不要直接在承载重要业务的服务器上运行。
- 仅限私密邀请制使用，不配置为公开代理。
