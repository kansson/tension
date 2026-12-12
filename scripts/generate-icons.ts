// Writes the app's icons from `assets/icon.svg`, run as `vp run icons:generate`:
//
// - `icon.png`: the launcher icon, flattened on its background.
// - `android-icon-foreground.png` and `android-icon-monochrome.png`: the adaptive icon's layers.
// - `splash-icon.xml`: Android's animated splash icon (expo-splash-screen's `drawable` in
//   app.config.ts), the dumbbell turning and growing into place on the icon's background.
import { mkdir, readFile, writeFile } from 'node:fs/promises'
import sharp from 'sharp'

const directory = new URL('../assets/images/', import.meta.url)

await mkdir(directory, { recursive: true })

const mark = await readFile(new URL('../assets/icon.svg', import.meta.url), 'utf8')

// The rounded background square gives the launcher colour; the rest is the symbol.
const background = /<rect[^>]*fill="([^"]+)"/u.exec(mark)?.[1] ?? '#000000'

const symbol = mark.replaceAll(/<svg[^>]*>|<\/svg>|<rect[^>]*\/>/gu, '').trim()

const symbolPath = /<path[^>]*\bd="([^"]+)"/u.exec(symbol)?.[1]

const symbolFill = /<path[^>]*\bfill="([^"]+)"/u.exec(symbol)?.[1] ?? '#ffffff'

if (!symbolPath) throw new Error('assets/icon.svg has no symbol path')

const foreground = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108"><g transform="translate(22 22)">${symbol}</g></svg>`

const monochrome = foreground.replaceAll(/#[0-9a-f]{3,8}\b/giu, '#ffffff')

for (const [name, svg] of [
  ['icon', mark],
  ['android-icon-foreground', foreground],
  ['android-icon-monochrome', monochrome],
] as const) {
  const asset = sharp(Buffer.from(svg)).resize(1024, 1024)

  if (name === 'icon') asset.flatten({ background })
  await asset.png().toFile(new URL(`${name}.png`, directory).pathname)
}

// The splash icon is 288 dp, of which Android 12 and later show the middle 192 dp in a circle, as
// a launcher shows the middle 72 of an adaptive icon's 108 dp. The symbol is half that circle's
// width, as on the launcher. Its path is a Material Symbol on a 960 grid.
const size = 288

const centre = size / 2

const circle = 96

const symbolScale = circle / 960

/** Where the dumbbell starts: a quarter turn back and at 60% of its size, easing to rest. */
const turnFrom = -90

const growFrom = 0.6

const animator = (
  property: string,
  from: number,
  to: number,
  duration: number,
  interpolator: string,
) =>
  `<objectAnimator android:duration="${duration}" android:interpolator="@android:interpolator/${interpolator}" android:propertyName="${property}" android:valueFrom="${from}" android:valueTo="${to}" android:valueType="floatType" />`

// Drawn at rest, as phones before Android 12 show it without the animation, and on a circle
// rather than the whole square, so those phones show the icon's shape too.
const splash = `<?xml version="1.0" encoding="utf-8"?>
<!-- Written by scripts/generate-icons.ts from assets/icon.svg: do not edit. -->
<animated-vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt">
  <aapt:attr name="android:drawable">
    <vector android:width="${size}dp" android:height="${size}dp" android:viewportWidth="${size}" android:viewportHeight="${size}">
      <path android:pathData="M${centre - circle},${centre} a${circle},${circle} 0 1,0 ${2 * circle},0 a${circle},${circle} 0 1,0 ${-2 * circle},0 z" android:fillColor="${background}" />
      <group android:name="mark" android:pivotX="${centre}" android:pivotY="${centre}">
        <group android:translateX="${centre - 480 * symbolScale}" android:translateY="${centre - 480 * symbolScale}" android:scaleX="${symbolScale}" android:scaleY="${symbolScale}">
          <path android:name="symbol" android:pathData="${symbolPath}" android:fillColor="${symbolFill}" />
        </group>
      </group>
    </vector>
  </aapt:attr>
  <target android:name="mark">
    <aapt:attr name="android:animation">
      <set>
        ${animator('rotation', turnFrom, 0, 600, 'fast_out_slow_in')}
        ${animator('scaleX', growFrom, 1, 600, 'fast_out_slow_in')}
        ${animator('scaleY', growFrom, 1, 600, 'fast_out_slow_in')}
      </set>
    </aapt:attr>
  </target>
  <target android:name="symbol">
    <aapt:attr name="android:animation">
      ${animator('fillAlpha', 0, 1, 200, 'linear_out_slow_in')}
    </aapt:attr>
  </target>
</animated-vector>
`

await writeFile(new URL('splash-icon.xml', directory), splash)
