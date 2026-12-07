package com.vaipookie.tvremote;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.util.TypedValue;

import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Native Android backdrop renderer + blurred glass shader provider.
 * Uses Android 13+ AGSL RuntimeShader for edge lens refraction and
 * pixel-aligned blurred backdrop sampling across API 26-34+.
 */
public final class LiquidGlassEngine {

    public interface SurfaceListener {
        void onBackdropUpdated();
    }

    // AGSL shader for optical edge refraction, chromatic dispersion + specular fresnel rim (API 33+)
    private static final String LIQUID_GLASS_AGSL =
            "uniform shader backdrop;\n" +
            "uniform float2 size;\n" +
            "uniform float radius;\n" +
            "uniform float refractPx;\n" +
            "uniform float4 tintColor;\n" +
            "float sdRoundRect(float2 p, float2 halfSize, float r) {\n" +
            "  float2 q = abs(p) - halfSize + float2(r);\n" +
            "  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;\n" +
            "}\n" +
            "half4 main(float2 fragCoord) {\n" +
            "  float2 halfSize = size * 0.5;\n" +
            "  float2 p = fragCoord - halfSize;\n" +
            "  float r = min(radius, min(halfSize.x, halfSize.y));\n" +
            "  float d = sdRoundRect(p, halfSize, r);\n" +
            "  float rimZone = smoothstep(-28.0, 0.0, d);\n" +
            "  float2 dir = length(p) > 0.001 ? normalize(p) : float2(0.0);\n" +
            "  float2 samplePos = fragCoord - dir * (rimZone * refractPx);\n" +
            "  float2 disp = dir * (rimZone * refractPx * 0.22);\n" +
            "  half4 bgR = backdrop.eval(samplePos + disp);\n" +
            "  half4 bgG = backdrop.eval(samplePos);\n" +
            "  half4 bgB = backdrop.eval(samplePos - disp);\n" +
            "  half3 bg = half3(bgR.r, bgG.g, bgB.b);\n" +
            "  half3 tinted = mix(bg, half3(tintColor.rgb), half(tintColor.a));\n" +
            "  float diag = clamp(0.5 - 0.5 * (p.x / max(halfSize.x, 1.0) * 0.7 + p.y / max(halfSize.y, 1.0) * 0.7), 0.0, 1.0);\n" +
            "  float topGlow = clamp(1.0 - (fragCoord.y / max(size.y, 1.0)) * 2.2, 0.0, 1.0) * 0.06;\n" +
            "  float edgeSheen = smoothstep(-4.0, -0.4, d) * (0.10 + 0.22 * diag);\n" +
            "  tinted += half3(edgeSheen + topGlow);\n" +
            "  return half4(tinted, 1.0);\n" +
            "}\n";

    private final Context context;
    private final List<WeakReference<SurfaceListener>> listeners = new ArrayList<>();

    private Bitmap sharpBackdrop;
    private Bitmap blurredBackdrop;
    private BitmapShader blurredShader;
    private int backdropW = 0;
    private int backdropH = 0;
    private float scaleFactor = 1f;

    private JSONObject bgConfig = new JSONObject();
    private byte[] uploadedImageBytes;
    private int uploadedVersion = -1;
    private Bitmap decodedPhoto;

    private String glassStyle = "frosted"; // frosted | glassy | jelly
    private String navBloom = "white";     // white | accent | off
    private String tvStatus = "disconnected";
    private String currentApp = "";

    private RuntimeShader cachedGlassShader;
    private boolean shaderCompileFailed = false;
    private final Matrix shaderMatrix = new Matrix();
    private final RectF glassRect = new RectF();
    private final RectF rimRect = new RectF();
    private final Path clipPath = new Path();
    private final Path rimPath = new Path();
    private final Paint glassPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fallbackBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public LiquidGlassEngine(Context context) {
        this.context = context.getApplicationContext();
    }

