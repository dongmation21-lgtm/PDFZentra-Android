#!/bin/bash
set -euo pipefail

PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_ROOT"

echo "=========================================================="
echo " Starting PDF Tool Clean Build & Packaging Workflow"
echo "=========================================================="

# Error handler: ensures no partial, zero-byte, or unverified outputs remain on failure
cleanup_on_error() {
    local exit_code=$?
    echo ""
    echo "=========================================================="
    echo " FATAL: Build or packaging failed with exit code $exit_code!"
    echo " Cleaning up unverified deliverables to avoid stale artifacts..."
    echo "=========================================================="
    rm -f "$PROJECT_ROOT/PDF_Tool.apk"
    rm -f "$PROJECT_ROOT/PDF_Tool_Installable.zip"
    rm -f "$PROJECT_ROOT"/.PDF_Tool_Installable.zip.tmp.* 2>/dev/null || true
    exit "$exit_code"
}
trap cleanup_on_error ERR

# 0. Read authoritative configuration from app/build.gradle.kts
GRADLE_CONFIG="$PROJECT_ROOT/app/build.gradle.kts"
if [ ! -f "$GRADLE_CONFIG" ]; then
    echo "ERROR: Authoritative config not found at $GRADLE_CONFIG"
    exit 1
fi

EXPECTED_APP_ID=$(grep -E '^\s*applicationId\s*=' "$GRADLE_CONFIG" | head -n1 | sed -E 's/.*applicationId\s*=\s*"([^"]+)".*/\1/')
EXPECTED_VERSION_CODE=$(grep -E '^\s*versionCode\s*=' "$GRADLE_CONFIG" | head -n1 | sed -E 's/.*versionCode\s*=\s*([0-9]+).*/\1/')
EXPECTED_VERSION_NAME=$(grep -E '^\s*versionName\s*=' "$GRADLE_CONFIG" | head -n1 | sed -E 's/.*versionName\s*=\s*"([^"]+)".*/\1/')

if [ -z "$EXPECTED_APP_ID" ] || [ -z "$EXPECTED_VERSION_CODE" ] || [ -z "$EXPECTED_VERSION_NAME" ]; then
    echo "ERROR: Failed to parse applicationId, versionCode, or versionName from $GRADLE_CONFIG"
    exit 1
fi

echo "Authoritative App Configuration (from app/build.gradle.kts):"
echo "  Application ID : $EXPECTED_APP_ID"
echo "  Version Name   : $EXPECTED_VERSION_NAME"
echo "  Version Code   : $EXPECTED_VERSION_CODE"

# Select build variant: defaults to debug as requested for APK testing, or accepts release
VARIANT="${1:-debug}"
if [ "$VARIANT" = "release" ]; then
    GRADLE_TASK=":app:assembleRelease"
    BUILD_APK="app/build/outputs/apk/release/app-release.apk"
else
    GRADLE_TASK=":app:assembleDebug"
    BUILD_APK="app/build/outputs/apk/debug/app-debug.apk"
fi
echo "Selected Build Variant: $VARIANT ($GRADLE_TASK)"

# Clean and invalidate prior deliverables upfront to prevent copying stale APKs
echo "[0/7] Cleaning previous build deliverables and stale APK outputs..."
rm -f "$PROJECT_ROOT/PDF_Tool.apk"
rm -f "$PROJECT_ROOT/PDF_Tool_Installable.zip"
rm -f "$PROJECT_ROOT/$BUILD_APK"
rm -f "$PROJECT_ROOT"/.PDF_Tool_Installable.zip.tmp.* 2>/dev/null || true

# Locate Gradle binary (prefer system gradle in container, fallback to wrapper)
if command -v gradle >/dev/null 2>&1; then
    GRADLE_BIN="gradle"
elif [ -x "$PROJECT_ROOT/gradlew" ]; then
    GRADLE_BIN="$PROJECT_ROOT/gradlew"
