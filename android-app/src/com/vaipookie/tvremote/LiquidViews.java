package com.vaipookie.tvremote;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;

import java.util.HashMap;
import java.util.Map;

/**
 * Pure-Android native Liquid Glass UI views backed by LiquidGlassEngine.
 */
public final class LiquidViews {

    private LiquidViews() {}

    public static final class BackdropView extends View implements LiquidGlassEngine.SurfaceListener {
        private final LiquidGlassEngine engine;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);

        public BackdropView(Context ctx, LiquidGlassEngine engine) {
            super(ctx);
            this.engine = engine;
            engine.addListener(this);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            engine.onViewportSizeChanged(w, h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            Bitmap bmp = engine.getSharpBackdrop();
            if (bmp != null && !bmp.isRecycled()) {
                canvas.drawBitmap(bmp, null, new Rect(0, 0, getWidth(), getHeight()), paint);
            } else {
                canvas.drawColor(0xFF050811);
            }
        }

        @Override
        public void onBackdropUpdated() {
            postInvalidate();
        }
    }

    public static final class LiquidCardLayout extends LinearLayout implements LiquidGlassEngine.SurfaceListener {
        private final LiquidGlassEngine engine;
        private final float radiusPx;
        private final int[] winLoc = new int[2];

        public LiquidCardLayout(Context ctx, LiquidGlassEngine engine, float radiusDp) {
            super(ctx);
            this.engine = engine;
            this.radiusPx = engine.dp(radiusDp);
            setOrientation(VERTICAL);
            setWillNotDraw(false);
            engine.addListener(this);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            getLocationInWindow(winLoc);
            engine.drawGlassSurface(canvas, getWidth(), getHeight(), radiusPx, winLoc[0], winLoc[1], 0f, false);
            super.onDraw(canvas);
        }

        @Override
        public void onBackdropUpdated() {
            postInvalidate();
        }
    }

    public static final class LiquidButton extends View implements LiquidGlassEngine.SurfaceListener {
        public interface ActionListener {
            void onTap();
            void onLongStart();
            void onLongEnd();
        }

        private final LiquidGlassEngine engine;
        private final int[] winLoc = new int[2];
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private String label = "";
        private String subLabel = "";
        private int iconKind = ICON_NONE;
        private float radiusDp = 18f;
        private boolean danger = false;
        private boolean primary = false;
        private boolean rockerMode = false;
        private boolean activeAccent = false;
        private boolean supportsHold = false;
        private boolean pressed = false;
        private boolean holding = false;
        private float pressScale = 1f;
        private ActionListener actionListener;
        private Runnable onClickSimple;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF btnRect = new RectF();
        private final Path overlayPath = new Path();

        public static final int ICON_NONE = 0;
        public static final int ICON_POWER = 1;
        public static final int ICON_BOLT = 2;
        public static final int ICON_BT = 3;
        public static final int ICON_BACK = 4;
        public static final int ICON_HOME = 5;
        public static final int ICON_SEARCH = 6;
        public static final int ICON_MENU = 7;
        public static final int ICON_VOL_UP = 8;
        public static final int ICON_VOL_MUTE = 9;
        public static final int ICON_VOL_DOWN = 10;
        public static final int ICON_CH_UP = 11;
        public static final int ICON_CH_DOWN = 12;
        public static final int ICON_PREV = 13;
        public static final int ICON_REW = 14;
        public static final int ICON_PLAY_PAUSE = 15;
        public static final int ICON_FF = 16;
        public static final int ICON_NEXT = 17;
        public static final int ICON_CC = 18;

        private final Runnable holdTrigger = () -> {
            if (!pressed || actionListener == null) return;
            holding = true;
            actionListener.onLongStart();
        };

        public LiquidButton(Context ctx, LiquidGlassEngine engine) {
            super(ctx);
            this.engine = engine;
            engine.addListener(this);
            setClickable(true);
            textPaint.setColor(0xFFF5F5F7);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            iconPaint.setStyle(Paint.Style.STROKE);
            iconPaint.setStrokeCap(Paint.Cap.ROUND);
            iconPaint.setStrokeJoin(Paint.Join.ROUND);
            iconPaint.setStrokeWidth(engine.dp(2.0f));
            iconPaint.setColor(0xFFF5F5F7);
        }

        public void configure(String label, int iconKind, float radiusDp, boolean primary, boolean danger) {
            this.label = label != null ? label : "";
            this.iconKind = iconKind;
            this.radiusDp = radiusDp;
            this.primary = primary;
            this.danger = danger;
            invalidate();
        }

        public void setSubLabel(String sub) {
            this.subLabel = sub != null ? sub : "";
            invalidate();
        }

        public void setRockerMode(boolean rocker) {
            this.rockerMode = rocker;
            invalidate();
        }

        public void setActiveAccent(boolean active) {
            if (this.activeAccent != active) {
                this.activeAccent = active;
                invalidate();
            }
        }

        public void setOnSimpleClick(Runnable r) {
            this.onClickSimple = r;
            this.actionListener = null;
            this.supportsHold = false;
        }