    public float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, context.getResources().getDisplayMetrics());
    }

    public void addListener(SurfaceListener l) {
        listeners.add(new WeakReference<>(l));
    }

    public void setGlassStyle(String style, String bloom) {
        this.glassStyle = ("glassy".equals(style) || "jelly".equals(style)) ? style : "frosted";
        this.navBloom = ("accent".equals(bloom) || "off".equals(bloom)) ? bloom : "white";
        notifyListeners();
    }

    public String getGlassStyle() {
        return glassStyle;
    }

    public String getNavBloom() {
        return navBloom;
    }

    public void updateState(JSONObject bg, byte[] uploadBytes, String status, String appPkg) {
        if (bg != null) this.bgConfig = bg;
        int ver = bg != null ? bg.optInt("upload_version", 0) : 0;
        if (uploadBytes != null && ver != uploadedVersion) {
            this.uploadedImageBytes = uploadBytes;
            this.uploadedVersion = ver;
            this.decodedPhoto = BitmapFactory.decodeByteArray(uploadBytes, 0, uploadBytes.length);
        } else if (uploadBytes == null) {
            this.uploadedImageBytes = null;
            this.decodedPhoto = null;
        }
        this.tvStatus = status != null ? status : "disconnected";
        this.currentApp = appPkg != null ? appPkg : "";
        rebuildBitmaps();
    }

    public void updateTvAura(String status, String appPkg) {
        String s = status != null ? status : "disconnected";
        String a = appPkg != null ? appPkg : "";
        if (s.equals(this.tvStatus) && a.equals(this.currentApp)) return;
        this.tvStatus = s;
        this.currentApp = a;
        if ("ambient".equals(bgConfig.optString("mode", "ambient"))) {
            rebuildBitmaps();
        }
    }

    public void onViewportSizeChanged(int w, int h) {
        if (w <= 0 || h <= 0) return;
        if (w == backdropW && h == backdropH && sharpBackdrop != null) return;
        backdropW = w;
        backdropH = h;
        rebuildBitmaps();
    }

    public Bitmap getSharpBackdrop() {
        return sharpBackdrop;
    }

    public void drawGlassSurface(
            Canvas canvas,
            float width,
            float height,
            float radiusPx,
            int winX,
            int winY,
            float tintAlphaBoost,
            boolean activeAccent
    ) {
        if (width <= 0 || height <= 0) return;

        int fillColor;
        float tintAlpha;
        if ("glassy".equals(glassStyle)) {
            fillColor = Color.rgb(225, 240, 255);
            tintAlpha = 0.08f + tintAlphaBoost;
        } else if ("jelly".equals(glassStyle)) {
            fillColor = Color.rgb(34, 36, 44);
            tintAlpha = 0.58f + tintAlphaBoost * 0.5f;
        } else {
            fillColor = Color.rgb(210, 228, 255);
            tintAlpha = 0.11f + tintAlphaBoost;
        }
        if (activeAccent) {
            fillColor = Color.rgb(120, 210, 255);
            tintAlpha = Math.max(tintAlpha, 0.20f);
        }

        glassRect.set(0, 0, width, height);
        addSquirclePath(clipPath, glassRect, radiusPx);

        int save = canvas.save();
        canvas.clipPath(clipPath);

        if (blurredShader != null && blurredBackdrop != null) {
            shaderMatrix.setScale(scaleFactor, scaleFactor);
            shaderMatrix.postTranslate(-winX, -winY);
            blurredShader.setLocalMatrix(shaderMatrix);

            if (Build.VERSION.SDK_INT >= 33 && !shaderCompileFailed) {
                try {
                    if (cachedGlassShader == null) {
                        cachedGlassShader = new RuntimeShader(LIQUID_GLASS_AGSL);
                    }
                    cachedGlassShader.setInputShader("backdrop", blurredShader);
                    cachedGlassShader.setFloatUniform("size", width, height);
                    cachedGlassShader.setFloatUniform("radius", radiusPx);
                    float refract = "glassy".equals(glassStyle) ? dp(8.5f) : "jelly".equals(glassStyle) ? dp(4.5f) : dp(6.0f);
                    cachedGlassShader.setFloatUniform("refractPx", refract);
                    cachedGlassShader.setFloatUniform(
                            "tintColor",
                            Color.red(fillColor) / 255f,
                            Color.green(fillColor) / 255f,
                            Color.blue(fillColor) / 255f,
                            Math.min(0.85f, tintAlpha)
                    );
                    glassPaint.setShader(cachedGlassShader);
                    canvas.drawRect(glassRect, glassPaint);
                    canvas.restoreToCount(save);
                    drawSpecularRim(canvas, glassRect, radiusPx);
                    return;
                } catch (Throwable ignored) {
                    shaderCompileFailed = true;
                }
            }

            fallbackBgPaint.setShader(blurredShader);
            canvas.drawRect(glassRect, fallbackBgPaint);
        }

        tintPaint.setColor(Color.argb(
                Math.min(240, Math.round(Math.min(0.85f, tintAlpha) * 255f)),
                Color.red(fillColor),
                Color.green(fillColor),
                Color.blue(fillColor)
        ));
        canvas.drawRect(glassRect, tintPaint);

        // Soft top-to-bottom luminous sheen inside the glass
        sheenPaint.setShader(new LinearGradient(
                0, 0, 0, height,
                Color.argb("glassy".equals(glassStyle) ? 38 : 26, 255, 255, 255),
                Color.argb(4, 255, 255, 255),
                Shader.TileMode.CLAMP
        ));
        canvas.drawRect(glassRect, sheenPaint);
        canvas.restoreToCount(save);

        drawSpecularRim(canvas, glassRect, radiusPx);
    }

    private void drawSpecularRim(Canvas canvas, RectF rect, float radiusPx) {
        float stroke = dp(1.0f);
        rimRect.set(
                rect.left + stroke * 0.5f,
                rect.top + stroke * 0.5f,
                rect.right - stroke * 0.5f,
                rect.bottom - stroke * 0.5f
        );
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(stroke);
        int hi = "glassy".equals(glassStyle) ? 130 : 100;
        int mid = 20;
        int lo = "glassy".equals(glassStyle) ? 90 : 68;
        rimPaint.setShader(new LinearGradient(
                0, 0, rect.width(), rect.height(),
                new int[]{
                        Color.argb(hi, 255, 255, 255),
                        Color.argb(mid, 255, 255, 255),
                        Color.argb(lo, 200, 235, 255)
                },
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP
        ));
        addSquirclePath(rimPath, rimRect, Math.max(0f, radiusPx - stroke * 0.5f));
        canvas.drawPath(rimPath, rimPaint);
    }

    public static void addSquirclePath(Path path, RectF rect, float radius) {
        path.reset();
        float w = rect.width();
        float h = rect.height();
        if (w <= 0 || h <= 0) return;
        float maxR = Math.min(w, h) * 0.5f;
        float r = Math.max(0f, Math.min(radius, maxR));
        if (r <= 0.5f) {
            path.addRect(rect, Path.Direction.CW);
            return;
        }
        // Continuous squircle corner curve (superellipse approximation)
        float e = Math.min(r * 1.24f, maxR);
        float k = e * 0.42f;
        float l = rect.left, t = rect.top, rgt = rect.right, b = rect.bottom;
        path.moveTo(l, t + e);
        path.cubicTo(l, t + k, l + k, t, l + e, t);
        path.lineTo(rgt - e, t);
        path.cubicTo(rgt - k, t, rgt, t + k, rgt, t + e);
        path.lineTo(rgt, b - e);
        path.cubicTo(rgt, b - k, rgt - k, b, rgt - e, b);
        path.lineTo(l + e, b);
        path.cubicTo(l + k, b, l, b - k, l, b - e);
        path.close();
    }

    private void rebuildBitmaps() {
        if (backdropW <= 0 || backdropH <= 0) return;

        // Render downscaled backdrop (0.33x) for crisp, fast GPU-like blur sampling
        int sw = Math.max(96, backdropW / 3);
        int sh = Math.max(160, backdropH / 3);
        scaleFactor = (float) backdropW / (float) sw;

        Bitmap sharp = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(sharp);
        drawBackdropToCanvas(c, sw, sh);

        // Apply wallpaper blur only to uploaded photo so presets/gradients stay sharp behind glass
        String mode = bgConfig.optString("mode", "ambient");
        float bgBlur = (float) bgConfig.optDouble("blur", 14.0);
        if ("upload".equals(mode) && bgBlur > 1f) {
            int rad = Math.max(1, Math.min(25, Math.round(bgBlur / 3f)));
            stackBlur(sharp, rad);
        }

        // Apply dim overlay
        float dimPct = (float) bgConfig.optDouble("dim", 24.0);
        int dimAlpha = Math.max(0, Math.min(220, Math.round((dimPct / 100f) * 255f)));
        if (dimAlpha > 0) {
            c.drawColor(Color.argb(dimAlpha, 0, 0, 0));
        }

        // Create frosted glass sampled backdrop with higher frost blur + saturation boost
        Bitmap frosted = sharp.copy(Bitmap.Config.ARGB_8888, true);
        float frostPx = (float) bgConfig.optDouble("frost", 8.0);
        int frostRadius = Math.max(4, Math.min(34, Math.round(frostPx * 0.9f)));
        stackBlur(frosted, frostRadius);

        // Boost color vibrancy slightly so translucent glass feels luminous instead of gray
        Bitmap saturated = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(saturated);
        Paint satPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation("glassy".equals(glassStyle) ? 1.55f : 1.35f);
        satPaint.setColorFilter(new ColorMatrixColorFilter(cm));
        sc.drawBitmap(frosted, 0, 0, satPaint);
        frosted.recycle();

        this.sharpBackdrop = sharp;
        this.blurredBackdrop = saturated;
        this.blurredShader = new BitmapShader(saturated, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        notifyListeners();
    }

    private void drawBackdropToCanvas(Canvas c, int w, int h) {
        String mode = bgConfig.optString("mode", "ambient");
        if ("upload".equals(mode) && decodedPhoto != null && !decodedPhoto.isRecycled()) {
            float scale = Math.max((float) w / decodedPhoto.getWidth(), (float) h / decodedPhoto.getHeight());
            float dx = (w - decodedPhoto.getWidth() * scale) * 0.5f;
            float dy = (h - decodedPhoto.getHeight() * scale) * 0.5f;
            Matrix m = new Matrix();
            m.setScale(scale, scale);
            m.postTranslate(dx, dy);
            c.drawBitmap(decodedPhoto, m, new Paint(Paint.FILTER_BITMAP_FLAG));
            return;
        }

        if ("gradient".equals(mode)) {
            int c1 = parseColorSafe(bgConfig.optString("color1", "#0c1324"), 0xFF0C1324);
            int c2 = parseColorSafe(bgConfig.optString("color2", "#162544"), 0xFF162544);
            Paint p = new Paint();
            p.setShader(new LinearGradient(0, 0, w, h, c1, c2, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            drawOrb(c, w * 0.22f, h * 0.20f, w * 0.65f, withAlpha(c1, 175));
            drawOrb(c, w * 0.80f, h * 0.78f, w * 0.70f, withAlpha(c2, 165));
            return;
        }

        if ("preset".equals(mode)) {
            drawPreset(c, w, h, bgConfig.optString("preset", "glacier"));
            return;
        }

        // Rich luminous ambient background so glass refraction is visible and clean
        c.drawColor(0xFF050811);
        int[] aura = pickAuraColors();
        Paint base = new Paint();
        base.setShader(new LinearGradient(
                0, 0, w, h,
                new int[]{0xFF081022, 0xFF0C1730, 0xFF070B16},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP
        ));
        c.drawRect(0, 0, w, h, base);
        drawOrb(c, w * 0.18f, h * 0.14f, w * 0.75f, aura[0]);
        drawOrb(c, w * 0.85f, h * 0.36f, w * 0.72f, aura[1]);
        drawOrb(c, w * 0.50f, h * 0.88f, w * 0.82f, aura[2]);
    }

    private void drawPreset(Canvas c, int w, int h, String preset) {
        int bgTop, bgBot, o1, o2;
        switch (preset) {
            case "aurora":
                bgTop = 0xFF06282A; bgBot = 0xFF0F172A;
                o1 = 0xB834D399; o2 = 0xB8818CF8;
                break;
            case "sunset":
                bgTop = 0xFF4C0519; bgBot = 0xFF1E1B4B;
                o1 = 0xB8FB7185; o2 = 0xB8F59E0B;
                break;
            case "midnight":
                bgTop = 0xFF1E1B4B; bgBot = 0xFF090D16;
                o1 = 0xB86366F1; o2 = 0xB8A855F7;
                break;
            case "daylight":
                bgTop = 0xFF475569; bgBot = 0xFF1E293B;
                o1 = 0xB8BAE6FD; o2 = 0xB8A5B4FC;
                break;
            case "glacier":
            default:
                bgTop = 0xFF0C2340; bgBot = 0xFF0F172A;
                o1 = 0xB87DD3FC; o2 = 0xB838BDF8;
                break;
        }
        Paint base = new Paint();
        base.setShader(new LinearGradient(0, 0, w * 0.4f, h, bgTop, bgBot, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, base);
        drawOrb(c, w * 0.20f, h * 0.22f, w * 0.72f, o1);
        drawOrb(c, w * 0.80f, h * 0.78f, w * 0.76f, o2);
    }

    private int[] pickAuraColors() {
        if (!"connected".equals(tvStatus)) {
            return new int[]{0x7A38BDF8, 0x66818CF8, 0x4D64748B};
        }
        String pkg = currentApp.toLowerCase();
        if (pkg.contains("youtube")) {
            return new int[]{0x99EF4444, 0x80F59E0B, 0x70DC2626};
        } else if (pkg.contains("netflix")) {
            return new int[]{0x99DC2626, 0x80BE123C, 0x70991B1B};
        } else if (pkg.contains("spotify")) {
            return new int[]{0x9922C55E, 0x8014B8A6, 0x7010B981};
        } else if (pkg.contains("amazon") || pkg.contains("disney") || pkg.contains("plex")) {
            return new int[]{0x990EA5E9, 0x803B82F6, 0x706366F1};
        }
        return new int[]{0x8C38BDF8, 0x7A8B5CF6, 0x66EC4899};
    }

    private static void drawOrb(Canvas c, float cx, float cy, float r, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(cx, cy, r, color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r, p);
    }

    private static int withAlpha(int rgb, int a) {
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    private static int parseColorSafe(String hex, int fallback) {
        try {
            return Color.parseColor(hex);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private void notifyListeners() {
        Iterator<WeakReference<SurfaceListener>> it = listeners.iterator();
        while (it.hasNext()) {
            SurfaceListener l = it.next().get();
            if (l == null) {
                it.remove();
            } else {
                l.onBackdropUpdated();
            }
        }
    }

    // Fast in-place StackBlur (Mario Klingemann algorithm) for consistent cross-API glass frost
    private static void stackBlur(Bitmap bitmap, int radius) {
        if (radius < 1) return;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int[] pix = new int[w * h];
        bitmap.getPixels(pix, 0, w, 0, 0, w, h);

        int wm = w - 1;
        int hm = h - 1;
        int wh = w * h;
        int div = radius + radius + 1;

        int[] r = new int[wh];
        int[] g = new int[wh];
        int[] b = new int[wh];
        int rsum, gsum, bsum, x, y, i, p, yp, yi, yw;
        int[] vmin = new int[Math.max(w, h)];

        int divsum = (div + 1) >> 1;
        divsum *= divsum;
        int[] dv = new int[256 * divsum];
        for (i = 0; i < 256 * divsum; i++) {
            dv[i] = i / divsum;
        }

        yw = yi = 0;
        int[][] stack = new int[div][3];
        int stackpointer, stackstart, rbs, routsum, goutsum, boutsum, rinsum, ginsum, binsum;
        int r1 = radius + 1;

        for (y = 0; y < h; y++) {
            rinsum = ginsum = binsum = routsum = goutsum = boutsum = rsum = gsum = bsum = 0;
            for (i = -radius; i <= radius; i++) {
                p = pix[yi + Math.min(wm, Math.max(i, 0))];
                int[] sir = stack[i + radius];
                sir[0] = (p & 0xff0000) >> 16;
                sir[1] = (p & 0x00ff00) >> 8;
                sir[2] = p & 0x0000ff;
                rbs = r1 - Math.abs(i);
                rsum += sir[0] * rbs;
                gsum += sir[1] * rbs;
                bsum += sir[2] * rbs;
                if (i > 0) {
                    rinsum += sir[0];
                    ginsum += sir[1];
                    binsum += sir[2];
                } else {
                    routsum += sir[0];
                    goutsum += sir[1];
                    boutsum += sir[2];
                }
            }
            stackpointer = radius;
            for (x = 0; x < w; x++) {
                r[yi] = dv[rsum];
                g[yi] = dv[gsum];
                b[yi] = dv[bsum];

                rsum -= routsum;
                gsum -= goutsum;
                bsum -= boutsum;

                stackstart = stackpointer - radius + div;
                int[] sir = stack[stackstart % div];

                routsum -= sir[0];
                goutsum -= sir[1];
                boutsum -= sir[2];

                if (y == 0) vmin[x] = Math.min(x + radius + 1, wm);
                p = pix[yw + vmin[x]];
                sir[0] = (p & 0xff0000) >> 16;
                sir[1] = (p & 0x00ff00) >> 8;
                sir[2] = p & 0x0000ff;

                rinsum += sir[0];
                ginsum += sir[1];
                binsum += sir[2];

                rsum += rinsum;
                gsum += ginsum;
                bsum += binsum;

                stackpointer = (stackpointer + 1) % div;
                sir = stack[stackpointer % div];

                routsum += sir[0];
                goutsum += sir[1];
                boutsum += sir[2];

                rinsum -= sir[0];
                ginsum -= sir[1];
                binsum -= sir[2];

                yi++;
            }
            yw += w;
        }

        for (x = 0; x < w; x++) {
            rinsum = ginsum = binsum = routsum = goutsum = boutsum = rsum = gsum = bsum = 0;
            yp = -radius * w;
            for (i = -radius; i <= radius; i++) {
                yi = Math.max(0, yp) + x;
                int[] sir = stack[i + radius];
                sir[0] = r[yi];
                sir[1] = g[yi];
                sir[2] = b[yi];
                rbs = r1 - Math.abs(i);
                rsum += r[yi] * rbs;
                gsum += g[yi] * rbs;
                bsum += b[yi] * rbs;
                if (i > 0) {
                    rinsum += sir[0];
                    ginsum += sir[1];
                    binsum += sir[2];
                } else {
                    routsum += sir[0];
                    goutsum += sir[1];
                    boutsum += sir[2];
                }
                if (i < hm) yp += w;
            }
            yi = x;
            stackpointer = radius;
            for (y = 0; y < h; y++) {
                pix[yi] = (0xff000000 & pix[yi]) | (dv[rsum] << 16) | (dv[gsum] << 8) | dv[bsum];

                rsum -= routsum;
                gsum -= goutsum;
                bsum -= boutsum;

                stackstart = stackpointer - radius + div;
                int[] sir = stack[stackstart % div];

                routsum -= sir[0];
                goutsum -= sir[1];
                boutsum -= sir[2];

                if (x == 0) vmin[y] = Math.min(y + r1, hm) * w;
                p = x + vmin[y];
                sir[0] = r[p];
                sir[1] = g[p];
                sir[2] = b[p];

                rinsum += sir[0];
                ginsum += sir[1];
                binsum += sir[2];

                rsum += rinsum;
                gsum += ginsum;
                bsum += binsum;

                stackpointer = (stackpointer + 1) % div;
                sir = stack[stackpointer];

                routsum += sir[0];
                goutsum += sir[1];
                boutsum += sir[2];

                rinsum -= sir[0];
                ginsum -= sir[1];
                binsum -= sir[2];

                yi += w;
            }
        }
        bitmap.setPixels(pix, 0, w, 0, 0, w, h);
    }
}