else
    echo "ERROR: Neither gradle nor ./gradlew is installed or executable!"
    exit 1
fi
echo "Using Gradle: $GRADLE_BIN"

# 1. Execute Gradle build from current source
echo "[1/7] Running '$GRADLE_BIN $GRADLE_TASK'..."
set +e
"$GRADLE_BIN" $GRADLE_TASK
GRADLE_EXIT_CODE=$?
set -e

if [ $GRADLE_EXIT_CODE -ne 0 ]; then
    echo "ERROR: Gradle task $GRADLE_TASK failed with exit code $GRADLE_EXIT_CODE!"
    exit $GRADLE_EXIT_CODE
fi
echo "  -> Gradle task completed successfully with exit code 0."

# 2. Locate generated APK and verify nonzero size
if [ ! -f "$BUILD_APK" ]; then
    echo "ERROR: Build output APK not found at $BUILD_APK"
    exit 1
fi

BUILD_APK_SIZE=$(stat -c%s "$BUILD_APK" 2>/dev/null || stat -f%z "$BUILD_APK")
if [ "$BUILD_APK_SIZE" -le 0 ]; then
    echo "ERROR: Built APK is empty ($BUILD_APK_SIZE bytes)!"
    exit 1
fi
echo "[2/7] Located newly built APK: $BUILD_APK ($BUILD_APK_SIZE bytes)"

# Verify APK is a valid ZIP/APK archive
echo "  -> Verifying APK archive structure..."
unzip -t "$BUILD_APK" > /dev/null || {
    echo "ERROR: $BUILD_APK is not a valid zip/apk archive!"
    exit 1
}

BUILD_APK_SHA256=$(sha256sum "$BUILD_APK" | awk '{print $1}')
echo "  -> Build output SHA-256: $BUILD_APK_SHA256"

# Dynamic discovery of Android build tools
find_android_tool() {
    local tool_name="$1"
    if command -v "$tool_name" >/dev/null 2>&1; then
        command -v "$tool_name"
        return 0
    fi
    for base_sdk in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "/opt/android/sdk" "$HOME/Android/Sdk"; do
        if [ -n "$base_sdk" ] && [ -d "$base_sdk/build-tools" ]; then
            local found
            found=$(find "$base_sdk/build-tools" -name "$tool_name" -type f -executable 2>/dev/null | sort -V | tail -n1 || true)
            if [ -n "$found" ] && [ -x "$found" ]; then
                echo "$found"
                return 0
            fi
        fi
    done
    return 1
}

AAPT=$(find_android_tool "aapt" || true)
APKSIGNER=$(find_android_tool "apksigner" || true)

# 3. Verify APK Package Metadata & Signature
echo "[3/7] Inspecting APK metadata & signature..."
if [ -n "$AAPT" ] && [ -x "$AAPT" ]; then
    echo "Using aapt: $AAPT"
    BADGING_OUTPUT=$("$AAPT" dump badging "$BUILD_APK")
    echo "$BADGING_OUTPUT" | grep -E "package: name|versionCode|versionName|sdkVersion|targetSdkVersion"
    
    echo "$BADGING_OUTPUT" | grep -q "name='$EXPECTED_APP_ID'" || {
        echo "ERROR: APK package name does not match expected $EXPECTED_APP_ID"
        exit 1
    }
    echo "$BADGING_OUTPUT" | grep -q "versionCode='$EXPECTED_VERSION_CODE'" || {
        echo "ERROR: APK versionCode does not match expected $EXPECTED_VERSION_CODE"
        exit 1
    }
    echo "$BADGING_OUTPUT" | grep -q "versionName='$EXPECTED_VERSION_NAME'" || {
        echo "ERROR: APK versionName does not match expected $EXPECTED_VERSION_NAME"
        exit 1
    }
    echo "  -> Package metadata verified: $EXPECTED_APP_ID, versionCode=$EXPECTED_VERSION_CODE, versionName=$EXPECTED_VERSION_NAME"
