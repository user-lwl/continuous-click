#!/usr/bin/env bash
# 一次性下载构建 APK 所需的最小组件：
#   build-tools 34（aapt2 / zipalign / d8 / apksigner）+ android-33 平台的 android.jar
# 下载后解到仓库根目录的 _sdk/，该目录已被 .gitignore 排除。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK_DIR="$ROOT/_sdk"

case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) SUFFIX="windows" ;;
  Darwin)                SUFFIX="macosx" ;;
  Linux)                 SUFFIX="linux" ;;
  *) echo "不支持的系统：$(uname -s)"; exit 1 ;;
esac

BT_URL="https://dl.google.com/android/repository/build-tools_r34-${SUFFIX}.zip"
PLATFORM_URL="https://dl.google.com/android/repository/platform-33_r02.zip"

mkdir -p "$SDK_DIR"
cd "$SDK_DIR"

echo "==> 下载 build-tools 34 ($SUFFIX)"
curl -L --progress-bar -o build-tools.zip "$BT_URL"
echo "==> 下载 android-33 platform"
curl -L --progress-bar -o platform.zip "$PLATFORM_URL"

echo "==> 解压"
unzip -q -o build-tools.zip
unzip -q -o platform.zip
rm -f build-tools.zip platform.zip

echo
echo "==> 完成，_sdk 内容："
ls -1
echo
echo "下一步：bash build.sh"
