# MY VPN — 台湾节点自建服务端

本目录提供 Ubuntu VPS 的 WireGuard 初始化脚本。当前脚本只负责安装并启动服务端基础隧道，不会自动创建客户端、邀请用户或管理设备。

## 适用范围

- Ubuntu 24.04 LTS（其他 Ubuntu 版本可能可用，但尚未验证）
- WireGuard UDP 默认端口：51820
- 默认 VPN 网段：10.66.0.0/24
- 默认服务器地址：10.66.0.1/24
- 默认公网网卡由系统 IPv4 默认路由自动识别

## 安全说明

- 仅用于本人及明确受邀的家人、朋友设备，不得配置成公开代理或向陌生人开放。
- 脚本不会把服务器私钥写入仓库；私钥只保存在服务器 `/etc/wireguard/server-privatekey` 和 WireGuard 服务配置中。
- 不要把服务器私钥、客户端私钥、SSH 密码或验证码发给任何人，也不要提交到 GitHub。
- 脚本不会清空现有防火墙规则，不会更改 SSH；若 UFW 已启用，只添加 WireGuard UDP 允许规则。
- 还必须在 VPS 控制台的云防火墙/安全组放行 UDP 51820。
- 脚本不会自动配置 IPv6 VPN；客户端端到端配置完成前，不应把它当作已具备 IPv6 防泄漏保护的成品。
- 尚未经过真实 VPS 部署和外网连接测试。

## 部署步骤

先在 LightNode 或其他确认允许私人 WireGuard 使用的 VPS 上安装 Ubuntu 24.04。确认实例已开通并可通过 SSH 登录后，再由管理员在服务器终端执行：

```bash
sudo apt-get update
sudo apt-get install -y curl
curl -fsSL https://raw.githubusercontent.com/tsiatsia0613-cloud/MY-VPN-Taiwan/main/server/bootstrap-wireguard.sh -o /tmp/my-vpn-bootstrap.sh
sudo bash /tmp/my-vpn-bootstrap.sh
```

脚本执行后检查：

```bash
sudo wg show
sudo systemctl status wg-quick@wg0 --no-pager
sudo cat /etc/wireguard/server-publickey
```

服务器公钥可以用于后续生成客户端配置；服务器私钥绝不能公开。

## 可选参数

运行脚本前可设置环境变量，例如：

```bash
sudo WG_PORT=51820 WG_INTERFACE=wg0 bash /tmp/my-vpn-bootstrap.sh
```

若修改默认 VPN 网段，必须同步修改后续客户端地址和路由配置。

## 当前尚未实现

- 客户端密钥生成与安全分发
- 邀请码 / 二维码
- 添加、停用和撤销设备的管理后台
- DNS、IPv6、Kill Switch 的完整配置与实测
- Android App 与服务器的自动注册流程
