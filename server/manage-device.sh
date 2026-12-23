#!/usr/bin/env bash
set -Eeuo pipefail

# MY VPN private device administration (run as root on the VPN server).
# Client private keys/configs remain on the server in mode-600 files.
WG_INTERFACE="${WG_INTERFACE:-wg0}"
WG_DIR="/etc/wireguard"
WG_CONFIG="${WG_DIR}/${WG_INTERFACE}.conf"
CLIENT_DIR="${WG_DIR}/clients"
REGISTRY="${WG_DIR}/devices.tsv"
SUBNET_PREFIX="${SUBNET_PREFIX:-10.66.0}"
ENDPOINT="${WG_ENDPOINT:-}"

log(){ printf '[MY VPN] %s\n' "$*"; }
die(){ printf '[MY VPN] ERROR: %s\n' "$*" >&2; exit 1; }
need_root(){ [[ "$EUID" -eq 0 ]] || die "请使用 sudo 运行。"; }
valid_id(){ [[ "$1" =~ ^[a-zA-Z0-9_-]{1,32}$ ]]; }
server_public_key(){ [[ -s "$WG_DIR/server-publickey" ]] || die "找不到服务器公钥，请先运行 bootstrap-wireguard.sh。"; cat "$WG_DIR/server-publickey"; }

need_root
[[ -f "$WG_CONFIG" ]] || die "找不到 $WG_CONFIG，请先完成服务端初始化。"
command -v wg >/dev/null 2>&1 || die "未安装 WireGuard 工具。"
install -d -m 700 "$CLIENT_DIR"
touch "$REGISTRY"
chmod 600 "$REGISTRY"

usage(){
 cat <<'USAGE'
MY VPN 设备管理
  sudo bash manage-device.sh add <设备ID> <设备名称> <服务器公网IP或域名:端口>
  sudo bash manage-device.sh list
  sudo bash manage-device.sh revoke <设备ID>

示例：
  sudo bash manage-device.sh add phone01 "我的安卓手机" vpn.example.com:51820
USAGE
}

next_ip(){
 local n used
 for n in $(seq 2 254); do
   used="$(awk -F '\t' -v ip="${SUBNET_PREFIX}.$n" '$3==ip {print $1}' "$REGISTRY")"
   if [[ -z "$used" ]]; then printf '%s.%s\n' "$SUBNET_PREFIX" "$n"; return 0; fi
 done
 die "地址池已用完。"
}

case "${1:-}" in
 add)
   [[ $# -eq 4 ]] || { usage; exit 2; }
   ID="$2"; LABEL="$3"; ENDPOINT="$4"
   valid_id "$ID" || die "设备ID只允许字母、数字、下划线和短横线，最多32位。"
   [[ "$LABEL" != *$'\t'* && "$LABEL" != *$'\n'* ]] || die "设备名称不能包含制表符或换行。"
   [[ "$ENDPOINT" =~ ^[a-zA-Z0-9.-]+:[0-9]{1,5}$ ]] || die "服务器地址格式应为 域名或IP:端口，例如 203.0.113.10:51820。"
   grep -q "^$ID"$'\t' "$REGISTRY" && die "设备ID已存在。"
   [[ ! -e "$CLIENT_DIR/$ID.conf" ]] || die "设备配置文件已存在，拒绝覆盖。"
   SERVER_PUB="$(server_public_key)"
   CLIENT_IP="$(next_ip)"
   CLIENT_PRIV="$(wg genkey)"
   CLIENT_PUB="$(printf '%s' "$CLIENT_PRIV" | wg pubkey)"
   DNS_SERVER="${WG_DNS:-1.1.1.1}"
   TMP="$(mktemp)"
   chmod 600 "$TMP"
   cat >"$TMP" <<EOF
[Interface]
PrivateKey = $CLIENT_PRIV
Address = $CLIENT_IP/32
DNS = $DNS_SERVER

[Peer]
PublicKey = $SERVER_PUB
Endpoint = $ENDPOINT
AllowedIPs = 0.0.0.0/0
PersistentKeepalive = 25
EOF
   install -m 600 "$TMP" "$CLIENT_DIR/$ID.conf"
   rm -f "$TMP"
   printf '# MYVPN-DEVICE: %s | %s\n[Peer]\nPublicKey = %s\nAllowedIPs = %s/32\n\n' "$ID" "$LABEL" "$CLIENT_PUB" "$CLIENT_IP" >>"$WG_CONFIG"
   chmod 600 "$WG_CONFIG"
   if ! wg set "$WG_INTERFACE" peer "$CLIENT_PUB" allowed-ips "$CLIENT_IP/32"; then
     sed -i "/^# MYVPN-DEVICE: $ID /,/^$/d" "$WG_CONFIG"
     rm -f "$CLIENT_DIR/$ID.conf"
     die "无法将设备加入运行中的 WireGuard 接口；已回滚配置文件。"
   fi
   printf '%s\t%s\t%s\t%s\n' "$ID" "$LABEL" "$CLIENT_IP" "$CLIENT_PUB" >>"$REGISTRY"
   chmod 600 "$REGISTRY"
   log "设备已添加：$ID（$LABEL），VPN 地址 $CLIENT_IP"
   log "客户端配置已安全保存到：$CLIENT_DIR/$ID.conf（权限 600）"
   if command -v qrencode >/dev/null 2>&1; then
     log "以下二维码包含客户端私钥，只能由该设备本人扫描，勿截图公开或转发："
     qrencode -t ansiutf8 <"$CLIENT_DIR/$ID.conf"
   else
     log "如需二维码，可在服务器安装 qrencode；不要把配置文件发到公开聊天或仓库。"
   fi
   ;;
 list)
   printf '设备ID\t设备名称\tVPN地址\t连接状态\n'
   while IFS=$'\t' read -r ID LABEL IP PUB; do
     [[ -n "$ID" ]] || continue
     if wg show "$WG_INTERFACE" peers 2>/dev/null | grep -Fxq "$PUB"; then STATE="已授权"; else STATE="未加载/已撤销"; fi
     printf '%s\t%s\t%s\t%s\n' "$ID" "$LABEL" "$IP" "$STATE"
   done <"$REGISTRY"
   ;;
 revoke)
   [[ $# -eq 2 ]] || { usage; exit 2; }
   ID="$2"; valid_id "$ID" || die "设备ID格式无效。"
   ROW="$(awk -F '\t' -v id="$ID" '$1==id {print; exit}' "$REGISTRY")"
   [[ -n "$ROW" ]] || die "找不到设备：$ID"
   IFS=$'\t' read -r _ LABEL IP PUB <<<"$ROW"
   wg set "$WG_INTERFACE" peer "$PUB" remove
   TMP="$(mktemp)"
   awk -v id="$ID" '
     $0 == "# MYVPN-DEVICE: " id " | " label {skip=1; next}
     skip && /^$/ {skip=0; next}
     !skip {print}
   ' label="$LABEL" "$WG_CONFIG" >"$TMP"
   cat "$TMP" >"$WG_CONFIG"
   rm -f "$TMP" "$CLIENT_DIR/$ID.conf"
   awk -F '\t' -v id="$ID" '$1!=id' "$REGISTRY" >"$REGISTRY.tmp"
   install -m 600 "$REGISTRY.tmp" "$REGISTRY"
   rm -f "$REGISTRY.tmp"
   chmod 600 "$WG_CONFIG"
   log "已撤销设备 $ID（$LABEL），其客户端配置文件已从服务器删除。"
   ;;
 *)
   usage; exit 2
   ;;
esac
