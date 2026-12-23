# MY VPN — 服务端部署与设备管理

本目录包含 WireGuard 初始化脚本和设备命令行管理工具，供本人、家人及明确受邀朋友私密使用。

## 当前端到端流程

1. 在 Android App 中生成本机设备密钥。私钥只保存在手机本地，并由 Android Keystore 加密保护。
2. 在 App 中复制设备公钥（公钥可以交给服务器管理员；不要复制或发送私钥）。
3. 管理员在已部署的 Ubuntu VPS 上运行设备登记命令，将公钥加入 WireGuard。
4. 脚本输出分配给该设备的 VPN 地址和服务器公钥。
5. 在手机 App 中填写服务器 Endpoint、公钥、设备地址和 DNS，点击“在本机生成并保存 VPN 配置”。
6. 配置保存在手机本地加密存储中。服务器登记和客户端配置生成目前是两个独立步骤，尚未实现 App 自动向服务器注册。

## 1. 服务端部署前检查

- 使用全新或专门用于本项目的 Ubuntu 24.04 VPS。
- 先向服务商确认允许私人 WireGuard VPN/加密隧道用途。
- 确认 VPS 有可用公网 IPv4，并能开放 UDP 51820。
- 不要在承载重要业务的服务器上直接运行未经验证的初始化脚本。

初始化命令：

```bash
sudo apt-get update
sudo apt-get install -y curl
curl -fsSL https://raw.githubusercontent.com/tsiatsia0613-cloud/MY-VPN-Taiwan/main/server/bootstrap-wireguard.sh -o /tmp/my-vpn-bootstrap.sh
sudo bash /tmp/my-vpn-bootstrap.sh
```

在 VPS 云防火墙/安全组放行 UDP 51820。脚本不会更改 SSH 或清空现有防火墙规则。

部署完成后，在服务器执行：

```bash
sudo wg show
sudo systemctl status wg-quick@wg0 --no-pager
sudo cat /etc/wireguard/server-publickey
```

不要读取、复制或分享 `/etc/wireguard/server-privatekey`。

## 2. 添加设备（只登记手机公钥）

将管理脚本下载到 VPS：

```bash
curl -fsSL https://raw.githubusercontent.com/tsiatsia0613-cloud/MY-VPN-Taiwan/main/server/manage-device.sh -o /usr/local/sbin/my-vpn-device
sudo chmod 700 /usr/local/sbin/my-vpn-device
```

从手机 App 复制“设备公钥”，然后管理员执行：

```bash
sudo bash /usr/local/sbin/my-vpn-device add phone01 "我的安卓手机" "手机生成的公钥"
```

命令会登记公钥并分配一个 VPN 地址，例如 `10.66.0.2/32`。请将实际分配地址和服务器公钥提供给该设备的使用者。客户端私钥绝不能发送给管理员、上传服务器、提交 GitHub 或发到聊天中。

## 3. 手机端生成配置

在 App 的配置区域填写：

- **服务器 Endpoint**：VPS 公网 IPv4 或域名，加端口，例如 `203.0.113.10:51820`（示例地址不可直接使用）。
- **服务器公钥**：服务端 `server-publickey` 文件的内容。
- **客户端地址**：设备登记命令实际分配的地址，加 `/32`，例如 `10.66.0.2/32`。
- **DNS**：默认 `1.1.1.1`，可按需要修改。

然后点击“在本机生成并保存 VPN 配置”。App 使用本机私钥组装配置并加密保存。不要把配置中的私钥导出或发给任何人。

当前客户端配置将 IPv4 和 IPv6 默认路由都指向隧道（`0.0.0.0/0, ::/0`）。但现有服务端初始化脚本只配置 IPv4 转发和 NAT，尚未提供 IPv6 出口。因此，在服务端 IPv6 支持完成前，IPv6 流量可能无法正常访问；必须实测确认不会绕过隧道，不能宣称已通过防泄漏测试。

## 4. 查看和撤销设备

```bash
sudo bash /usr/local/sbin/my-vpn-device list
sudo bash /usr/local/sbin/my-vpn-device revoke phone01
```

撤销会从运行中的 WireGuard 接口移除设备公钥，并从服务端配置和登记表删除记录。撤销后，该设备不能再通过此服务器建立隧道。

## 当前限制与安全说明

- 服务器尚未购买或部署；初始化脚本和设备管理脚本尚未在真实 VPS 上验证。
- App 已支持本机生成密钥和本机组装/加密保存配置，但尚未实现安全 API 自动登记。
- 当前管理方式是服务器命令行，不是网页管理后台。
- 服务端目前只配置 IPv4 转发/NAT；IPv6 出口、DNS 泄漏、断线保护、网络切换和 Android Always-on VPN/Kill Switch 均需后续实测。
- 不要把服务器私钥、客户端私钥、密码、访问令牌或验证码发到聊天或提交 GitHub。
- 正式使用前建议将 GitHub 仓库设为私有，并仅向受邀用户分发 APK。
