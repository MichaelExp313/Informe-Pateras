#!/bin/bash
# Regenera todos los PNG de iconos (web y Android) a partir de los SVG.
# Requiere rsvg-convert (paquete librsvg2-bin). Uso: ./generar_iconos.sh
set -e; cd "$(dirname "$0")"
for s in 192 512; do
  rsvg-convert -w $s -h $s icons/icon.svg -o icons/icon-$s.png
  rsvg-convert -w $s -h $s icons/icon-maskable.svg -o icons/icon-maskable-$s.png
done
rsvg-convert -w 180 -h 180 icons/icon-maskable.svg -o icons/apple-touch-icon.png
# Android: icono clásico (ic_launcher) y capa delantera del icono adaptable (ic_frente, 108dp)
for d in "mdpi 48 108" "hdpi 72 162" "xhdpi 96 216" "xxhdpi 144 324" "xxxhdpi 192 432"; do set -- $d
  mkdir -p android/res/mipmap-$1
  rsvg-convert -w $2 -h $2 icons/icon.svg -o android/res/mipmap-$1/ic_launcher.png
  rsvg-convert -w $3 -h $3 android/frente.svg -o android/res/mipmap-$1/ic_frente.png
done
echo "Iconos regenerados."