else
    echo "ERROR: aapt tool not found, cannot verify APK badging."
    exit 1
fi

if [ -n "$APKSIGNER" ] && [ -x "$APKSIGNER" ]; then
    echo "Using apksigner: $APKSIGNER"
    SIGN_OUTPUT=$("$APKSIGNER" verify --verbose --print-certs "$BUILD_APK")
    echo "$SIGN_OUTPUT" | grep -E "Verifies|Verified using|Signer #1 certificate DN|Signer #1 certificate SHA-256"
    "$APKSIGNER" verify "$BUILD_APK" || {
        echo "ERROR: APK signature verification failed!"
        exit 1
    }
    echo "  -> Cryptographic signature verified successfully."
else
    echo "ERROR: apksigner tool not found, cannot verify APK signature."
    exit 1
fi

# 4. Copy to root deliverable PDF_Tool.apk and .build-outputs
echo "[4/7] Copying to root deliverable PDF_Tool.apk..."
cp -f "$BUILD_APK" "$PROJECT_ROOT/PDF_Tool.apk"
mkdir -p "$PROJECT_ROOT/.build-outputs"
if [ "$VARIANT" = "release" ]; then
    cp -f "$BUILD_APK" "$PROJECT_ROOT/.build-outputs/app-release.apk"
else
    cp -f "$BUILD_APK" "$PROJECT_ROOT/.build-outputs/app-debug.apk"
fi

ROOT_APK_SIZE=$(stat -c%s "$PROJECT_ROOT/PDF_Tool.apk" 2>/dev/null || stat -f%z "$PROJECT_ROOT/PDF_Tool.apk")
if [ "$ROOT_APK_SIZE" -ne "$BUILD_APK_SIZE" ]; then
    echo "ERROR: Root APK copy size mismatch ($ROOT_APK_SIZE vs $BUILD_APK_SIZE bytes)!"
    exit 1
fi
ROOT_APK_SHA256=$(sha256sum "$PROJECT_ROOT/PDF_Tool.apk" | awk '{print $1}')
if [ "$ROOT_APK_SHA256" != "$BUILD_APK_SHA256" ]; then
    echo "ERROR: Root APK checksum mismatch!"
    exit 1
fi
echo "  -> PDF_Tool.apk created: $ROOT_APK_SIZE bytes, SHA-256: $ROOT_APK_SHA256"

# 5. Package into clean root ZIP atomically: PDF_Tool_Installable.zip
echo "[5/7] Packaging into PDF_Tool_Installable.zip atomically..."
TMP_ZIP="$PROJECT_ROOT/.PDF_Tool_Installable.zip.tmp.$$"
rm -f "$TMP_ZIP"
(cd "$PROJECT_ROOT" && zip -j -9 "$TMP_ZIP" "PDF_Tool.apk")

TMP_ZIP_SIZE=$(stat -c%s "$TMP_ZIP" 2>/dev/null || stat -f%z "$TMP_ZIP")
if [ "$TMP_ZIP_SIZE" -le 0 ]; then
    echo "ERROR: Temporary ZIP is empty ($TMP_ZIP_SIZE bytes)!"
    rm -f "$TMP_ZIP"
    exit 1
fi

mv -f "$TMP_ZIP" "$PROJECT_ROOT/PDF_Tool_Installable.zip"
ZIP_SIZE=$(stat -c%s "$PROJECT_ROOT/PDF_Tool_Installable.zip" 2>/dev/null || stat -f%z "$PROJECT_ROOT/PDF_Tool_Installable.zip")
echo "  -> PDF_Tool_Installable.zip created atomically ($ZIP_SIZE bytes)"

# 6. Verify ZIP integrity, file count, and exact APK extraction
echo "[6/7] Verifying ZIP integrity, entry list, and byte-for-byte extraction..."
unzip -t "$PROJECT_ROOT/PDF_Tool_Installable.zip"

