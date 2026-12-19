#!/usr/bin/env bash
set -euo pipefail

if [ -z "${JEBOL_WORK:-}" ]; then
    echo "this project is built by the packageIos task of jebol-devtools, which says where its app is" >&2
    exit 1
fi

frameworks="$TARGET_BUILD_DIR/$FRAMEWORKS_FOLDER_PATH"
resources="$TARGET_BUILD_DIR/$UNLOCALIZED_RESOURCES_FOLDER_PATH"

mkdir -p "$frameworks"
rm -rf "$frameworks/JebolRuntime.framework" "$resources/jebol-app"
ditto "$JEBOL_WORK/runtime/$PLATFORM_NAME/JebolRuntime.framework" "$frameworks/JebolRuntime.framework"
ditto "$JEBOL_WORK/jebol-app" "$resources/jebol-app"
ditto "$JEBOL_WORK/icons" "$resources"

if [ "${CODE_SIGNING_ALLOWED:-NO}" = YES ] && [ -n "${EXPANDED_CODE_SIGN_IDENTITY:-}" ]; then
    codesign --force --sign "$EXPANDED_CODE_SIGN_IDENTITY" --timestamp=none "$frameworks/JebolRuntime.framework"
fi
