# Third-Party Notices

## Lucide Icons

VanStep adapts Lucide icons for the vector drawables in
`res/drawable/ic_lucide_*.xml` and `res/drawable/ic_media_*.xml`.

Copyright (c) 2022 Lucide Contributors

ISC License

Permission to use, copy, modify, and/or distribute this software for any
purpose with or without fee is hereby granted, provided that the above
copyright notice and this permission notice appear in all copies.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES WITH
REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF MERCHANTABILITY
AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR ANY SPECIAL, DIRECT,
INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES WHATSOEVER RESULTING FROM
LOSS OF USE, DATA OR PROFITS, WHETHER IN AN ACTION OF CONTRACT, NEGLIGENCE OR
OTHER TORTIOUS ACTION, ARISING OUT OF OR IN CONNECTION WITH THE USE OR
PERFORMANCE OF THIS SOFTWARE.

## Material Icons

VanStep uses AndroidX Compose Material Icons 1.7.8 for the Android vector
drawables in `app/src/main/res/drawable/ic_van_*.xml`. These icons are licensed
under the Apache License, Version 2.0.

## SukiSU Nova manager: liquid-glass lens

VanStep ports the SukiSU Nova manager bottom bar's lens and dispersion shaders
at commit `fa770b1f0f3069a19a5e46a4389e6b32a11efb46`, from
[SukiSU's Lens.kt](https://git.zako.shirkneko.top:20004/shirkneko/SukiSU/src/commit/fa770b1f0f3069a19a5e46a4389e6b32a11efb46/manager/app/src/main/java/com/sukisu/nova/ui/component/liquid/Lens.kt).
The source identifies [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)
and the compose-miuix-ui example as its upstream and marks the adaptation
Apache-2.0. VanStep adapts the Compose effect to an Android View and uses only
its own workspace wallpaper for the blur/refraction input.
The Apache License 2.0 text is included in VanStep's open-source licenses screen.
