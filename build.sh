#!/usr/bin/env bash
# 纯命令行构建 APK：aapt2 -> javac -> d8 -> zipalign -> apksigner
#
# 工具链来源（二选一）：
#   1. bash tools/fetch_sdk.sh                         下载到 _sdk/
#   2. ANDROID_SDK=/path/to/Android/Sdk bash build.sh   使用已安装的 SDK
set -euo pipefail

VERSION_CODE="2"
VERSION_NAME="1.1"
APK_NAME="AutoClick-v${VERSION_NAME}.apk"
KS="release.keystore"
ALIAS="autoclick"
KS_PASS="${KS_PASS:-autoclick123}"
OUT="out"
DIST="dist"

# ---------- 定位工具链 ----------
if [ -n "${ANDROID_SDK:-}" ]; then
  BT="$ANDROID_SDK/build-tools/34.0.0"
  PLATFORM="$ANDROID_SDK/platforms/android-33"
  echo "==> 使用已安装的 Android SDK：$ANDROID_SDK"
else
  BT="_sdk/android-14"          # build-tools 34（压缩包内目录名如此）
  PLATFORM="_sdk/android-13"    # android-33 platform
fi

EXE=""
if [ -f "$BT/aapt2.exe" ]; then EXE=".exe"; fi

ANDROID_JAR="$PLATFORM/android.jar"
for t in "$BT/aapt2$EXE" "$ANDROID_JAR"; do
  if [ ! -f "$t" ]; then
    echo "!! 找不到 $t"
    echo "   请先执行：bash tools/fetch_sdk.sh"
    exit 1
  fi
done

echo "==> 清理输出目录"
rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes" "$OUT/dex" "$DIST"

echo "==> 1/6 编译资源 (aapt2 compile)"
"$BT/aapt2$EXE" compile --dir "app/src/main/res" -o "$OUT/res/resources.zip"

echo "==> 2/6 链接资源并生成 R.java (aapt2 link)"
"$BT/aapt2$EXE" link \
  -o "$OUT/app-unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest "app/src/main/AndroidManifest.xml" \
  -R "$OUT/res/resources.zip" \
  --java "$OUT/gen" \
  --min-sdk-version 24 \
  --target-sdk-version 33 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  --auto-add-overlay

echo "==> 3/6 编译 Java 源码 (javac)"
find app/src/main/java "$OUT/gen" -name "*.java" > "$OUT/sources.txt"
javac -source 8 -target 8 -encoding UTF-8 -nowarn \
  -bootclasspath "$ANDROID_JAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"

if [ ! -f "$OUT/classes/com/om/autoclick/ClickService.class" ]; then
  echo "!! javac 编译失败"; exit 1
fi

echo "==> 4/6 转换 dex (d8)"
find "$OUT/classes" -name "*.class" > "$OUT/classlist.txt"
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 \
  --lib "$ANDROID_JAR" \
  --min-api 24 \
  --release \
  --output "$OUT/dex" \
  @"$OUT/classlist.txt"

echo "==> 5/6 打包 classes.dex 并对齐"
python - "$OUT/app-unsigned.apk" "$OUT/dex/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(dex, 'classes.dex')
print("   classes.dex 已写入", apk)
PY

"$BT/zipalign$EXE" -f -p 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"

echo "==> 6/6 签名 (apksigner)"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -v -keystore "$KS" -alias "$ALIAS" \
    -keyalg RSA -keysize 2048 -validity 10950 \
    -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=AutoClick Studio, OU=Personal, O=Personal, L=Shenzhen, ST=Guangdong, C=CN" >/dev/null 2>&1
  echo "   已生成本地调试签名 $KS（已加入 .gitignore，不会提交）"
fi

java -jar "$BT/lib/apksigner.jar" sign \
  --ks "$KS" --ks-key-alias "$ALIAS" \
  --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --v1-signing-enabled true --v2-signing-enabled true \
  --out "$DIST/$APK_NAME" "$OUT/app-aligned.apk"

java -jar "$BT/lib/apksigner.jar" verify --print-certs "$DIST/$APK_NAME" | head -2

echo
echo "==> 完成：$DIST/$APK_NAME"
ls -lh "$DIST/$APK_NAME"
