#!/bin/bash
set -euo pipefail
out="${1:-$PWD/artifacts}"
mkdir -p "$out"
tmp=$(mktemp -d)
for sdk in iphoneos iphonesimulator; do
  suffix=""
  if [ "$sdk" = iphonesimulator ]; then suffix="-simulator"; fi
  framework="$tmp/$sdk/VibeMarket.framework"
  modules="$framework/Modules/VibeMarket.swiftmodule"
  mkdir -p "$modules"
  triple="arm64-apple-ios$suffix"
  xcrun --sdk "$sdk" swiftc -sdk "$(xcrun --sdk "$sdk" --show-sdk-path)" \
    -target "arm64-apple-ios15.0$suffix" -swift-version 5 -O -enable-library-evolution -emit-library -static \
    -module-name VibeMarket -emit-module -emit-module-path "$modules/$triple.swiftmodule" \
    -emit-module-interface-path "$modules/$triple.swiftinterface" \
    Sources/VibeMarket/*.swift -o "$framework/VibeMarket"
  cat > "$framework/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<plist version="1.0"><dict>
<key>CFBundleExecutable</key><string>VibeMarket</string>
<key>CFBundleIdentifier</key><string>de.pheise.vibemarket.sdk</string>
<key>CFBundlePackageType</key><string>FMWK</string>
<key>CFBundleVersion</key><string>1</string>
<key>CFBundleShortVersionString</key><string>0.6.0</string>
<key>MinimumOSVersion</key><string>15.0</string>
</dict></plist>
PLIST
done
xcodebuild -create-xcframework -framework "$tmp/iphoneos/VibeMarket.framework" \
 -framework "$tmp/iphonesimulator/VibeMarket.framework" -output "$tmp/VibeMarket.xcframework"
echo 'import VibeMarket
let sample = Activity.run(meters: 5000, seconds: 1500, day: "2026-06-30")' > "$tmp/check.swift"
xcrun --sdk iphonesimulator swiftc -sdk "$(xcrun --sdk iphonesimulator --show-sdk-path)" \
 -target arm64-apple-ios15.0-simulator -F "$tmp/VibeMarket.xcframework/ios-arm64-simulator" \
 -framework VibeMarket "$tmp/check.swift" -o "$tmp/check"
ditto -c -k --keepParent "$tmp/VibeMarket.xcframework" "$out/VibeMarket.xcframework.zip"
