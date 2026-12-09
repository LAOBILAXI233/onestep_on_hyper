/*
 * Lens shaders ported from SukiSU Nova manager, commit fa770b1.
 * Source adapted from Kyant0/AndroidLiquidGlass and the compose-miuix-ui example.
 * SPDX-License-Identifier: Apache-2.0
 *
 * VanStep changes: bridge the Compose shader to an Android View backdrop, supply
 * bounded wallpaper-only input, and combine the bottom-bar blur and vibrancy.
 */
package com.hyper.onestep.ui.widget;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Matrix;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.RectF;

@androidx.annotation.RequiresApi(33)
final class SukiSuDockLens {
    private final RuntimeShader backdrop = new RuntimeShader(BACKDROP);
    private final RuntimeShader lens = new RuntimeShader(REFRACTION);
    private final RuntimeShader dispersion = new RuntimeShader(DISPERSION);
    private RuntimeShader combinedBackdrop;
    private final Matrix matrix = new Matrix();

    Shader update(Bitmap bitmap, int viewportWidth, int viewportHeight, float dx, float dy,
                  RectF bounds, float density, boolean pressed) {
        BitmapShader image = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        image.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        matrix.setScale(viewportWidth / (float) bitmap.getWidth(), viewportHeight / (float) bitmap.getHeight());
        matrix.postTranslate(-dx + bounds.left, -dy + bounds.top);
        image.setLocalMatrix(matrix);
        backdrop.setInputShader("wallpaper", image);
        backdrop.setFloatUniform("blurStep", 4f * density * .58f);
        return configure(backdrop, bounds, density, pressed ? 1f : 0f, false);
    }

