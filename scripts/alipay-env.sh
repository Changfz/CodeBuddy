#!/usr/bin/env bash
# 把支付宝沙箱的「应用私钥」与「支付宝公钥」写进 .env.alipay，供启动时 source。
#
# 两种用法：
#
#   1) 交互式（推荐，直接配合网页上的「复制私钥 / 复制公钥」按钮）
#        ./scripts/alipay-env.sh
#      按提示：点「复制私钥」→ 回车；点「复制公钥」→ 回车。
#
#   2) 传文件（PEM 或已经是一行 Base64 的 txt 都行）
#        ./scripts/alipay-env.sh 应用私钥.pem 支付宝公钥.pem [APPID]
#
# 默认 APPID 是当前沙箱应用的 9021000174620344。
# 生成 .env.alipay（已在 .gitignore 里，含私钥，不要提交）。
set -euo pipefail

APP_ID="${MOXI_ALIPAY_APP_ID:-9021000174620344}"
OUT="$(cd "$(dirname "$0")/.." && pwd)/.env.alipay"

# 去掉 -----BEGIN/END xxx----- 与所有空白，只留 Base64 主体。
# 支付宝 SDK 只认「一行、无头尾、无换行」的串。
strip() {
    printf '%s' "$1" | tr -d '\r\n' | sed -E 's/-----[^-]+-----//g' | tr -d '[:space:]'
}

read_clipboard() {
    if command -v pbpaste >/dev/null 2>&1; then
        pbpaste
    elif command -v xclip >/dev/null 2>&1; then
        xclip -selection clipboard -o
    elif command -v wl-paste >/dev/null 2>&1; then
        wl-paste
    else
        echo "找不到剪贴板工具，请改用文件参数：$0 私钥.pem 公钥.pem" >&2
        exit 1
    fi
}

if [ $# -ge 2 ]; then
    PRIV=$(strip "$(cat "$1")")
    PUB=$(strip "$(cat "$2")")
    [ $# -ge 3 ] && APP_ID="$3"
    # 若传的是 PKCS1 私钥（BEGIN RSA PRIVATE KEY），先转 PKCS8
    if grep -q "BEGIN RSA PRIVATE KEY" "$1" 2>/dev/null; then
        echo "检测到 PKCS1 私钥，转成 PKCS8……" >&2
        TMP=$(mktemp)
        openssl pkcs8 -topk8 -inform PEM -in "$1" -outform PEM -nocrypt -out "$TMP"
        PRIV=$(strip "$(cat "$TMP")")
        rm -f "$TMP"
    fi
else
    cat <<'TIP'
在沙箱页点「查看密钥」，然后：
TIP
    echo
    read -r -p "① 点「应用私钥 → 复制私钥」（Java 语言那块），回车继续… " _
    PRIV=$(strip "$(read_clipboard)")
    echo
    read -r -p "② 点最下面「支付宝公钥 → 复制公钥」，回车继续… " _
    PUB=$(strip "$(read_clipboard)")
    echo
fi

[ -n "$PRIV" ] || { echo "私钥为空" >&2; exit 1; }
[ -n "$PUB" ]  || { echo "公钥为空" >&2; exit 1; }

case "$PRIV" in
    MIIE*|MIIF*) ;;
    *) echo "私钥看起来不对（应以 MIIE 开头），实际开头：${PRIV:0:12}" >&2; exit 1 ;;
esac
case "$PUB" in
    MIIB*) ;;
    *) echo "公钥看起来不对（应以 MIIB 开头），实际开头：${PUB:0:12}" >&2; exit 1 ;;
esac

# 最容易犯的错：把「应用公钥」当成「支付宝公钥」贴进来。
# 两块都是 MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8A 开头，肉眼分不出，
# 但用应用私钥签一段数据、再拿传入的公钥验，能验通就说明这对是配对的。
# 支付宝公钥由平台生成、与应用私钥不配对，所以正常情况应该验不通。
# 如果验通了，说明传进来的是应用公钥——SDK 会直接拒绝，这里提前报出来。
TMPDIR_CHECK=$(mktemp -d)
trap 'rm -rf "$TMPDIR_CHECK"' EXIT
if printf '%s' "$PRIV" | base64 -d > "$TMPDIR_CHECK/priv.der" 2>/dev/null \
   && openssl pkey -inform DER -in "$TMPDIR_CHECK/priv.der" -out "$TMPDIR_CHECK/priv.pem" 2>/dev/null; then
    printf 'alipay-key-pair-check' > "$TMPDIR_CHECK/data.txt"
    if openssl dgst -sha256 -sign "$TMPDIR_CHECK/priv.pem" -out "$TMPDIR_CHECK/sig.bin" \
        "$TMPDIR_CHECK/data.txt" 2>/dev/null \
       && printf '%s' "$PUB" | base64 -d > "$TMPDIR_CHECK/pub.der" 2>/dev/null \
       && openssl pkey -pubin -inform DER -in "$TMPDIR_CHECK/pub.der" -out "$TMPDIR_CHECK/pub.pem" 2>/dev/null; then
        if openssl dgst -sha256 -verify "$TMPDIR_CHECK/pub.pem" \
            -signature "$TMPDIR_CHECK/sig.bin" "$TMPDIR_CHECK/data.txt" >/dev/null 2>&1; then
            cat >&2 <<'ERR'
⚠️  传进来的公钥能验证应用私钥的签名 → 它是「应用公钥」，不是「支付宝公钥」。
    回到沙箱页「查看密钥」，复制最下面「支付宝公钥」那一块（和上面那块长得几乎一样，
    区别是它由支付宝生成，与你自己的私钥不配对）。
ERR
            exit 1
        fi
    fi
else
    echo "⚠️  应用私钥无法解析成 RSA 私钥，检查是否复制完整（或需要 PKCS8 格式）。" >&2
    exit 1
fi

cat > "$OUT" <<EOF
# 由 scripts/alipay-env.sh 生成，含私钥，不要提交到仓库
export MOXI_ALIPAY_ENABLED=true
export MOXI_ALIPAY_APP_ID=${APP_ID}
export MOXI_ALIPAY_PRIVATE_KEY=${PRIV}
export MOXI_ALIPAY_PUBLIC_KEY=${PUB}
export MOXI_ALIPAY_GATEWAY=https://openapi-sandbox.dl.alipaydev.com/gateway.do
EOF

chmod 600 "$OUT"
echo "✅ 已写入 ${OUT}（私钥 ${#PRIV} 字符，公钥 ${#PUB} 字符，权限 600）"
echo
echo "启动后台："
echo "  set -a; source ${OUT}; set +a"
echo "  java -jar moxi-admin-api/target/moxi-admin-api-0.0.1-SNAPSHOT.jar"
