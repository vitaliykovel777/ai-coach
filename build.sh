#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

# Build native Kotlin Android APK directly on Android/Termux
# Usage: ./build.sh [debug|release|both]

MODE="${1:-both}"
PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
APP_DIR="$PROJECT_DIR/app/src/main"
ANDROID_JAR="${ANDROID_JAR:-$HOME/android-sdk/platforms/android-35/android.jar}"
KOTLIN_STDLIB="${KOTLIN_STDLIB:-$PREFIX/opt/kotlin/lib/kotlin-stdlib.jar}"

if [ ! -f "$ANDROID_JAR" ]; then
    echo "ERROR: android.jar not found at $ANDROID_JAR" >&2
    exit 1
fi
if [ ! -f "$KOTLIN_STDLIB" ]; then
    echo "ERROR: kotlin-stdlib.jar not found at $KOTLIN_STDLIB" >&2
    exit 1
fi

BUILD_DIR="$PROJECT_DIR/build"
OUT_DIR="$BUILD_DIR/outputs/apk"
mkdir -p "$OUT_DIR"

build_variant() {
    local VARIANT="$1" # debug or release
    local WORK_DIR="$BUILD_DIR/$VARIANT"
    local GEN_DIR="$WORK_DIR/gen"
    local OBJ_DIR="$WORK_DIR/obj"
    local DEX_DIR="$WORK_DIR/dex"
    local RES_ZIP="$WORK_DIR/compiled_res.zip"
    local UNSIGNED_APK="$WORK_DIR/app-unsigned.apk"
    local ALIGNED_APK="$WORK_DIR/app-aligned.apk"
    local FINAL_APK="$OUT_DIR/ai-coach-${VARIANT}.apk"
    local KEYSTORE="$PROJECT_DIR/${VARIANT}.keystore"

    rm -rf "$WORK_DIR"
    mkdir -p "$GEN_DIR" "$OBJ_DIR" "$DEX_DIR"

    echo "=========================================="
    echo "==> Building [$VARIANT] APK..."
    echo "=========================================="

    echo "==> 1. Compiling Android resources with aapt2..."
    aapt2 compile --dir "$APP_DIR/res" -o "$RES_ZIP"

    echo "==> 2. Linking resources & generating R.java..."
    local AAPT_EXTRA_FLAGS=()
    if [ "$VARIANT" = "debug" ]; then
        AAPT_EXTRA_FLAGS+=(--debug-mode)
    fi
    aapt2 link \
        -o "$UNSIGNED_APK" \
        -I "$ANDROID_JAR" \
        --manifest "$APP_DIR/AndroidManifest.xml" \
        --java "$GEN_DIR" \
        --min-sdk-version 26 \
        --target-sdk-version 35 \
        --version-code 24 \
        --version-name "2.0.0" \
        "${AAPT_EXTRA_FLAGS[@]}" \
        "$RES_ZIP"

    echo "==> 3. Compiling R.java with javac..."
    find "$GEN_DIR" -name "*.java" > "$WORK_DIR/java_sources.txt"
    javac \
        --release 11 \
        -classpath "$ANDROID_JAR" \
        -d "$OBJ_DIR" \
        @"$WORK_DIR/java_sources.txt"

    echo "==> 4. Compiling Kotlin sources with kotlinc..."
    find "$APP_DIR/java" -name "*.kt" > "$WORK_DIR/kt_sources.txt"
    kotlinc \
        -jvm-target 11 \
        -no-reflect \
        -classpath "$ANDROID_JAR:$OBJ_DIR" \
        -d "$OBJ_DIR" \
        @"$WORK_DIR/kt_sources.txt"

    echo "==> 5. Converting classes + kotlin-stdlib to DEX with d8..."
    local D8_MODE="--debug"
    if [ "$VARIANT" = "release" ]; then
        D8_MODE="--release"
    fi
    find "$OBJ_DIR" -name "*.class" > "$WORK_DIR/class_files.txt"
    d8 \
        "$D8_MODE" \
        --min-api 26 \
        --lib "$ANDROID_JAR" \
        --output "$DEX_DIR" \
        "$KOTLIN_STDLIB" \
        $(cat "$WORK_DIR/class_files.txt")

    echo "==> 6. Packaging DEX file(s) into APK..."
    (cd "$DEX_DIR" && zip -q -u "$UNSIGNED_APK" classes*.dex)

    echo "==> 7. Aligning APK with zipalign..."
    zipalign -f -p 4 "$UNSIGNED_APK" "$ALIGNED_APK"

    echo "==> 8. Signing APK with apksigner..."
    local KEY_ALIAS="softstep_${VARIANT}"
    if [ ! -f "$KEYSTORE" ]; then
        keytool -genkeypair \
            -keystore "$KEYSTORE" \
            -storepass softstep123 \
            -keypass softstep123 \
            -alias "$KEY_ALIAS" \
            -keyalg RSA \
            -keysize 2048 \
            -validity 10000 \
            -dname "CN=SoftStepTracker,O=Personal,C=UA"
    fi

    apksigner sign \
        --ks "$KEYSTORE" \
        --ks-key-alias "$KEY_ALIAS" \
        --ks-pass pass:softstep123 \
        --key-pass pass:softstep123 \
        --out "$FINAL_APK" \
        "$ALIGNED_APK"

    apksigner verify --verbose "$FINAL_APK" | head -n 5
    ls -lh "$FINAL_APK"
    echo "==> SUCCESS [$VARIANT]: $FINAL_APK"
}

case "$MODE" in
    debug)
        build_variant debug
        ;;
    release)
        build_variant release
        ;;
    both)
        build_variant debug
        build_variant release
        ;;
    *)
        echo "Usage: $0 [debug|release|both]" >&2
        exit 1
        ;;
esac