ZIP_ENTRIES=$(unzip -Z -1 "$PROJECT_ROOT/PDF_Tool_Installable.zip")
if [ "$ZIP_ENTRIES" != "PDF_Tool.apk" ]; then
    echo "ERROR: ZIP must contain exactly one root entry 'PDF_Tool.apk', found: $ZIP_ENTRIES"
    exit 1
fi

TEMP_EXTRACT_DIR=$(mktemp -d)
unzip -p "$PROJECT_ROOT/PDF_Tool_Installable.zip" PDF_Tool.apk > "$TEMP_EXTRACT_DIR/extracted.apk"
EXTRACTED_SIZE=$(stat -c%s "$TEMP_EXTRACT_DIR/extracted.apk" 2>/dev/null || stat -f%z "$TEMP_EXTRACT_DIR/extracted.apk")
EXTRACTED_SHA256=$(sha256sum "$TEMP_EXTRACT_DIR/extracted.apk" | awk '{print $1}')

if [ "$EXTRACTED_SIZE" -ne "$BUILD_APK_SIZE" ]; then
    echo "ERROR: Extracted APK size ($EXTRACTED_SIZE) does not match build size ($BUILD_APK_SIZE)!"
    rm -rf "$TEMP_EXTRACT_DIR"
    exit 1
fi

if [ "$EXTRACTED_SHA256" != "$BUILD_APK_SHA256" ]; then
    echo "ERROR: Checksum mismatch! Extracted APK SHA-256 ($EXTRACTED_SHA256) does not match build ($BUILD_APK_SHA256)."
    rm -rf "$TEMP_EXTRACT_DIR"
    exit 1
fi

# Also verify badging and signature on the extracted APK
EXTRACTED_BADGING=$("$AAPT" dump badging "$TEMP_EXTRACT_DIR/extracted.apk")
echo "$EXTRACTED_BADGING" | grep -q "name='$EXPECTED_APP_ID'" || {
    echo "ERROR: Extracted APK applicationId does not match $EXPECTED_APP_ID!"
    rm -rf "$TEMP_EXTRACT_DIR"
    exit 1
}
echo "$EXTRACTED_BADGING" | grep -q "versionCode='$EXPECTED_VERSION_CODE'" || {
    echo "ERROR: Extracted APK versionCode is not $EXPECTED_VERSION_CODE!"
    rm -rf "$TEMP_EXTRACT_DIR"
    exit 1
}
echo "$EXTRACTED_BADGING" | grep -q "versionName='$EXPECTED_VERSION_NAME'" || {
    echo "ERROR: Extracted APK versionName is not $EXPECTED_VERSION_NAME!"
    rm -rf "$TEMP_EXTRACT_DIR"
    exit 1
}

"$APKSIGNER" verify "$TEMP_EXTRACT_DIR/extracted.apk" || {
    echo "ERROR: Extracted APK signature verification failed!"
    rm -rf "$TEMP_EXTRACT_DIR"
    exit 1
}

rm -rf "$TEMP_EXTRACT_DIR"

echo "=========================================================="
echo " [7/7] BUILD & PACKAGING COMPLETED AND VERIFIED!"
echo " 1. Gradle Task      : $GRADLE_TASK"
echo " 2. Build Output APK : $BUILD_APK ($BUILD_APK_SIZE bytes)"
echo " 3. Root Deliverable : $PROJECT_ROOT/PDF_Tool.apk ($ROOT_APK_SIZE bytes)"
echo " 4. Root ZIP Package : $PROJECT_ROOT/PDF_Tool_Installable.zip ($ZIP_SIZE bytes)"
echo " 5. APK in ZIP path  : PDF_Tool.apk ($EXTRACTED_SIZE bytes)"
echo " 6. Application ID   : $EXPECTED_APP_ID"
echo " 7. Version Name     : $EXPECTED_VERSION_NAME"
echo " 8. Version Code     : $EXPECTED_VERSION_CODE"
echo " 9. SHA-256 Checksum : $BUILD_APK_SHA256"
echo "=========================================================="
