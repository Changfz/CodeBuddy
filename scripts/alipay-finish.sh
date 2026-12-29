#!/usr/bin/env bash
# 收尾脚本：.alipay-pubkey.txt 已有支付宝公钥，这里只补应用私钥。
#
# 用法（交互，配合网页「复制私钥」按钮）：
#   ./scripts/alipay-finish.sh
#
# 或者把私钥存成文件后传入：
#   ./scripts/alipay-finish.sh 应用私钥.txt
#
# 生成 .env.alipay（已 gitignore，权限 600）。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PUB_FILE="${ROOT}/.alipay-pubkey.txt"
OUT="${ROOT}/.env.alipay"
APP_ID="${MOXI_ALIPAY_APP_ID:-9021000174620344}"

[ -f "$PUB_FILE" ] || { echo "缺少 ${PUB_FILE}（支付宝公钥），先跑 scripts/alipay-env.sh" >&2; exit 1; }

strip() {
    printf '%s' "$1" | tr -d '\r\n' | sed -E 's/-----[^-]+-----//g' | tr -d '[:space:]'
}

PUB=$(strip "$(cat "$PUB_FILE")")

if [ $# -ge 1 ]; then
    RAW=$(cat "$1")
else
    echo "在沙箱页点「查看密钥」，确认「应用私钥」下的 Java语言 标签选中，"
    echo "点右上角「复制私钥」，然后回来按回车。"
    echo
    read -r -p "复制好后回车… " _
    RAW=$(pbpaste)
fi

PRIV=$(strip "$RAW")

[ -n "$PRIV" ] || { echo "私钥为空" >&2; exit 1; }

case "$PRIV" in
    MIIE*|MIIF*) ;;
    MIIB*)
        cat >&2 <<'ERR'
❌ 这是公钥（MIIB 开头，约 392 字符），不是私钥。
   私钥以 MIIE 开头、约 1624 字符。
   检查「应用私钥」框里的 Java语言 / 非Java语言 标签，确认复制的是私钥那一栏。
ERR
        exit 1 ;;
    *)
        echo "私钥开头异常：${PRIV:0:16}…（应以 MIIE 开头）" >&2; exit 1 ;;
esac

# 私钥必须能解析成 RSA 私钥（PKCS8 的 DER）
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
if ! printf '%s' "$PRIV" | base64 -d > "$TMP/priv.der" 2>/dev/null \
   || ! openssl pkey -inform DER -in "$TMP/priv.der" -out "$TMP/priv.pem" 2>/dev/null; then
    echo "❌ 私钥解析失败：不是合法的 PKCS8 RSA 私钥。" >&2
    echo "   如果是 PKCS1（BEGIN RSA PRIVATE KEY），先转换：" >&2
    echo "   openssl pkcs8 -topk8 -inform PEM -in 私钥.pem -outform PEM -nocrypt -out 私钥-pkcs8.pem" >&2
    exit 1
fi

# 配对检测：应用私钥签一段数据，用支付宝公钥验。
# 支付宝公钥是平台生成的，与你的私钥不配对 → 正常应该验不通。
# 若验通了，说明 PUB 其实是应用公钥，贴错了。
printf 'alipay-key-pair-check' > "$TMP/data.txt"
openssl dgst -sha256 -sign "$TMP/priv.pem" -out "$TMP/sig.bin" "$TMP/data.txt" 2>/dev/null
if printf '%s' "$PUB" | base64 -d > "$TMP/pub.der" 2>/dev/null \
   && openssl pkey -pubin -inform DER -in "$TMP/pub.der" -out "$TMP/pub.pem" 2>/dev/null \
   && openssl dgst -sha256 -verify "$TMP/pub.pem" -signature "$TMP/sig.bin" "$TMP/data.txt" >/dev/null 2>&1; then
    echo "❌ 支付宝公钥能验证这把私钥的签名 → 那把「公钥」其实是应用公钥，贴错了。" >&2
    exit 1
fi

cat > "$OUT" <<EOF
# 由 scripts/alipay-finish.sh 生成，含私钥，不要提交到仓库
export MOXI_ALIPAY_ENABLED=true
export MOXI_ALIPAY_APP_ID=${APP_ID}
export MOXI_ALIPAY_PRIVATE_KEY=${PRIV}
export MOXI_ALIPAY_PUBLIC_KEY=${PUB}
export MOXI_ALIPAY_GATEWAY=https://openapi-sandbox.dl.alipaydev.com/gateway.do
EOF

chmod 600 "$OUT"
echo "✅ 已写入 ${OUT}（私钥 ${#PRIV} 字符，公钥 ${#PUB} 字符）"
echo
echo "启动："
echo "  set -a; source ${OUT}; set +a"
echo "  java -jar moxi-admin-api/target/moxi-admin-api-0.0.1-SNAPSHOT.jar"
