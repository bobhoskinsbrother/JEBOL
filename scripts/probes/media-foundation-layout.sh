#!/usr/bin/env bash
# Prints the Media Foundation GUIDs, constants and COM vtable slots that
# MediaFoundationCamera uses, read from mingw-w64's copy of the Windows SDK
# headers, which apt downloads without installing. Its output is
# media-foundation-layout.txt beside it.
#
#   scripts/probes/media-foundation-layout.sh > scripts/probes/media-foundation-layout.txt

set -euo pipefail

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
(cd "$work" && apt-get download mingw-w64-common >/dev/null 2>&1)
dpkg-deb -x "$work"/mingw-w64-common_*.deb "$work/x"
include="$work/x/usr/share/mingw-w64/include"

echo "mingw-w64-common $(dpkg-deb -f "$work"/mingw-w64-common_*.deb Version)"
echo
echo "== GUIDs"
grep -hE "(MF_DEVSOURCE_ATTRIBUTE_SOURCE_TYPE|MF_DEVSOURCE_ATTRIBUTE_SOURCE_TYPE_VIDCAP_GUID|MF_DEVSOURCE_ATTRIBUTE_FRIENDLY_NAME|MF_SOURCE_READER_ENABLE_VIDEO_PROCESSING|MF_SOURCE_READER_ENABLE_ADVANCED_VIDEO_PROCESSING|MF_MT_MAJOR_TYPE|MF_MT_SUBTYPE|MF_MT_FRAME_SIZE|MF_MT_FRAME_RATE|MF_MT_DEFAULT_STRIDE|MFMediaType_Video), *0x" \
    "$include"/mf*.h | sed 's/^ *//' | sort -u
grep -hE "DEFINE_GUID\(IID_(IMFMediaSource|IMFSourceReader)," "$include"/*.h
echo
echo "== constants"
grep -hE "define (MF_SDK_VERSION|MF_API_VERSION|MF_VERSION|MFSTARTUP_FULL)|MFVideoFormat_RGB32|MF_SOURCE_READER_FIRST_VIDEO_STREAM =|MF_SOURCE_READERF_ENDOFSTREAM =|MF_SOURCE_READERF_ERROR =|D3DFMT_X8R8G8B8 =" \
    "$include"/mfapi.h "$include"/mfreadwrite.h "$include"/d3d9types.h | sed 's/^ *//'
echo
echo "== failures"
grep -hE "define (MF_E_NO_MORE_TYPES|MF_E_ATTRIBUTENOTFOUND|MF_E_NOT_FOUND|MF_E_HW_MFT_FAILED_START_STREAMING|MF_E_VIDEO_RECORDING_DEVICE_INVALIDATED|MF_E_VIDEO_RECORDING_DEVICE_LOCKED) " \
    "$include"/mferror.h | sed 's/^ *//'
echo
echo "== vtable slots"
for interface in IMFAttributes IMFActivate IMFMediaType IMFSourceReader IMFSample IMFMediaBuffer IMFMediaSource; do
    printf '%s:' "$interface"
    awk "/typedef struct ${interface}Vtbl \{/,/\} ${interface}Vtbl;/" \
        "$include"/mfobjects.h "$include"/mfidl.h "$include"/mfreadwrite.h \
        | grep -oE "\(STDMETHODCALLTYPE \*[A-Za-z0-9_]+\)" | sed 's/.*\*//;s/)//' \
        | awk '{printf " %d %s", NR-1, $0}'
    echo
done
