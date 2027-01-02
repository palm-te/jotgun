#!/usr/bin/env bash
# Disposable CI emulator only. Refuse to seed data on an existing installation.
set -euo pipefail
pkg=th.co.harngun
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
if adb shell pm path "$pkg" | grep -q package:; then exit 1; fi
adb install /tmp/JotGun-0.10.4.apk
adb shell run-as "$pkg" mkdir -p shared_prefs
adb shell -T "run-as $pkg sh -c 'cat > shared_prefs/ledger.xml'" <<'XML'
<map>
<boolean name="namedV4" value="true"/>
<string name="names">["Ann","Bob"]</string>
<string name="member">Ann</string>
<string name="categories">Travel</string>
<string name="out-upgrade01">{"id":"upgrade01","date":"2026-12-22","description":"Trip","type":"expense","amount":"12.50","paid_by":"Ann","split":"Ann,Bob","source":"App","status":"active","payment_method":"เงินสด","category":"Travel","bank":"","note":"","version":""}</string>
<string name="recurring_rules">[{"id":"old-rule","enabled":false}]</string>
<string name="photo-test">{"photo":"photo-test","date":"2026-12-22","amount":"15.00","bank":"SCB"}</string>
</map>
XML
adb shell am start -W -n "$pkg/.Main"
adb shell am force-stop "$pkg"
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w "$pkg.test/$pkg.RepositoryInstrumentation" | tee /tmp/jotgun-android.log
grep -q 'result=JOTGUN_ANDROID_OK' /tmp/jotgun-android.log