        public void setActionListener(boolean supportsHold, ActionListener listener) {
            this.supportsHold = supportsHold;
            this.actionListener = listener;
            this.onClickSimple = null;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (!isEnabled()) return false;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pressed = true;
                    holding = false;
                    animateScale(0.93f);
                    if (actionListener != null && supportsHold) {
                        handler.postDelayed(holdTrigger, 420L);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    handler.removeCallbacks(holdTrigger);
                    if (pressed) {
                        pressed = false;
                        animateScale(1f);
                        if (holding) {
                            holding = false;
                            if (actionListener != null) actionListener.onLongEnd();
                        } else if (actionListener != null) {
                            actionListener.onTap();
                        } else if (onClickSimple != null) {
                            onClickSimple.run();
                        }
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(holdTrigger);
                    if (pressed) {
                        pressed = false;
                        animateScale(1f);
                        if (holding) {
                            holding = false;
                            if (actionListener != null) actionListener.onLongEnd();
                        }
                    }
                    return true;
                default:
                    return super.onTouchEvent(ev);
            }
        }

        private void animateScale(float target) {
            ValueAnimator anim = ValueAnimator.ofFloat(pressScale, target);
            anim.setDuration(110L);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(a -> {
                pressScale = (Float) a.getAnimatedValue();
                setScaleX(pressScale);
                setScaleY(pressScale);
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float rad = radiusDp >= 900f ? Math.min(w, h) * 0.5f : engine.dp(radiusDp);
            btnRect.set(0, 0, w, h);
            if (rockerMode) {
                if (pressed) {
                    fillPaint.setShader(null);
                    fillPaint.setColor(0x28FFFFFF);
                    canvas.drawRect(btnRect, fillPaint);
                }
            } else if (primary) {
                getLocationInWindow(winLoc);
                engine.drawGlassSurface(canvas, w, h, rad, winLoc[0], winLoc[1], pressed ? 0.10f : 0.04f, false);
                fillPaint.setShader(new android.graphics.LinearGradient(
                        0, 0, 0, h,
                        pressed ? 0xD8E8F2FF : 0xF2FFFFFF,
                        pressed ? 0xC4DCEBFF : 0xDCEAF6FF,
                        Shader.TileMode.CLAMP));
                LiquidGlassEngine.addSquirclePath(overlayPath, btnRect, rad);
                canvas.drawPath(overlayPath, fillPaint);
                fillPaint.setShader(null);
            } else if (danger) {
                getLocationInWindow(winLoc);
                engine.drawGlassSurface(canvas, w, h, rad, winLoc[0], winLoc[1], pressed ? 0.14f : 0.04f, false);
                fillPaint.setShader(null);
                fillPaint.setColor(pressed ? 0x66EF4444 : 0x38EF4444);
                LiquidGlassEngine.addSquirclePath(overlayPath, btnRect, rad);
                canvas.drawPath(overlayPath, fillPaint);
            } else {
                getLocationInWindow(winLoc);
                engine.drawGlassSurface(canvas, w, h, rad, winLoc[0], winLoc[1], pressed ? 0.12f : 0f, activeAccent);
            }

            int fg = primary ? 0xFF0A1220 : (danger ? 0xFFFEE2E2 : 0xFFF5F5F7);
            iconPaint.setColor(fg);
            textPaint.setColor(fg);

            boolean hasIcon = iconKind != ICON_NONE;
            boolean hasText = !label.isEmpty();

            if (hasIcon && hasText) {
                drawVectorIcon(canvas, w * 0.5f, h * 0.36f, Math.min(w, h) * 0.24f);
                textPaint.setTextSize(engine.dp(11.5f));
                canvas.drawText(label, w * 0.5f, h * 0.78f, textPaint);
            } else if (hasIcon) {
                drawVectorIcon(canvas, w * 0.5f, h * 0.5f, Math.min(w, h) * 0.28f);
            } else if (hasText) {
                textPaint.setTextSize(engine.dp(subLabel.isEmpty() ? 13f : 12.5f));
                float y = subLabel.isEmpty()
                        ? (h * 0.5f - (textPaint.descent() + textPaint.ascent()) * 0.5f)
                        : (h * 0.44f);
                canvas.drawText(label, w * 0.5f, y, textPaint);
                if (!subLabel.isEmpty()) {
                    Paint subP = new Paint(textPaint);
                    subP.setTextSize(engine.dp(10f));
                    subP.setColor(primary ? 0xAA0A1220 : 0xAAFFFFFF);
                    canvas.drawText(subLabel, w * 0.5f, h * 0.74f, subP);
                }
            }
        }

        private void drawVectorIcon(Canvas c, float cx, float cy, float r) {
            iconPaint.setStyle(Paint.Style.STROKE);
            switch (iconKind) {
                case ICON_POWER: {
                    RectF arc = new RectF(cx - r * 0.85f, cy - r * 0.7f, cx + r * 0.85f, cy + r);
                    c.drawArc(arc, -52f, 284f, false, iconPaint);
                    c.drawLine(cx, cy - r, cx, cy, iconPaint);
                    break;
                }
                case ICON_BOLT: {
                    Path p = new Path();
                    p.moveTo(cx + r * 0.15f, cy - r);
                    p.lineTo(cx - r * 0.65f, cy + r * 0.1f);
                    p.lineTo(cx, cy + r * 0.1f);
                    p.lineTo(cx - r * 0.15f, cy + r);
                    p.lineTo(cx + r * 0.65f, cy - r * 0.1f);
                    p.lineTo(cx, cy - r * 0.1f);
                    p.close();
                    iconPaint.setStyle(Paint.Style.FILL);
                    c.drawPath(p, iconPaint);
                    break;
                }
                case ICON_BT: {
                    Path p = new Path();
                    p.moveTo(cx - r * 0.45f, cy - r * 0.45f);
                    p.lineTo(cx + r * 0.5f, cy + r * 0.45f);
                    p.lineTo(cx, cy + r);
                    p.lineTo(cx, cy - r);
                    p.lineTo(cx + r * 0.5f, cy - r * 0.45f);
                    p.lineTo(cx - r * 0.45f, cy + r * 0.45f);
                    c.drawPath(p, iconPaint);
                    break;
                }
                case ICON_BACK: {
                    Path p = new Path();
                    p.moveTo(cx + r * 0.35f, cy - r * 0.75f);
                    p.lineTo(cx - r * 0.45f, cy);
                    p.lineTo(cx + r * 0.35f, cy + r * 0.75f);
                    c.drawPath(p, iconPaint);
                    break;
                }
                case ICON_HOME: {
                    Path p = new Path();
                    p.moveTo(cx - r * 0.85f, cy - r * 0.05f);
                    p.lineTo(cx, cy - r * 0.85f);
                    p.lineTo(cx + r * 0.85f, cy - r * 0.05f);
                    p.lineTo(cx + r * 0.65f, cy - r * 0.05f);
                    p.lineTo(cx + r * 0.65f, cy + r * 0.8f);
                    p.lineTo(cx - r * 0.65f, cy + r * 0.8f);
                    p.lineTo(cx - r * 0.65f, cy - r * 0.05f);
                    p.close();
                    c.drawPath(p, iconPaint);
                    break;
                }
                case ICON_SEARCH: {
                    c.drawCircle(cx - r * 0.15f, cy - r * 0.15f, r * 0.62f, iconPaint);
                    c.drawLine(cx + r * 0.3f, cy + r * 0.3f, cx + r * 0.8f, cy + r * 0.8f, iconPaint);
                    break;
                }
                case ICON_MENU: {
                    c.drawLine(cx - r * 0.75f, cy - r * 0.52f, cx + r * 0.75f, cy - r * 0.52f, iconPaint);
                    c.drawLine(cx - r * 0.75f, cy, cx + r * 0.75f, cy, iconPaint);
                    c.drawLine(cx - r * 0.75f, cy + r * 0.52f, cx + r * 0.75f, cy + r * 0.52f, iconPaint);
                    break;
                }
                case ICON_VOL_UP: {
                    c.drawLine(cx - r * 0.65f, cy, cx + r * 0.65f, cy, iconPaint);
                    c.drawLine(cx, cy - r * 0.65f, cx, cy + r * 0.65f, iconPaint);
                    break;
                }
                case ICON_VOL_DOWN: {
                    c.drawLine(cx - r * 0.65f, cy, cx + r * 0.65f, cy, iconPaint);
                    break;
                }
                case ICON_VOL_MUTE: {
                    Path spk = new Path();
                    spk.moveTo(cx - r * 0.8f, cy - r * 0.35f);
                    spk.lineTo(cx - r * 0.35f, cy - r * 0.35f);
                    spk.lineTo(cx + r * 0.15f, cy - r * 0.75f);
                    spk.lineTo(cx + r * 0.15f, cy + r * 0.75f);
                    spk.lineTo(cx - r * 0.35f, cy + r * 0.35f);
                    spk.lineTo(cx - r * 0.8f, cy + r * 0.35f);
                    spk.close();
                    iconPaint.setStyle(Paint.Style.FILL);
                    c.drawPath(spk, iconPaint);
                    iconPaint.setStyle(Paint.Style.STROKE);
                    c.drawLine(cx + r * 0.42f, cy - r * 0.32f, cx + r * 0.9f, cy + r * 0.32f, iconPaint);
                    c.drawLine(cx + r * 0.9f, cy - r * 0.32f, cx + r * 0.42f, cy + r * 0.32f, iconPaint);
                    break;
                }
                case ICON_CH_UP: {
                    Path p = new Path();
                    p.moveTo(cx - r * 0.65f, cy + r * 0.3f);
                    p.lineTo(cx, cy - r * 0.35f);
                    p.lineTo(cx + r * 0.65f, cy + r * 0.3f);
                    c.drawPath(p, iconPaint);
                    break;
                }
                case ICON_CH_DOWN: {
                    Path p = new Path();
                    p.moveTo(cx - r * 0.65f, cy - r * 0.3f);
                    p.lineTo(cx, cy + r * 0.35f);
                    p.lineTo(cx + r * 0.65f, cy - r * 0.3f);
                    c.drawPath(p, iconPaint);
                    break;
                }
                case ICON_PREV: {
                    c.drawLine(cx - r * 0.6f, cy - r * 0.6f, cx - r * 0.6f, cy + r * 0.6f, iconPaint);
                    Path p = new Path();
                    p.moveTo(cx + r * 0.65f, cy - r * 0.6f);
                    p.lineTo(cx - r * 0.3f, cy);
                    p.lineTo(cx + r * 0.65f, cy + r * 0.6f);
                    p.close();
                    iconPaint.setStyle(Paint.Style.FILL);
                    c.drawPath(p, iconPaint);
                    break;
                }
                case ICON_NEXT: {
                    c.drawLine(cx + r * 0.6f, cy - r * 0.6f, cx + r * 0.6f, cy + r * 0.6f, iconPaint);
                    Path p = new Path();
                    p.moveTo(cx - r * 0.65f, cy - r * 0.6f);
                    p.lineTo(cx + r * 0.3f, cy);
                    p.lineTo(cx - r * 0.65f, cy + r * 0.6f);
                    p.close();
                    iconPaint.setStyle(Paint.Style.FILL);
                    c.drawPath(p, iconPaint);
                    break;
                }
                case ICON_REW: {
                    iconPaint.setStyle(Paint.Style.FILL);
                    for (int k = 0; k < 2; k++) {
                        float dx = k == 0 ? -r * 0.1f : r * 0.65f;
                        Path p = new Path();
                        p.moveTo(cx + dx, cy - r * 0.55f);
                        p.lineTo(cx + dx - r * 0.72f, cy);
                        p.lineTo(cx + dx, cy + r * 0.55f);
                        p.close();
                        c.drawPath(p, iconPaint);
                    }
                    break;
                }
                case ICON_FF: {
                    iconPaint.setStyle(Paint.Style.FILL);
                    for (int k = 0; k < 2; k++) {
                        float dx = k == 0 ? -r * 0.65f : r * 0.1f;
                        Path p = new Path();
                        p.moveTo(cx + dx, cy - r * 0.55f);
                        p.lineTo(cx + dx + r * 0.72f, cy);
                        p.lineTo(cx + dx, cy + r * 0.55f);
                        p.close();
                        c.drawPath(p, iconPaint);
                    }
                    break;
                }
                case ICON_PLAY_PAUSE: {
                    iconPaint.setStyle(Paint.Style.FILL);
                    Path p = new Path();
                    p.moveTo(cx - r * 0.75f, cy - r * 0.65f);
                    p.lineTo(cx + r * 0.05f, cy);
                    p.lineTo(cx - r * 0.75f, cy + r * 0.65f);
                    p.close();
                    c.drawPath(p, iconPaint);
                    c.drawRoundRect(new RectF(cx + r * 0.22f, cy - r * 0.6f, cx + r * 0.45f, cy + r * 0.6f), 2f, 2f, iconPaint);
                    c.drawRoundRect(new RectF(cx + r * 0.62f, cy - r * 0.6f, cx + r * 0.85f, cy + r * 0.6f), 2f, 2f, iconPaint);
                    break;
                }
                case ICON_CC: {
                    c.drawRoundRect(new RectF(cx - r * 0.85f, cy - r * 0.62f, cx + r * 0.85f, cy + r * 0.62f), r * 0.25f, r * 0.25f, iconPaint);
                    Paint t = new Paint(textPaint);
                    t.setTextSize(r * 0.82f);
                    c.drawText("CC", cx, cy + r * 0.28f, t);
                    break;
                }
                default:
                    break;
            }
        }

        @Override
        public void onBackdropUpdated() {
            postInvalidate();
        }
    }

    public static final class LiquidSegmentedControl extends View implements LiquidGlassEngine.SurfaceListener {
        public interface OnSelectListener {
            void onSelected(int index, String value);
        }

        private final LiquidGlassEngine engine;
        private final int[] winLoc = new int[2];
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private String[] labels = new String[0];
        private String[] values = new String[0];
        private int selectedIndex = 0;
        private float sliderPos = 0f;
        private OnSelectListener listener;

        public LiquidSegmentedControl(Context ctx, LiquidGlassEngine engine) {
            super(ctx);
            this.engine = engine;
            engine.addListener(this);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            textPaint.setTextSize(engine.dp(12.5f));
        }

        public void setItems(String[] labels, String[] values, int selectedIdx, OnSelectListener listener) {
            this.labels = labels;
            this.values = values;
            this.selectedIndex = Math.max(0, Math.min(labels.length - 1, selectedIdx));
            this.sliderPos = this.selectedIndex;
            this.listener = listener;
            invalidate();
        }

        public void setSelectedValue(String val, boolean animate) {
            for (int i = 0; i < values.length; i++) {
                if (values[i].equals(val)) {
                    setSelectedIndex(i, animate);
                    return;
                }
            }
        }

        public void setSelectedIndex(int idx, boolean animate) {
            if (idx < 0 || idx >= labels.length) return;
            this.selectedIndex = idx;
            if (!animate) {
                sliderPos = idx;
                invalidate();
                return;
            }
            ValueAnimator anim = ValueAnimator.ofFloat(sliderPos, (float) idx);
            anim.setDuration(200L);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(a -> {
                sliderPos = (Float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (labels.length == 0 || getWidth() <= 0) return false;
            int action = event.getActionMasked();
            float segW = getWidth() / (float) labels.length;
            if (action == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                sliderPos = Math.max(0f, Math.min(labels.length - 1f, (event.getX() / segW) - 0.5f));
                invalidate();
                return true;
            } else if (action == MotionEvent.ACTION_UP) {
                int idx = Math.max(0, Math.min(labels.length - 1, (int) (event.getX() / segW)));
                setSelectedIndex(idx, true);
                if (listener != null) listener.onSelected(idx, values[idx]);
                return true;
            } else if (action == MotionEvent.ACTION_CANCEL) {
                setSelectedIndex(selectedIndex, true);
                return true;
            }
            return super.onTouchEvent(event);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (labels.length == 0) return;
            float w = getWidth();
            float h = getHeight();
            float r = engine.dp(14f);
            getLocationInWindow(winLoc);
            engine.drawGlassSurface(canvas, w, h, r, winLoc[0], winLoc[1], -0.02f, false);

            float pad = engine.dp(3f);
            float segW = (w - pad * 2f) / labels.length;
            float left = pad + sliderPos * segW;
            RectF pill = new RectF(left, pad, left + segW, h - pad);
            Path pillPath = new Path();
            LiquidGlassEngine.addSquirclePath(pillPath, pill, engine.dp(11f));
            activePaint.setColor(0x2EFFFFFF);
            canvas.drawPath(pillPath, activePaint);
            Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(engine.dp(0.9f));
            rim.setColor(0x55FFFFFF);
            canvas.drawPath(pillPath, rim);

            float baseY = h * 0.5f - (textPaint.descent() + textPaint.ascent()) * 0.5f;
            for (int i = 0; i < labels.length; i++) {
                textPaint.setColor(i == selectedIndex ? 0xFFFFFFFF : 0xAAFFFFFF);
                canvas.drawText(labels[i], pad + segW * (i + 0.5f), baseY, textPaint);
            }
        }

        @Override
        public void onBackdropUpdated() {
            postInvalidate();
        }
    }

    public static final class LiquidTabBar extends View implements LiquidGlassEngine.SurfaceListener {
        public interface OnTabListener {
            void onTabSelected(int index);
        }

        private final LiquidGlassEngine engine;
        private final int[] winLoc = new int[2];
        private final String[] labels = {"Remote", "Keyboard", "Apps", "Tools"};
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private int activeIndex = 0;
        private float pillPos = 0f;
        private boolean scrubbing = false;
        private float downX = 0f;
        private OnTabListener listener;

        public LiquidTabBar(Context ctx, LiquidGlassEngine engine, OnTabListener listener) {
            super(ctx);
            this.engine = engine;
            this.listener = listener;
            engine.addListener(this);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(engine.dp(10.5f));
            textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            iconPaint.setStyle(Paint.Style.STROKE);
            iconPaint.setStrokeCap(Paint.Cap.ROUND);
            iconPaint.setStrokeJoin(Paint.Join.ROUND);
            iconPaint.setStrokeWidth(engine.dp(1.85f));
        }

        public void setActiveTab(int index, boolean animate) {
            if (index < 0 || index >= labels.length) return;
            activeIndex = index;
            if (!animate) {
                pillPos = index;
                invalidate();
                return;
            }
            ValueAnimator anim = ValueAnimator.ofFloat(pillPos, (float) index);
            anim.setDuration(220L);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(a -> {
                pillPos = (Float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float w = getWidth();
            if (w <= 0) return false;
            float segW = w / labels.length;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX();
                    scrubbing = false;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(event.getX() - downX) > engine.dp(6f)) {
                        scrubbing = true;
                        pillPos = Math.max(0f, Math.min(labels.length - 1f, (event.getX() / segW) - 0.5f));
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP: {
                    int idx = scrubbing
                            ? Math.max(0, Math.min(labels.length - 1, Math.round(pillPos)))
                            : Math.max(0, Math.min(labels.length - 1, (int) (event.getX() / segW)));
                    scrubbing = false;
                    setActiveTab(idx, true);
                    if (listener != null) listener.onTabSelected(idx);
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    scrubbing = false;
                    setActiveTab(activeIndex, true);
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            getLocationInWindow(winLoc);
            engine.drawGlassSurface(canvas, w, h, engine.dp(20f), winLoc[0], winLoc[1], 0.02f, false);

            float pad = engine.dp(5f);
            float segW = (w - pad * 2f) / labels.length;
            float cx = pad + segW * (pillPos + 0.5f);

            // Subtle NavBloom glow under the active tab droplet
            String bloom = engine.getNavBloom();
            if (!"off".equals(bloom)) {
                int bloomCol = "accent".equals(bloom) ? 0x6664D2FF : 0x58FFFFFF;
                Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
                bp.setShader(new RadialGradient(cx, h * 0.5f, segW * 0.62f, bloomCol, 0x00FFFFFF, Shader.TileMode.CLAMP));
                canvas.drawCircle(cx, h * 0.5f, segW * 0.62f, bp);
            }

            // Active Liquid Squircle Pill
            if (!"jelly".equals(engine.getGlassStyle()) || scrubbing) {
                RectF pill = new RectF(cx - segW * 0.48f, pad, cx + segW * 0.48f, h - pad);
                Path pillPath = new Path();
                LiquidGlassEngine.addSquirclePath(pillPath, pill, engine.dp(15f));
                Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
                fill.setColor(0x28FFFFFF);
                canvas.drawPath(pillPath, fill);
                Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
                rim.setStyle(Paint.Style.STROKE);
                rim.setStrokeWidth(engine.dp(1.0f));
                rim.setColor(0x68FFFFFF);
                canvas.drawPath(pillPath, rim);
            }

            for (int i = 0; i < labels.length; i++) {
                float icx = pad + segW * (i + 0.5f);
                boolean act = i == activeIndex;
                int col = act ? 0xFFFFFFFF : 0xA8FFFFFF;
                iconPaint.setColor(col);
                textPaint.setColor(col);
                drawTabIcon(canvas, i, icx, h * 0.36f, engine.dp(8.5f));
                canvas.drawText(labels[i], icx, h * 0.79f, textPaint);
            }
        }

        private void drawTabIcon(Canvas c, int idx, float cx, float cy, float r) {
            iconPaint.setStyle(Paint.Style.STROKE);
            if (idx == 0) {
                c.drawRoundRect(new RectF(cx - r * 0.58f, cy - r, cx + r * 0.58f, cy + r), r * 0.35f, r * 0.35f, iconPaint);
                iconPaint.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy - r * 0.35f, r * 0.22f, iconPaint);
            } else if (idx == 1) {
                c.drawRoundRect(new RectF(cx - r, cy - r * 0.68f, cx + r, cy + r * 0.68f), r * 0.25f, r * 0.25f, iconPaint);
                c.drawLine(cx - r * 0.45f, cy + r * 0.22f, cx + r * 0.45f, cy + r * 0.22f, iconPaint);
            } else if (idx == 2) {
                iconPaint.setStyle(Paint.Style.FILL);
                float g = r * 0.2f;
                float s = r * 0.72f;
                float cr = engine.dp(1.6f);
                c.drawRoundRect(new RectF(cx - s - g * 0.5f, cy - s - g * 0.5f, cx - g * 0.5f, cy - g * 0.5f), cr, cr, iconPaint);
                c.drawRoundRect(new RectF(cx + g * 0.5f, cy - s - g * 0.5f, cx + s + g * 0.5f, cy - g * 0.5f), cr, cr, iconPaint);
                c.drawRoundRect(new RectF(cx - s - g * 0.5f, cy + g * 0.5f, cx - g * 0.5f, cy + s + g * 0.5f), cr, cr, iconPaint);
                c.drawRoundRect(new RectF(cx + g * 0.5f, cy + g * 0.5f, cx + s + g * 0.5f, cy + s + g * 0.5f), cr, cr, iconPaint);
            } else {
                c.drawLine(cx - r * 0.65f, cy - r * 0.75f, cx - r * 0.65f, cy + r * 0.75f, iconPaint);
                c.drawLine(cx, cy - r * 0.75f, cx, cy + r * 0.75f, iconPaint);
                c.drawLine(cx + r * 0.65f, cy - r * 0.75f, cx + r * 0.65f, cy + r * 0.75f, iconPaint);
                iconPaint.setStyle(Paint.Style.FILL);
                c.drawCircle(cx - r * 0.65f, cy - r * 0.15f, r * 0.22f, iconPaint);
                c.drawCircle(cx, cy + r * 0.25f, r * 0.22f, iconPaint);
                c.drawCircle(cx + r * 0.65f, cy - r * 0.25f, r * 0.22f, iconPaint);
            }
        }

        @Override
        public void onBackdropUpdated() {
            postInvalidate();
        }
    }

    public static final class LiquidTouchpadView extends View implements LiquidGlassEngine.SurfaceListener {
        public interface PadListener {
            void onKey(String key, String direction);
            void onMouseMove(int dx, int dy);
            void onMouseClick(int buttons);
            void onMouseWheel(int wheel);
            void onHaptic(int ms);
        }

        private final LiquidGlassEngine engine;
        private PadListener listener;
        private final int[] winLoc = new int[2];
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Map<Integer, float[]> pointers = new HashMap<>();

        private boolean btMode = false;
        private float swipeStepPx;
        private int maxPointers = 0;
        private float startX, startY, accumX, accumY;
        private boolean moved = false;
        private boolean longPressing = false;
        private boolean pendingSingleTap = false;
        private boolean scrollActive = false;
        private float scrollY = 0f, scrollAccum = 0f;

        private boolean glowActive = false;
        private float glowX = 0f, glowY = 0f;
        private String flashEdge = "";
        private String centerTitle = "Touchpad";
        private String centerSub = "Swipe to navigate · Tap Select · 2-Finger Back";

        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Runnable singleTapFlush = () -> {
            if (!pendingSingleTap) return;
            pendingSingleTap = false;
            if (listener != null) {
                listener.onHaptic(10);
                listener.onKey("DPAD_CENTER", "SHORT");
            }
            flash("ok", "OK");
        };

        private final Runnable longPressRunnable = () -> {
            if (!moved && pointers.size() == 1 && maxPointers == 1) {
                flushSingleTapNow();
                longPressing = true;
                if (listener != null) {
                    listener.onHaptic(18);
                    if (btMode) {
                        listener.onMouseClick(2);
                        listener.onMouseClick(0);
                        flash("back", "Right Click");
                    } else {
                        listener.onKey("DPAD_CENTER", "START_LONG");
                        flash("ok", "Hold");
                    }
                }
            }
        };

        private final Runnable clearFlashRunnable = () -> {
            flashEdge = "";
            centerTitle = btMode ? "Mouse Trackpad" : "Touchpad";
            invalidate();
        };

        public LiquidTouchpadView(Context ctx, LiquidGlassEngine engine, PadListener listener) {
            super(ctx);
            this.engine = engine;
            this.listener = listener;
            this.swipeStepPx = engine.dp(34f);
            engine.addListener(this);

            dotPaint.setColor(0x36FFFFFF);
            titlePaint.setColor(0xEBFFFFFF);
            titlePaint.setTextAlign(Paint.Align.CENTER);
            titlePaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            titlePaint.setTextSize(engine.dp(15f));

            subPaint.setColor(0xA6FFFFFF);
            subPaint.setTextAlign(Paint.Align.CENTER);
            subPaint.setTextSize(engine.dp(11.5f));
        }

        public void setBtMode(boolean bt) {
            this.btMode = bt;
            this.centerTitle = bt ? "Mouse Trackpad" : "Touchpad";
            this.centerSub = bt
                    ? "Move cursor · Tap Click · 2-Finger Back"
                    : "Swipe to navigate · Tap Select · 2-Finger Back";
            invalidate();
        }

        public void setSwipeStepDp(float dpVal) {
            this.swipeStepPx = engine.dp(dpVal);
        }

        private void flushSingleTapNow() {
            if (!pendingSingleTap) return;
            handler.removeCallbacks(singleTapFlush);
            pendingSingleTap = false;
            if (listener != null) {
                listener.onHaptic(10);
                listener.onKey("DPAD_CENTER", "SHORT");
            }
            flash("ok", "OK");
        }

        private void flash(String edge, String label) {
            flashEdge = edge;
            if (label != null && !label.isEmpty()) centerTitle = label;
            handler.removeCallbacks(clearFlashRunnable);
            handler.postDelayed(clearFlashRunnable, 240L);
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            int idx = ev.getActionIndex();
            int pid = ev.getPointerId(idx);
            float stripLeft = getWidth() - engine.dp(46f);

            switch (action) {
                case MotionEvent.ACTION_DOWN: {
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    if (ev.getX() >= stripLeft) {
                        scrollActive = true;
                        scrollY = ev.getY();
                        scrollAccum = 0f;
                        return true;
                    }
                    pointers.put(pid, new float[]{ev.getX(), ev.getY()});
                    maxPointers = Math.max(maxPointers, pointers.size());
                    if (pendingSingleTap) {
                        handler.removeCallbacks(singleTapFlush);
                    }
                    startX = ev.getX();
                    startY = ev.getY();
                    accumX = 0f;
                    accumY = 0f;
                    moved = false;
                    longPressing = false;
                    glowActive = true;
                    glowX = ev.getX();
                    glowY = ev.getY();
                    handler.removeCallbacks(longPressRunnable);
                    handler.postDelayed(longPressRunnable, 460L);
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_POINTER_DOWN: {
                    if (scrollActive) return true;
                    pointers.put(pid, new float[]{ev.getX(idx), ev.getY(idx)});
                    maxPointers = Math.max(maxPointers, pointers.size());
                    moved = false;
                    handler.removeCallbacks(longPressRunnable);
                    flushSingleTapNow();
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (scrollActive) {
                        float dy = ev.getY() - scrollY;
                        scrollY = ev.getY();
                        scrollAccum += dy;
                        float step = engine.dp(24f);
                        if (Math.abs(scrollAccum) >= step && listener != null) {
                            listener.onHaptic(8);
                            if (btMode) {
                                listener.onMouseWheel(scrollAccum > 0 ? -1 : 1);
                            } else {
                                listener.onKey(scrollAccum > 0 ? "DPAD_DOWN" : "DPAD_UP", "SHORT");
                            }
                            flash(scrollAccum > 0 ? "bottom" : "top", "");
                            scrollAccum = 0f;
                        }
                        return true;
                    }
                    if (pointers.size() == 1 && maxPointers == 1 && !longPressing) {
                        int pIndex = ev.findPointerIndex(pointers.keySet().iterator().next());
                        if (pIndex < 0) return true;
                        float x = ev.getX(pIndex);
                        float y = ev.getY(pIndex);
                        float[] prev = pointers.get(ev.getPointerId(pIndex));
                        if (prev == null) return true;
                        float dx = x - prev[0];
                        float dy = y - prev[1];
                        prev[0] = x;
                        prev[1] = y;
                        glowX = x;
                        glowY = y;

                        if (Math.hypot(x - startX, y - startY) > engine.dp(10f)) {
                            moved = true;
                            handler.removeCallbacks(longPressRunnable);
                            flushSingleTapNow();
                        }

                        if (btMode && listener != null) {
                            float gain = swipeStepPx <= engine.dp(24f) ? 1.85f : (swipeStepPx >= engine.dp(50f) ? 0.85f : 1.3f);
                            int mx = Math.max(-120, Math.min(120, Math.round(dx * gain)));
                            int my = Math.max(-120, Math.min(120, Math.round(dy * gain)));
                            if (mx != 0 || my != 0) listener.onMouseMove(mx, my);
                            invalidate();
                            return true;
                        }

                        accumX += dx;
                        accumY += dy;
                        if (Math.abs(accumX) >= swipeStepPx || Math.abs(accumY) >= swipeStepPx) {
                            if (listener != null) listener.onHaptic(10);
                            if (Math.abs(accumX) >= Math.abs(accumY)) {
                                if (accumX > 0) {
                                    if (listener != null) listener.onKey("DPAD_RIGHT", "SHORT");
                                    flash("right", "");
                                } else {
                                    if (listener != null) listener.onKey("DPAD_LEFT", "SHORT");
                                    flash("left", "");
                                }
                            } else {
                                if (accumY > 0) {
                                    if (listener != null) listener.onKey("DPAD_DOWN", "SHORT");
                                    flash("bottom", "");
                                } else {
                                    if (listener != null) listener.onKey("DPAD_UP", "SHORT");
                                    flash("top", "");
                                }
                            }
                            accumX = 0f;
                            accumY = 0f;
                        }
                        invalidate();
                    }
                    return true;
                }
                case MotionEvent.ACTION_POINTER_UP:
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (scrollActive && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                        scrollActive = false;
                        return true;
                    }
                    pointers.remove(pid);
                    handler.removeCallbacks(longPressRunnable);
                    if (pointers.isEmpty()) {
                        glowActive = false;
                        if (action != MotionEvent.ACTION_CANCEL) {
                            if (longPressing) {
                                if (!btMode && listener != null) {
                                    listener.onKey("DPAD_CENTER", "END_LONG");
                                }
                                longPressing = false;
                            } else if (!moved) {
                                if (btMode) {
                                    flushSingleTapNow();
                                    if (maxPointers >= 2) {
                                        if (listener != null) {
                                            listener.onHaptic(12);
                                            listener.onKey("BACK", "SHORT");
                                        }
                                        flash("back", "Back");
                                    } else {
                                        if (listener != null) {
                                            listener.onHaptic(10);
                                            listener.onMouseClick(1);
                                            listener.onMouseClick(0);
                                        }
                                        flash("ok", "Click");
                                    }
                                } else if (maxPointers >= 2) {
                                    flushSingleTapNow();
                                    if (listener != null) {
                                        listener.onHaptic(12);
                                        listener.onKey("BACK", "SHORT");
                                    }
                                    flash("back", "Back");
                                } else if (pendingSingleTap) {
                                    pendingSingleTap = false;
                                    handler.removeCallbacks(singleTapFlush);
                                    if (listener != null) {
                                        listener.onHaptic(12);
                                        listener.onKey("MEDIA_PLAY_PAUSE", "SHORT");
                                    }
                                    flash("ok", "Play / Pause");
                                } else {
                                    pendingSingleTap = true;
                                    handler.postDelayed(singleTapFlush, 240L);
                                }
                            }
                        } else if (longPressing && !btMode && listener != null) {
                            listener.onKey("DPAD_CENTER", "END_LONG");
                            longPressing = false;
                        }
                        maxPointers = 0;
                        invalidate();
                    }
                    return true;
                }
                default:
                    return super.onTouchEvent(ev);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float rad = engine.dp(22f);
            getLocationInWindow(winLoc);
            engine.drawGlassSurface(canvas, w, h, rad, winLoc[0], winLoc[1], 0f, false);

            // Subtle tactile reticle dots
            float spacing = engine.dp(20f);
            float maxX = w - engine.dp(52f);
            for (float x = engine.dp(22f); x < maxX; x += spacing) {
                for (float y = engine.dp(22f); y < h - engine.dp(20f); y += spacing) {
                    float dist = (float) Math.hypot(x - maxX * 0.5f, y - h * 0.5f);
                    float maxDist = Math.min(maxX, h) * 0.52f;
                    if (dist < maxDist) {
                        int a = Math.round(52 * (1f - dist / maxDist));
                        dotPaint.setColor((a << 24) | 0xFFFFFF);
                        canvas.drawCircle(x, y, engine.dp(1.0f), dotPaint);
                    }
                }
            }

            // Touch glow
            if (glowActive) {
                Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
                float gr = engine.dp(56f);
                gp.setShader(new RadialGradient(glowX, glowY, gr, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                canvas.drawCircle(glowX, glowY, gr, gp);
            }

            // Edge flash feedback
            if (!flashEdge.isEmpty()) {
                Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
                fp.setStyle(Paint.Style.STROKE);
                fp.setStrokeWidth(engine.dp(3.0f));
                fp.setColor("back".equals(flashEdge) ? 0xCCFBBF24 : 0xCCFFFFFF);
                canvas.drawRoundRect(new RectF(engine.dp(2f), engine.dp(2f), w - engine.dp(2f), h - engine.dp(2f)), rad, rad, fp);
            }

            // Center label
            float textCx = (w - engine.dp(38f)) * 0.5f;
            canvas.drawText(centerTitle, textCx, h * 0.47f, titlePaint);
            canvas.drawText(centerSub, textCx, h * 0.58f, subPaint);

            // Edge scroll strip
            RectF strip = new RectF(w - engine.dp(40f), engine.dp(10f), w - engine.dp(10f), h - engine.dp(10f));
            Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
            sp.setColor(0x1EFFFFFF);
            canvas.drawRoundRect(strip, engine.dp(15f), engine.dp(15f), sp);
            Paint sRim = new Paint(Paint.ANTI_ALIAS_FLAG);
            sRim.setStyle(Paint.Style.STROKE);
            sRim.setStrokeWidth(engine.dp(0.9f));
            sRim.setColor(0x3DFFFFFF);
            canvas.drawRoundRect(strip, engine.dp(15f), engine.dp(15f), sRim);

            Paint dp = new Paint(Paint.ANTI_ALIAS_FLAG);
            dp.setColor(0x88FFFFFF);
            float sx = strip.centerX();
            float sy = strip.centerY();
            canvas.drawCircle(sx, sy - engine.dp(8f), engine.dp(2f), dp);
            canvas.drawCircle(sx, sy, engine.dp(2f), dp);
            canvas.drawCircle(sx, sy + engine.dp(8f), engine.dp(2f), dp);
        }

        @Override
        public void onBackdropUpdated() {
            postInvalidate();
        }
    }

    public static final class LiquidClickpadView extends View implements LiquidGlassEngine.SurfaceListener {
        public interface PadKeyListener {
            void onKey(String key, String dir);
            void onHaptic(int ms);
        }

        private final LiquidGlassEngine engine;
        private PadKeyListener listener;
        private final int[] winLoc = new int[2];
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);

        private String activeKey = "";
        private boolean holding = false;

        private final Runnable holdRun = () -> {
            if (activeKey.isEmpty() || listener == null) return;
            holding = true;
            listener.onHaptic(18);
            listener.onKey(activeKey, "START_LONG");
        };

        public LiquidClickpadView(Context ctx, LiquidGlassEngine engine, PadKeyListener listener) {
            super(ctx);
            this.engine = engine;
            this.listener = listener;
            engine.addListener(this);
            txt.setColor(0xFFF5F5F7);
            txt.setTextAlign(Paint.Align.CENTER);
            txt.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            txt.setTextSize(engine.dp(15f));
        }

        private String hitTestKey(float x, float y) {
            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f;
            float r = Math.min(cx, cy);
            float dx = x - cx;
            float dy = y - cy;
            float dist = (float) Math.hypot(dx, dy);
            if (dist <= r * 0.36f) return "DPAD_CENTER";
            if (Math.abs(dx) > Math.abs(dy)) return dx > 0 ? "DPAD_RIGHT" : "DPAD_LEFT";
            return dy > 0 ? "DPAD_DOWN" : "DPAD_UP";
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    activeKey = hitTestKey(ev.getX(), ev.getY());
                    holding = false;
                    handler.postDelayed(holdRun, 420L);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    handler.removeCallbacks(holdRun);
                    if (!activeKey.isEmpty() && listener != null) {
                        if (holding) {
                            listener.onKey(activeKey, "END_LONG");
                        } else {
                            listener.onHaptic(10);
                            listener.onKey(activeKey, "SHORT");
                        }
                    }
                    activeKey = "";
                    holding = false;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(holdRun);
                    if (holding && !activeKey.isEmpty() && listener != null) {
                        listener.onKey(activeKey, "END_LONG");
                    }
                    activeKey = "";
                    holding = false;
                    invalidate();
                    return true;
                default:
                    return super.onTouchEvent(ev);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float size = Math.min(Math.min(w, h), engine.dp(250f));
            if (size <= 0) return;

            float left = (w - size) * 0.5f;
            float top = (h - size) * 0.5f;
            int save = canvas.save();
            canvas.translate(left, top);
            getLocationInWindow(winLoc);
            engine.drawGlassSurface(canvas, size, size, size * 0.28f, (int) (winLoc[0] + left), (int) (winLoc[1] + top), 0.02f, false);

            float c = size * 0.5f;
            float okHalf = size * 0.18f;
            RectF okRect = new RectF(c - okHalf, c - okHalf, c + okHalf, c + okHalf);
            Path okPath = new Path();
            LiquidGlassEngine.addSquirclePath(okPath, okRect, okHalf * 0.58f);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor("DPAD_CENTER".equals(activeKey) ? 0x48FFFFFF : 0x24FFFFFF);
            canvas.drawPath(okPath, paint);

            Paint okRim = new Paint(Paint.ANTI_ALIAS_FLAG);
            okRim.setStyle(Paint.Style.STROKE);
            okRim.setStrokeWidth(engine.dp(1.0f));
            okRim.setColor(0x55FFFFFF);
            canvas.drawPath(okPath, okRim);

            canvas.drawText("OK", c, c - (txt.descent() + txt.ascent()) * 0.5f, txt);

            Paint chev = new Paint(Paint.ANTI_ALIAS_FLAG);
            chev.setStyle(Paint.Style.STROKE);
            chev.setStrokeCap(Paint.Cap.ROUND);
            chev.setStrokeJoin(Paint.Join.ROUND);
            chev.setStrokeWidth(engine.dp(2.3f));
            float off = size * 0.36f;
            float cr = engine.dp(6.5f);

            drawChev(canvas, chev, c, c - off, 0, cr, "DPAD_UP".equals(activeKey));
            drawChev(canvas, chev, c, c + off, 180, cr, "DPAD_DOWN".equals(activeKey));
            drawChev(canvas, chev, c - off, c, 270, cr, "DPAD_LEFT".equals(activeKey));
            drawChev(canvas, chev, c + off, c, 90, cr, "DPAD_RIGHT".equals(activeKey));
            canvas.restoreToCount(save);
        }

        private void drawChev(Canvas c, Paint p, float x, float y, float deg, float r, boolean active) {
            p.setColor(active ? 0xFFFFFFFF : 0xB8FFFFFF);
            c.save();
            c.translate(x, y);
            c.rotate(deg);
            Path path = new Path();
            path.moveTo(-r, r * 0.5f);
            path.lineTo(0, -r * 0.5f);
            path.lineTo(r, r * 0.5f);
            c.drawPath(path, p);
            c.restore();
        }

        @Override
        public void onBackdropUpdated() {
            postInvalidate();
        }
    }

    public static final class LiquidAppIconView extends View {
        private final LiquidGlassEngine engine;
        private final String appId;
        private final String appLink;
        private final String fallbackBadge;
        private final int brandColor;
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txtPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path glyphPath = new Path();

        public LiquidAppIconView(Context ctx, LiquidGlassEngine engine, String appId, String appLink, String badge, int brandColor) {
            super(ctx);
            this.engine = engine;
            this.appId = appId != null ? appId.toLowerCase(java.util.Locale.US) : "";
            this.appLink = appLink != null ? appLink.toLowerCase(java.util.Locale.US) : "";
            this.fallbackBadge = badge != null && !badge.isEmpty() ? badge : "TV";
            this.brandColor = brandColor;
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(engine.dp(1.0f));
            fgPaint.setStrokeCap(Paint.Cap.ROUND);
            fgPaint.setStrokeJoin(Paint.Join.ROUND);
            txtPaint.setColor(0xFFFFFFFF);
            txtPaint.setTextAlign(Paint.Align.CENTER);
            txtPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float s = Math.min(w, h);
            if (s <= 0) return;

            float rad = s * 0.28f;
            rect.set(0, 0, s, s);

            int topCol = Color.argb(235,
                    Math.min(255, Color.red(brandColor) + 26),
                    Math.min(255, Color.green(brandColor) + 26),
                    Math.min(255, Color.blue(brandColor) + 26));
            int botCol = Color.argb(245,
                    Math.max(0, Math.round(Color.red(brandColor) * 0.65f)),
                    Math.max(0, Math.round(Color.green(brandColor) * 0.65f)),
                    Math.max(0, Math.round(Color.blue(brandColor) * 0.65f)));
            bgPaint.setShader(new android.graphics.LinearGradient(0, 0, s, s, topCol, botCol, Shader.TileMode.CLAMP));
            LiquidGlassEngine.addSquirclePath(glyphPath, rect, rad);
            canvas.drawPath(glyphPath, bgPaint);

            rimPaint.setShader(new android.graphics.LinearGradient(0, 0, s, s, 0x88FFFFFF, 0x26FFFFFF, Shader.TileMode.CLAMP));
            rect.inset(engine.dp(0.5f), engine.dp(0.5f));
            LiquidGlassEngine.addSquirclePath(glyphPath, rect, rad);
            canvas.drawPath(glyphPath, rimPaint);

            float cx = s * 0.5f;
            float cy = s * 0.5f;
            fgPaint.setColor(0xFFFFFFFF);

            String key = appId + " " + appLink;
            if (key.contains("youtube")) {
                // Rounded screen + play triangle
                fgPaint.setStyle(Paint.Style.FILL);
                float pw = s * 0.24f;
                float ph = s * 0.22f;
                glyphPath.reset();
                glyphPath.moveTo(cx - pw * 0.45f, cy - ph);
                glyphPath.lineTo(cx + pw * 0.85f, cy);
                glyphPath.lineTo(cx - pw * 0.45f, cy + ph);
                glyphPath.close();
                canvas.drawPath(glyphPath, fgPaint);
            } else if (key.contains("netflix")) {
                // Bold ribbon N
                fgPaint.setStyle(Paint.Style.STROKE);
                fgPaint.setStrokeWidth(s * 0.11f);
                float dx = s * 0.17f;
                float dy = s * 0.24f;
                glyphPath.reset();
                glyphPath.moveTo(cx - dx, cy + dy);
                glyphPath.lineTo(cx - dx, cy - dy);
                glyphPath.lineTo(cx + dx, cy + dy);
                glyphPath.lineTo(cx + dx, cy - dy);
                canvas.drawPath(glyphPath, fgPaint);
            } else if (key.contains("prime")) {
                // Play triangle + Prime smile arc
                fgPaint.setStyle(Paint.Style.FILL);
                float pw = s * 0.18f;
                float ph = s * 0.16f;
                glyphPath.reset();
                glyphPath.moveTo(cx - pw * 0.4f, cy - ph - s * 0.04f);
                glyphPath.lineTo(cx + pw * 0.8f, cy - s * 0.04f);
                glyphPath.lineTo(cx - pw * 0.4f, cy + ph - s * 0.04f);
                glyphPath.close();
                canvas.drawPath(glyphPath, fgPaint);
                fgPaint.setStyle(Paint.Style.STROKE);
                fgPaint.setStrokeWidth(s * 0.07f);
                RectF arc = new RectF(cx - s * 0.24f, cy + s * 0.02f, cx + s * 0.24f, cy + s * 0.28f);
                canvas.drawArc(arc, 18f, 144f, false, fgPaint);
            } else if (key.contains("disney")) {
                // Stylized D+ with magic arc above
                fgPaint.setStyle(Paint.Style.STROKE);
                fgPaint.setStrokeWidth(s * 0.065f);
                RectF arc = new RectF(cx - s * 0.26f, cy - s * 0.28f, cx + s * 0.26f, cy + s * 0.06f);
                canvas.drawArc(arc, 200f, 140f, false, fgPaint);
                txtPaint.setTextSize(s * 0.36f);
                canvas.drawText("D+", cx, cy + s * 0.20f, txtPaint);
            } else if (key.contains("spotify")) {
                // 3 curved soundwave arcs
                fgPaint.setStyle(Paint.Style.STROKE);
                for (int i = 0; i < 3; i++) {
                    fgPaint.setStrokeWidth(s * (0.085f - i * 0.012f));
                    float r = s * (0.34f - i * 0.08f);
                    float yOff = s * (0.08f + i * 0.06f);
                    RectF arc = new RectF(cx - r, cy - r + yOff, cx + r, cy + r + yOff);
                    canvas.drawArc(arc, -124f, 68f, false, fgPaint);
                }
            } else if (key.contains("plex")) {
                // Bold chevron >
                fgPaint.setStyle(Paint.Style.STROKE);
                fgPaint.setStrokeWidth(s * 0.14f);
                float dx = s * 0.14f;
                float dy = s * 0.22f;
                glyphPath.reset();
                glyphPath.moveTo(cx - dx, cy - dy);
                glyphPath.lineTo(cx + dx, cy);
                glyphPath.lineTo(cx - dx, cy + dy);
                canvas.drawPath(glyphPath, fgPaint);
            } else if (key.contains("play.google") || key.contains("playstore")) {
                // Play Store prism triangle
                fgPaint.setStyle(Paint.Style.STROKE);
                fgPaint.setStrokeWidth(s * 0.08f);
                float pw = s * 0.22f;
                float ph = s * 0.23f;
                glyphPath.reset();
                glyphPath.moveTo(cx - pw * 0.5f, cy - ph);
                glyphPath.lineTo(cx + pw * 0.9f, cy);
                glyphPath.lineTo(cx - pw * 0.5f, cy + ph);
                glyphPath.close();
                canvas.drawPath(glyphPath, fgPaint);
            } else if (key.contains("settings")) {
                // Crisp gear icon
                fgPaint.setStyle(Paint.Style.STROKE);
                fgPaint.setStrokeWidth(s * 0.08f);
                canvas.drawCircle(cx, cy, s * 0.16f, fgPaint);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4.0;
                    float x1 = cx + (float) Math.cos(a) * s * 0.21f;
                    float y1 = cy + (float) Math.sin(a) * s * 0.21f;
                    float x2 = cx + (float) Math.cos(a) * s * 0.28f;
                    float y2 = cy + (float) Math.sin(a) * s * 0.28f;
                    canvas.drawLine(x1, y1, x2, y2, fgPaint);
                }
            } else {
                // Clean TV/App monogram
                txtPaint.setTextSize(s * 0.38f);
                String monogram = fallbackBadge.length() > 2 ? fallbackBadge.substring(0, 2) : fallbackBadge;
                canvas.drawText(monogram, cx, cy - (txtPaint.descent() + txtPaint.ascent()) * 0.5f, txtPaint);
            }
        }
    }
}
