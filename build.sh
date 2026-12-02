#!/usr/bin/env bash
# 文物出展受光管理服务 —— 零第三方依赖构建/测试脚本
# 仅需 JDK 17+（推荐 21）。用法:
#   ./build.sh            编译主代码 + 测试代码并运行全部测试
#   ./build.sh test       同上
#   ./build.sh demo       编译并运行端到端业务演示
#   ./build.sh serve [端口]  编译并启动 HTTP 服务（默认 8080）
#   ./build.sh compile    只编译
#   ./build.sh clean      清理 build 目录
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MAIN_SRC="$ROOT/src/main/java"
TEST_SRC="$ROOT/src/test/java"
BUILD="$ROOT/build"
MAIN_OUT="$BUILD/classes/main"
TEST_OUT="$BUILD/classes/test"

ACTION="${1:-test}"
shift || true

# ---- 定位 JDK（优先 JAVA_HOME，其次 Homebrew 的 openjdk@21/@17，再退 PATH）----
resolve_java_home() {
  if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/javac" ]]; then
    echo "$JAVA_HOME"; return 0
  fi
  for v in 21 17; do
    for p in "/opt/homebrew/opt/openjdk@$v" "/usr/local/opt/openjdk@$v"; do
      if [[ -x "$p/bin/javac" ]]; then echo "$p"; return 0; fi
    done
  done
  for p in /usr/lib/jvm/java-21-openjdk* /usr/lib/jvm/java-17-openjdk* /usr/lib/jvm/temurin-21* /usr/lib/jvm/temurin-17*; do
    if [[ -x "$p/bin/javac" ]]; then echo "$p"; return 0; fi
  done
  if command -v javac >/dev/null 2>&1 && javac -version >/dev/null 2>&1; then
    local jc; jc="$(command -v javac)"
    if [[ "$jc" != /usr/bin/javac ]]; then
      echo "$(cd "$(dirname "$jc")/.." && pwd)"; return 0
    fi
  fi
  echo ""; return 1
}

JH="$(resolve_java_home || true)"
if [[ -z "$JH" ]]; then
  echo "错误: 未找到 JDK 17+。请安装 JDK 17 或 21（例如 brew install openjdk@21），或设置 JAVA_HOME。" >&2
  exit 2
fi
JAVAC="$JH/bin/javac"
JAVA="$JH/bin/java"
echo "[build] 使用 JDK: $JH"
"$JAVA" -version 2>&1 | sed 's/^/[build] /'

compile_main() {
  mkdir -p "$MAIN_OUT"
  find "$MAIN_SRC" -name '*.java' -print0 | xargs -0 > "$BUILD/main-sources.txt" 2>/dev/null || true
  # xargs -0 重定向写法在部分 shell 下不稳，改用 find 直接生成列表
  find "$MAIN_SRC" -name '*.java' > "$BUILD/main-sources.txt"
  "$JAVAC" --release 17 -encoding UTF-8 -Xlint:all -d "$MAIN_OUT" @"$BUILD/main-sources.txt"
}

compile_tests() {
  mkdir -p "$TEST_OUT"
  find "$TEST_SRC" -name '*.java' > "$BUILD/test-sources.txt"
  "$JAVAC" --release 17 -encoding UTF-8 -cp "$MAIN_OUT" -d "$TEST_OUT" @"$BUILD/test-sources.txt"
}

case "$ACTION" in
  clean)
    rm -rf "$BUILD"
    echo "[build] 已清理 $BUILD"
    ;;
  compile)
    compile_main
    echo "[build] 主代码编译完成: $MAIN_OUT"
    ;;
  test)
    compile_main
    compile_tests
    echo "[build] 运行测试套件 ..."
    "$JAVA" -Dfile.encoding=UTF-8 -cp "$MAIN_OUT:$TEST_OUT" com.museum.exhibit.test.TestRunner
    ;;
  demo)
    compile_main
    echo "[build] 运行端到端演示 ..."
    "$JAVA" -Dfile.encoding=UTF-8 -cp "$MAIN_OUT" com.museum.exhibit.cli.Demo
    ;;
  serve)
    compile_main
    PORT="${1:-${PORT:-8080}}"
    echo "[build] 启动 HTTP 服务，端口 ${PORT}（Ctrl+C 停止）"
    exec "$JAVA" -Dfile.encoding=UTF-8 -cp "$MAIN_OUT" com.museum.exhibit.web.ExhibitHttpServer "$PORT"
    ;;
  *)
    echo "未知动作: ${ACTION}（可用: test | demo | serve [port] | compile | clean）" >&2
    exit 2
    ;;
esac
