#!/bin/bash
set -e
cd "$(dirname "$0")"
AJ=/root/workspace/tools/android-sdk/platforms/android-34/android.jar
FJ=/root/workspace/tools/android-sdk/platforms/android-34/framework.jar
KS=/root/workspace/tools/android-sdk/bin/test.jks
T=$(mktemp -d); trap "rm -rf $T" EXIT
mkdir -p "$T/obj" "$T/gen"
echo "[1/5] javac"
javac -source 8 -target 8 -nowarn -bootclasspath "$AJ" -cp libs/okhttp-3.14.9.jar:libs/okio-1.17.5.jar \
  -d "$T/obj" $(find src -name '*.java')
echo "[2/5] d8 (classes + okhttp + okio)"
d8 --min-api 21 --lib "$AJ" --output "$T" $(find "$T/obj" -name '*.class') libs/okhttp-3.14.9.jar libs/okio-1.17.5.jar
echo "[3/5] aapt2"
aapt2 compile --dir res -o "$T/res.zip"
aapt2 link -o "$T/base.apk" -I "$FJ" --manifest AndroidManifest.xml -R "$T/res.zip" \
  -A assets --java "$T/gen" --min-sdk-version 21 --target-sdk-version 36 --auto-add-overlay
echo "[4/5] add dex"
python3 - "$T/base.apk" "$T/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, 'a') as z:
    z.write(dex, 'classes.dex')
PY
echo "[5/5] align + sign"
zipalign -f 4 "$T/base.apk" "$T/aligned.apk"
if [ ! -f "$KS" ]; then echo "missing $KS"; exit 1; fi
apksigner9 sign --ks "$KS" --ks-pass pass:123456 --key-pass pass:123456 --out testlab.apk "$T/aligned.apk"
apksigner9 verify testlab.apk >/dev/null && echo "OK: testlab.apk"