    Shader updateSelection(Bitmap wallpaper, int sourceWidth, int sourceHeight, int dx, int dy,
                           Bitmap icons, int iconLeft, int iconWidth, int rowHeight,
                           RectF bounds, float density, float press) {
        BitmapShader wallpaperShader = new BitmapShader(wallpaper, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        wallpaperShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        matrix.setScale(sourceWidth / (float) wallpaper.getWidth(), sourceHeight / (float) wallpaper.getHeight());
        matrix.postTranslate(-dx, -dy);
        wallpaperShader.setLocalMatrix(matrix);
        backdrop.setInputShader("wallpaper", wallpaperShader);
        backdrop.setFloatUniform("blurStep", 4f * density * .58f);

        BitmapShader iconShader = new BitmapShader(icons, Shader.TileMode.DECAL, Shader.TileMode.DECAL);
        iconShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        matrix.setScale(iconWidth / (float) icons.getWidth(), rowHeight / (float) icons.getHeight());
        matrix.postTranslate(iconLeft, 0f);
        iconShader.setLocalMatrix(matrix);
        if (combinedBackdrop == null) combinedBackdrop = new RuntimeShader(COMBINED_BACKDROP);
        combinedBackdrop.setInputShader("base", backdrop);
        combinedBackdrop.setInputShader("icons", iconShader);
        return configure(combinedBackdrop, bounds, density, press, true);
    }

    private Shader configure(Shader input, RectF bounds, float density, float press, boolean selector) {
        boolean pressed = press > .02f;
        RuntimeShader program = pressed ? dispersion : lens;
        program.setInputShader("content", input);
        program.setFloatUniform("size", bounds.width(), bounds.height());
        program.setFloatUniform("offset", -bounds.left, -bounds.top);
        float radius = Math.min(bounds.width(), bounds.height()) * .5f;
        program.setFloatUniform("cornerRadii", radius, radius, radius, radius);
        float refractionHeight = selector ? 4f + 6f * press : pressed ? 10f : 24f;
        float refractionAmount = selector ? 2f + 12f * press : pressed ? 14f : 24f;
        program.setFloatUniform("refractionHeight", Math.min(radius, refractionHeight * density));
        program.setFloatUniform("refractionAmount", -Math.min(radius, refractionAmount * density));
        program.setFloatUniform("depthEffect", selector ? press : pressed ? 1f : 0f);
        if (pressed) program.setFloatUniform("chromaticAberration", selector ? .5f * press : .5f);
        return program;
    }

    private static final String COMBINED_BACKDROP = """
            uniform shader base;
            uniform shader icons;
            half4 main(float2 p) {
                half4 foreground = icons.eval(p);
                return foreground + base.eval(p) * (1.0 - foreground.a);
            }
            """;

    private static final String BACKDROP = """
            uniform shader wallpaper;
            uniform float blurStep;
            half4 main(float2 p) {
                float2 x = float2(blurStep, 0.0);
                float2 y = float2(0.0, blurStep);
                half4 c = wallpaper.eval(p) * 0.25;
                c += (wallpaper.eval(p + x) + wallpaper.eval(p - x)
                    + wallpaper.eval(p + y) + wallpaper.eval(p - y)) * 0.125;
                c += (wallpaper.eval(p + x + y) + wallpaper.eval(p + x - y)
                    + wallpaper.eval(p - x + y) + wallpaper.eval(p - x - y)) * 0.0625;
                half luma = dot(c.rgb, half3(0.2126, 0.7152, 0.0722));
                return half4(clamp(mix(half3(luma), c.rgb, 1.5), 0.0, c.a), c.a);
            }
            """;

    private static final String REFRACTION = """
            uniform shader content;

            uniform float2 size;
            uniform float2 offset;
            uniform float4 cornerRadii;
            uniform float refractionHeight;
            uniform float refractionAmount;
            uniform float depthEffect;

            float radiusAt(float2 coord, float4 radii) {
                if (coord.x >= 0.0) {
                    if (coord.y <= 0.0) return radii.y;
                    else return radii.z;
                } else {
                    if (coord.y <= 0.0) return radii.x;
                    else return radii.w;
                }
            }

            float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
                float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
                float outside = length(max(cornerCoord, 0.0)) - radius;
                float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
                return outside + inside;
            }

            float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
                float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
                if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
                    return sign(coord) * normalize(max(cornerCoord, 0.0));
                } else {
                    float gradX = step(cornerCoord.y, cornerCoord.x);
                    return sign(coord) * float2(gradX, 1.0 - gradX);
                }
            }

            float circleMap(float x) {
                return 1.0 - sqrt(1.0 - x * x);
            }

            half4 main(float2 coord) {
                float2 halfSize = size * 0.5;
                float2 centeredCoord = (coord + offset) - halfSize;
                float radius = radiusAt(centeredCoord, cornerRadii);

                float sd = sdRoundedRect(centeredCoord, halfSize, radius);
                if (-sd >= refractionHeight) {
                    return content.eval(coord);
                }
                sd = min(sd, 0.0);

                float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
                float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
                float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));

                float2 refractedCoord = coord + d * grad;
                return content.eval(refractedCoord);
            }
            """;

    private static final String DISPERSION = """
            uniform shader content;

            uniform float2 size;
            uniform float2 offset;
            uniform float4 cornerRadii;
            uniform float refractionHeight;
            uniform float refractionAmount;
            uniform float depthEffect;
            uniform float chromaticAberration;

            float radiusAt(float2 coord, float4 radii) {
                if (coord.x >= 0.0) {
                    if (coord.y <= 0.0) return radii.y;
                    else return radii.z;
                } else {
                    if (coord.y <= 0.0) return radii.x;
                    else return radii.w;
                }
            }

            float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
                float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
                float outside = length(max(cornerCoord, 0.0)) - radius;
                float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
                return outside + inside;
            }

            float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
                float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
                if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
                    return sign(coord) * normalize(max(cornerCoord, 0.0));
                } else {
                    float gradX = step(cornerCoord.y, cornerCoord.x);
                    return sign(coord) * float2(gradX, 1.0 - gradX);
                }
            }

            float circleMap(float x) {
                return 1.0 - sqrt(1.0 - x * x);
            }

            half4 main(float2 coord) {
                float2 halfSize = size * 0.5;
                float2 centeredCoord = (coord + offset) - halfSize;
                float radius = radiusAt(centeredCoord, cornerRadii);

                float sd = sdRoundedRect(centeredCoord, halfSize, radius);
                if (-sd >= refractionHeight) {
                    return content.eval(coord);
                }
                sd = min(sd, 0.0);

                float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
                float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
                float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));

                float2 refractedCoord = coord + d * grad;
                float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));
                float2 dispersedCoord = d * grad * dispersionIntensity;

                half4 color = half4(0.0);

                half4 red = content.eval(refractedCoord + dispersedCoord);
                color.r += red.r / 3.5;
                color.a += red.a / 7.0;

                half4 orange = content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0));
                color.r += orange.r / 3.5;
                color.g += orange.g / 7.0;
                color.a += orange.a / 7.0;

                half4 yellow = content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0));
                color.r += yellow.r / 3.5;
                color.g += yellow.g / 3.5;
                color.a += yellow.a / 7.0;

                half4 green = content.eval(refractedCoord);
                color.g += green.g / 3.5;
                color.a += green.a / 7.0;

                half4 cyan = content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0));
                color.g += cyan.g / 3.5;
                color.b += cyan.b / 3.0;
                color.a += cyan.a / 7.0;

                half4 blue = content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0));
                color.b += blue.b / 3.0;
                color.a += blue.a / 7.0;

                half4 purple = content.eval(refractedCoord - dispersedCoord);
                color.r += purple.r / 7.0;
                color.b += purple.b / 3.0;
                color.a += purple.a / 7.0;

                return color;
            }
            """;
}
