#!/usr/bin/env bash
set -Eeuo pipefail

# MY VPN server bootstrap for Ubuntu 24.04 LTS.
# Safe defaults: does not change SSH, does not flush firewall rules,
# and does not create or publish any client/private keys.

WG_INTERFACE="${WG_INTERFACE:-wg0}"
WG_PORT="${WG_PORT:-51820}"
WG_SUBNET="${WG_SUBNET:-10.66.0.0/24}"
WG_SERVER_ADDRESS="${WG_SERVER_ADDRESS:-10.66.0.1/24}"
WG_CONFIG_DIR="/etc/wireguard"
WG_CONFIG="${WG_CONFIG_DIR}/${WG_INTERFACE}.conf"

log() { printf '[MY VPN] %s\n' "$*"; }
die() { printf '[MY VPN] ERROR: %s\n' "$*" >&2; exit 1; }

[[ "${EUID}" -eq 0 ]] || die "请使用 sudo 运行此脚本。"
[[ -r /etc/os-release ]] || die "无法识别操作系统。"
. /etc/os-release
[[ "${ID:-}" == "ubuntu" ]] || die "此脚本目前只支持 Ubuntu。"
[[ "${VERSION_ID:-}" == "24.04" ]] || log "提示：当前 Ubuntu 版本为 ${VERSION_ID:-unknown}，脚本按 Ubuntu 24.04 设计。"
[[ "$WG_PORT" =~ ^[0-9]+$ ]] && (( WG_PORT >= 1 && WG_PORT <= 65535 )) || die "WG_PORT 必须是 1-65535 的端口。"
[[ "$WG_INTERFACE" =~ ^[a-zA-Z0-9_=.+-]{1,15}$ ]] || die "WireGuard 接口名称无效。"
[[ "$WG_SUBNET" == "10.66.0.0/24" ]] || log "警告：客户端地址池已自定义为 $WG_SUBNET，请确认没有与现有网络冲突。"

if [[ -e "$WG_CONFIG" ]]; then
  die "$WG_CONFIG 已存在。为避免覆盖现有 VPN 配置，脚本停止执行。"
fi

WAN_INTERFACE="$(ip -4 route get 1.1.1.1 2>/dev/null | awk '{for (i=1;i<=NF;i++) if ($i=="dev") {print $(i+1); exit}}')"
[[ -n "$WAN_INTERFACE" ]] || die "无法自动识别公网网卡。请检查服务器默认 IPv4 路由。"

log "安装 WireGuard 和防火墙工具……"
export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y wireguard wireguard-tools iptables

log "启用 IPv4 转发……"
cat >/etc/sysctl.d/99-my-vpn-wireguard.conf <<'SYSCTL'
net.ipv4.ip_forward=1
SYSCTL
sysctl --system >/dev/null

install -d -m 700 "$WG_CONFIG_DIR"
umask 077
wg genkey >"${WG_CONFIG_DIR}/server-privatekey"
wg pubkey <"${WG_CONFIG_DIR}/server-privatekey" >"${WG_CONFIG_DIR}/server-publickey"

SERVER_PRIVATE_KEY="$(cat "${WG_CONFIG_DIR}/server-privatekey")"
cat >"$WG_CONFIG" <<EOF
[Interface]
Address = $WG_SERVER_ADDRESS
ListenPort = $WG_PORT
PrivateKey = $SERVER_PRIVATE_KEY
SaveConfig = false
PostUp = iptables -t nat -A POSTROUTING -s $WG_SUBNET -o $WAN_INTERFACE -j MASQUERADE
PostUp = iptables -A FORWARD -i %i -o $WAN_INTERFACE -j ACCEPT
PostUp = iptables -A FORWARD -i $WAN_INTERFACE -o %i -m conntrack --ctstate RELATED,ESTABLISHED -j ACCEPT
PostDown = iptables -t nat -D POSTROUTING -s $WG_SUBNET -o $WAN_INTERFACE -j MASQUERADE
PostDown = iptables -D FORWARD -i %i -o $WAN_INTERFACE -j ACCEPT
PostDown = iptables -D FORWARD -i $WAN_INTERFACE -o %i -m conntrack --ctstate RELATED,ESTABLISHED -j ACCEPT
EOF
chmod 600 "$WG_CONFIG" "${WG_CONFIG_DIR}/server-privatekey"
chmod 644 "${WG_CONFIG_DIR}/server-publickey"

# If UFW is active, add only the WireGuard UDP allowance. Never reset UFW.
if command -v ufw >/dev/null 2>&1 && ufw status 2>/dev/null | grep -q "Status: active"; then
  ufw allow "${WG_PORT}/udp" comment 'MY VPN WireGuard' || die "无法向 UFW 添加 WireGuard 规则。"
fi

systemctl enable "wg-quick@${WG_INTERFACE}"
systemctl start "wg-quick@${WG_INTERFACE}"

log "WireGuard 服务已启动。"
log "公网网卡：$WAN_INTERFACE"
log "监听端口：$WG_PORT/udp"
log "服务器公钥：$(cat "${WG_CONFIG_DIR}/server-publickey")"
log "配置文件：$WG_CONFIG"
log "私钥仅保存在服务器的 $WG_CONFIG_DIR，切勿复制到 GitHub 或发送给他人。"
log "还需在 VPS 服务商的云防火墙/安全组放行 UDP $WG_PORT。"
log "本脚本没有开放 SSH、没有清空防火墙，也没有创建客户端。"
log "检查状态：sudo wg show && sudo systemctl status wg-quick@${WG_INTERFACE} --no-pager"
