#!/bin/bash
# Compila Informe Patera (APK) sin Android Studio. Uso: ANDROID_HOME=/ruta/sdk ./build.sh /ruta/Informe-Pateras-main
set -e
WEB="${1:?Indica la carpeta de la app web (Informe-Pateras-main)}"
WEB="$(cd "$WEB" && pwd)"
SDK="${ANDROID_HOME:?Define ANDROID_HOME}"
BT="$SDK/build-tools/35.0.0"; JAR="$SDK/platforms/android-35/android.jar"
cd "$(dirname "$0")"; rm -rf build; mkdir -p build/res build/classes build/assets/www build/dex
# App web dentro del APK
cp "$WEB/index.html" "$WEB/jszip.min.js" "$WEB/manifest.webmanifest" build/assets/www/
cp -r "$WEB/icons" build/assets/www/
# Recursos y manifiesto
"$BT/aapt2" compile --dir res -o build/res/res.zip
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -A build/assets -o build/base.apk build/res/res.zip --min-sdk-version 29 --target-sdk-version 35 --version-code "${VERSION_CODE:-1}" --version-name "${VERSION_NAME:-1.0}" --replace-version
# Código Java -> dex
javac -nowarn -Xlint:-options -source 8 -target 8 -bootclasspath "$JAR:$BT/core-lambda-stubs.jar" -d build/classes $(find src -name '*.java')
"$BT/d8" --release --min-api 29 --lib "$JAR" --output build/dex $(find build/classes -name '*.class')
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk
# Firma (la misma clave siempre, para poder actualizar sin desinstalar)
[ -f informe-patera.keystore ] || keytool -genkeypair -keystore informe-patera.keystore -alias informepatera -keyalg RSA -keysize 2048 -validity 10000 -storepass "${KS_PASS:-informepatera}" -keypass "${KS_PASS:-informepatera}" -dname "CN=Informe Patera, O=Informe Patera, C=ES"
"$BT/apksigner" sign --ks informe-patera.keystore --ks-key-alias informepatera --ks-pass pass:"${KS_PASS:-informepatera}" --out InformePatera.apk build/aligned.apk
"$BT/apksigner" verify InformePatera.apk && echo "OK -> $(pwd)/InformePatera.apk"
