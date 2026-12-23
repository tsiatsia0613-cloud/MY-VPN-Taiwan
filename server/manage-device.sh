#!/usr/bin/env bash
set -Eeuo pipefail

# MY VPN device administration.
# SECURITY: client private keys are generated and kept on the client device.
# This server-side tool accepts ONLY a client public key.
WG_INTERFACE="${WG_INTERFACE:-wg0}"
WG_DIR="/etc/wireguard"
WG_CONFIG="${WG_DIR}/${WG_INTERFACE}.conf"
REGISTRY="${WG_DIR}/devices.tsv"
SUBNET_PREFIX="${SUBNET_PREFIX:-10.66.0}"

log(){ printf '[MY VPN] %s\n' "$*"; }
die(){ printf '[MY VPN] ERROR: %s\n' "$*" >&2; exit 1; }
need_root(){ [[ "$EUID" -eq 0 ]] || die "请使用 sudo 运行。"; }
valid_id(){ [[ "$1" =~ ^[a-zA-Z0-9_-]{1,32}$ ]]; }
valid_pubkey(){
  [[ "$1" =~ ^[A-Za-z0-9+/]{43}=$ ]] || return 1
  local decoded_len
  decoded_len="$(printf '%s' "$1" | base64 -d 2>/dev/null | wc -c | tr -d ' ')"
  [[ "$decoded_len" == "32" ]]
}
server_public_key(){
  [[ -s "$WG_DIR/server-publickey" ]] || die "找不到服务器公钥，请先运行 bootstrap-wireguard.sh。"
  cat "$WG_DIR/server-publickey"
}

need_root
[[ -f "$WG_CONFIG" ]] || die "找不到 $WG_CONFIG，请先完成服务端初始化。"
command -v wg >/dev/null 2>&1 || die "未安装 WireGuard 工具。"
touch "$REGISTRY"
chmod 600 "$REGISTRY"

usage(){
 cat <<'USAGE'
MY VPN 安全设备管理（客户端私钥必须在手机本地生成）
  sudo bash manage-device.sh add <设备ID> <设备名称> <客户端公钥>
  sudo bash manage-device.sh list
  sudo bash manage-device.sh revoke <设备ID>

客户端公钥可公开传给管理员；绝不能提交客户端私钥。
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
   ID="$2"; LABEL="$3"; CLIENT_PUB="$4"
   valid_id "$ID" || die "设备ID只允许字母、数字、下划线和短横线，最多32位。"
   [[ -n "$LABEL" && "$LABEL" != *$'\t'* && "$LABEL" != *$'\n'* ]] || die "设备名称不能为空，且不能包含制表符或换行。"
   valid_pubkey "$CLIENT_PUB" || die "客户端公钥格式无效。请传入手机生成的 WireGuard 公钥，不能传私钥。"
   awk -F '\t' -v id="$ID" '$1==id {found=1} END {exit !found}' "$REGISTRY" && die "设备ID已存在。"
   awk -F '\t' -v pub="$CLIENT_PUB" '$4==pub {found=1} END {exit !found}' "$REGISTRY" && die "该公钥已经登记。"
   SERVER_PUB="$(server_public_key)"
   CLIENT_IP="$(next_ip)"
   MARKER="# MYVPN-DEVICE: $ID"
   grep -Fqx "$MARKER | $LABEL" "$WG_CONFIG" && die "配置中已存在相同设备标记。"
   printf '%s\n[Peer]\nPublicKey = %s\nAllowedIPs = %s/32\n\n' "$MARKER | $LABEL" "$CLIENT_PUB" "$CLIENT_IP" >>"$WG_CONFIG"
   chmod 600 "$WG_CONFIG"
   if ! wg set "$WG_INTERFACE" peer "$CLIENT_PUB" allowed-ips "$CLIENT_IP/32"; then
     TMP="$(mktemp)"
     awk -v marker="$MARKER | $LABEL" '$0==marker {skip=1; next} skip && /^$/ {skip=0; next} !skip {print}' "$WG_CONFIG" >"$TMP"
     cat "$TMP" >"$WG_CONFIG"; rm -f "$TMP"
     die "无法将设备加入运行中的 WireGuard 接口；已回滚配置文件。"
   fi
   printf '%s\t%s\t%s\t%s\n' "$ID" "$LABEL" "$CLIENT_IP" "$CLIENT_PUB" >>"$REGISTRY"
   chmod 600 "$REGISTRY"
   log "设备已添加：$ID（$LABEL），VPN 地址 $CLIENT_IP"
   log "服务器只保存客户端公钥；客户端私钥不会上传或保存在服务器。"
   log "服务器公钥：$SERVER_PUB"
   log "客户端配置应在手机本地生成，Address 使用 $CLIENT_IP/32，Peer PublicKey 使用服务器公钥。"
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
   awk -v marker="# MYVPN-DEVICE: $ID | $LABEL" '
     $0 == marker {skip=1; next}
     skip && /^$/ {skip=0; next}
     !skip {print}
   ' "$WG_CONFIG" >"$TMP"
   cat "$TMP" >"$WG_CONFIG"
   rm -f "$TMP"
   awk -F '\t' -v id="$ID" '$1!=id' "$REGISTRY" >"$REGISTRY.tmp"
   install -m 600 "$REGISTRY.tmp" "$REGISTRY"
   rm -f "$REGISTRY.tmp"
   chmod 600 "$WG_CONFIG"
   log "已撤销设备 $ID（$LABEL）。该设备公钥已从运行接口和配置中移除。"
   ;;
 *)
   usage; exit 2
   ;;
esac
