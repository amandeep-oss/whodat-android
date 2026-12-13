# App icon asset regeneration

## Color launcher icon

Edit `app/src/main/res/drawable/ic_launcher_foreground.xml` directly.
The adaptive launcher uses this vector at all densities over the green
`ic_launcher_background` drawable. Keep the original `images/flat-icon.webp`
as a visual reference.

The 600-unit-wide jersey fits into a 157 × 146 area on a 324 × 324 viewport,
matching the previous xxhdpi asset at about 48.5% width and a 2% downward
offset. Keep the same group transform when adjusting the paths.

## Monochrome vector drawable generation

Source SVG:
- `images/monochrome-icon.svg`

Output target:
- `app/src/main/res/drawable/ic_launcher_monochrome.xml`

The SVG uses the same 600 × 600 viewport as the Android drawable. The jersey
already includes the 48.5% sizing and 2% downward offset. Copy the SVG path's
`d` value directly to `android:pathData` without adding a transform. Keep
`fill-rule="evenodd"` in the SVG and `android:fillType="evenOdd"` in the
drawable so the 7 stays transparent when Android tints the jersey.

## Play Store icon exports (3D)

Source image:
- `images/3d-icon.webp`
Optional override:
- `images/play-store.override.webp` (if present, use this directly as `images/play-store.webp` with no padding, background, or resizing; only apply rounding for the rounded variant)

Output targets:
- `images/play-store.webp`
- `images/play-store-rounded.webp`

Rules:
- Canvas: 512x512.
- Background color: `@color/ic_launcher_background` (`#55A658`).
- Padding: 10% on all sides (icon art is 80% of canvas, rounded to nearest pixel).
- Rounded variant: 20% corner radius with antialiasing.
- Output: WebP, lossless, highest compression.
- Override rule: if `images/play-store.override.webp` exists, do not add any border or padding and do not resize; use it as-is for `images/play-store.webp`, then only round it for `images/play-store-rounded.webp`.

Regenerate (requires ImageMagick):

```bash
size=512
bg="#55A658"
inner=410 # 80% of 512 rounded to nearest pixel

# Square play-store icon
src="images/3d-icon.webp"
if [ -f images/play-store.override.webp ]; then
  # Use override directly without resizing/padding/background.
  cp images/play-store.override.webp images/play-store.webp
else
  magick -size ${size}x${size} xc:"$bg" \
    \( "$src" -filter Lanczos -resize ${inner}x${inner} \) \
    -gravity center -composite \
    -define webp:lossless=true -define webp:method=6 \
    images/play-store.webp
fi

# Rounded variant (20% radius, antialiased via high-res mask)
magick images/play-store.webp \
  \( -size 4096x4096 xc:none -fill white -antialias \
     -draw "roundrectangle 0,0 4096,4096 819,819" \
     -filter Lanczos -resize ${size}x${size} \) \
  -alpha set -compose DstIn -composite \
  -define webp:lossless=true -define webp:method=6 \
  images/play-store-rounded.webp
```
