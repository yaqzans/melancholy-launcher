package nickrout.lenslauncher.ui;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.NinePatchDrawable;
import android.os.Build;
import androidx.core.content.ContextCompat;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.Animation;
import android.view.animation.Transformation;

import java.util.ArrayList;

import nickrout.lenslauncher.R;
import nickrout.lenslauncher.model.App;
import nickrout.lenslauncher.model.AppPersistent;
import nickrout.lenslauncher.model.Grid;
import nickrout.lenslauncher.util.AppUtil;
import nickrout.lenslauncher.util.LensCalculator;
import nickrout.lenslauncher.util.Settings;
import nickrout.lenslauncher.util.UsageTracker;
import nickrout.lenslauncher.util.NotificationDots;

/**
 * Created by nickrout on 2016/04/02.
 */
public class LensView extends View implements GridAccessibility.Host {

    private static final String TAG = "LensView";
    private static final float EDGE_STRIP_DP = 16f;     // Back-gesture strip at the side edges
    // critically damped spring, normalised to end at 1: quick start, soft settle, no overshoot
    private static final android.view.animation.Interpolator SPRING = new android.view.animation.Interpolator() {
        @Override
        public float getInterpolation(float t) {
            float k = 7f;
            float end = 1f - (1f + k) * (float) Math.exp(-k);
            return (1f - (1f + k * t) * (float) Math.exp(-k * t)) / end;
        }
    };
    private static final float FLICK_DP_PER_S = 1800f;  // lift faster than this = cancel

    private Paint mPaintIcons;
    private Paint mPaintCircles;
    private Paint mPaintTouchSelection;
    private Paint mPaintText;
    private Paint mPaintNewAppTag;
    private Paint mPaintHalo;
    private Paint mPaintHaloGap;
    private Paint mPaintHaloGlow; // its colour and width; RingGlow draws it
    private final RingGlow mRingGlow = new RingGlow();
    private int mHaloStyle = 0;
    private boolean mReducedMotion = false;

    // Home style "Tray": a soft graphite (or light) surface behind the grid
    private boolean mTray = false;
    private boolean mLightInk = false;
    private final Paint mPaintTrayFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPaintTrayEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mTrayRect = new RectF();
    private final android.graphics.Path mTrayClip = new android.graphics.Path();

    private int mPageColor = 0; // Light mode: a solid warm page instead of the wallpaper (0 = wallpaper)

    // Settings > Try a photo as wallpaper: the photo is behind home, so the Background colour must not cover it
    private boolean mPreviewingWallpaper = false;

    public void setPreviewingWallpaper(boolean on) {
        mPreviewingWallpaper = on;
        invalidate();
    }

    public void setPageColor(int color) {
        if (color != mPageColor) {
            mPageColor = color;
            invalidate();
        }
    }

    public void setTray(boolean tray) {
        if (tray != mTray) {
            mTray = tray;
            invalidate();
        }
    }

    // ---- Adjust on home: tune the magnifier on the real grid. Pinch with two fingers
    // for icon size; a ring around the magnifier shows its strength, drag the ring's dot outward or inward to change it;
    // one finger anywhere else moves the magnifier to look at other apps. Values are saved as they change.

    public interface AdjustListener {
        void onHoldEmpty();

        void onAdjustLabel(String label);
    }

    private static final long HOLD_EMPTY_MS = 650;
    private static final float RING_MIN_DP = 44f;
    private static final float RING_MAX_DP = 150f;
    private AdjustListener mAdjustListener;
    private boolean mAdjusting = false;
    private int mAdjustMode = 0; // 0 none, 1 moving the magnifier, 2 dragging the ring, 3 pinching
    private float mPinchStartSpan = 0f;
    private float mPinchStartSize = 0f;
    private final Paint mPaintRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable mHoldEmpty = new Runnable() {
        @Override
        public void run() {
            if (mAdjustListener != null && mFingerDriving && !mMoving && !mJoystickDriving) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                mFingerDriving = false;
                mAdjustListener.onHoldEmpty();
            }
        }
    };

    public void setAdjustListener(AdjustListener listener) {
        mAdjustListener = listener;
    }

    public boolean isAdjusting() {
        return mAdjusting;
    }

    // ---- the demo when adjust opens: the dot slides out (stronger) and in (softer) and back, the magnifier changing
    // with it, so it is obvious the dot moves and what each way does. A preview only: nothing is saved.
    private float mDemoStrength = Float.NaN;
    private android.animation.ValueAnimator mDemo;
    private final Paint mPaintDemoText = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float currentDistortion() {
        return Float.isNaN(mDemoStrength) ? mSettings.getFloat(Settings.KEY_DISTORTION_FACTOR) : mDemoStrength;
    }

    private void startDemo() {
        stopDemo();
        final float base = mSettings.getFloat(Settings.KEY_DISTORTION_FACTOR);
        final float max = Settings.MIN_DISTORTION_FACTOR + Settings.MAX_DISTORTION_FACTOR / 2f;
        final float min = Settings.MIN_DISTORTION_FACTOR;
        mDemo = android.animation.ValueAnimator.ofFloat(0f, 1f);
        mDemo.setDuration(3200);
        mDemo.setStartDelay(500);
        mDemo.setInterpolator(new android.view.animation.LinearInterpolator());
        mDemo.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                float t = (float) a.getAnimatedValue();
                float v;
                if (t < 0.35f) {
                    v = base + (max - base) * ease(t / 0.35f);          // out: stronger
                } else if (t < 0.75f) {
                    v = max + (min - max) * ease((t - 0.35f) / 0.4f);   // in: softer
                } else {
                    v = min + (base - min) * ease((t - 0.75f) / 0.25f); // back to yours
                }
                mDemoStrength = v;
                invalidate();
            }
        });
        mDemo.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                mDemoStrength = Float.NaN;
                label(getContext().getString(R.string.adjust_hint));
                invalidate();
            }
        });
        label(getContext().getString(R.string.adjust_demo));
        mDemo.start();
    }

    private static float ease(float x) {
        return (float) (0.5 - 0.5 * Math.cos(Math.PI * Math.max(0f, Math.min(1f, x))));
    }

    private void stopDemo() {
        if (mDemo != null) {
            mDemo.cancel(); // onAnimationEnd clears the preview value
            mDemo = null;
        }
        mDemoStrength = Float.NaN;
    }

    public void setAdjusting(boolean on) {
        removeCallbacks(mHoldEmpty);
        stopDemo();
        clearAnimation();
        mAdjusting = on;
        mMoving = false;
        mFingerDriving = false;
        mJoystickDriving = false;
        mSelectIndex = -1;
        if (on) {
            // the magnifier rests in the middle of the grid, fully open, so every change shows at once
            mTouchX = mGridArea.isEmpty() ? getWidth() / 2f : mGridArea.centerX();
            mTouchY = mGridArea.isEmpty() ? getHeight() / 2f : mGridArea.centerY();
            mAnimationMultiplier = 1f;
            startDemo();
        } else {
            mTouchX = -Float.MAX_VALUE;
            mTouchY = -Float.MAX_VALUE;
            mAnimationMultiplier = 0f;
        }
        invalidate();
    }

    private float ringRadius() {
        float d = getResources().getDisplayMetrics().density;
        float max = Settings.MIN_DISTORTION_FACTOR + Settings.MAX_DISTORTION_FACTOR / 2f;
        float t = (currentDistortion() - Settings.MIN_DISTORTION_FACTOR)
                / (max - Settings.MIN_DISTORTION_FACTOR);
        return (RING_MIN_DP + Math.max(0f, Math.min(1f, t)) * (RING_MAX_DP - RING_MIN_DP)) * d;
    }

    // the ring's dot sits on the side facing the middle of the screen, so it is never off screen
    private float[] ringHandle() {
        float r = ringRadius();
        double angle = Math.atan2(getHeight() / 2f - mTouchY, getWidth() / 2f - mTouchX);
        if (Math.hypot(getWidth() / 2f - mTouchX, getHeight() / 2f - mTouchY) < 1) {
            angle = 0;
        }
        return new float[]{(float) (mTouchX + Math.cos(angle) * r), (float) (mTouchY + Math.sin(angle) * r)};
    }

    private boolean adjustTouch(MotionEvent e) {
        float d = getResources().getDisplayMetrics().density;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && mDemo != null) {
            stopDemo(); // a touch means they have got it: hand over at once
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float[] h = ringHandle();
                mAdjustMode = Math.hypot(e.getX() - h[0], e.getY() - h[1]) < 30 * d ? 2 : 1;
                if (mAdjustMode == 1) {
                    mTouchX = e.getX();
                    mTouchY = e.getY();
                }
                break;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                if (e.getPointerCount() == 2) {
                    mAdjustMode = 3;
                    mPinchStartSpan = span(e);
                    mPinchStartSize = mSettings.getFloat(Settings.KEY_ICON_SIZE);
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                if (mAdjustMode == 3 && e.getPointerCount() >= 2 && mPinchStartSpan > 0) {
                    float size = mPinchStartSize * span(e) / mPinchStartSpan;
                    size = Math.round(Math.max(Settings.MIN_ICON_SIZE, Math.min(Settings.MIN_ICON_SIZE + Settings.MAX_ICON_SIZE, size)));
                    if (size != mSettings.getFloat(Settings.KEY_ICON_SIZE)) {
                        mSettings.save(Settings.KEY_ICON_SIZE, size);
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    label(getContext().getString(R.string.adjust_size, (int) size));
                } else if (mAdjustMode == 2) {
                    float r = (float) Math.hypot(e.getX() - mTouchX, e.getY() - mTouchY) / d;
                    float t = Math.max(0f, Math.min(1f, (r - RING_MIN_DP) / (RING_MAX_DP - RING_MIN_DP)));
                    float max = Settings.MIN_DISTORTION_FACTOR + Settings.MAX_DISTORTION_FACTOR / 2f;
                    float strength = Math.round((Settings.MIN_DISTORTION_FACTOR + t * (max - Settings.MIN_DISTORTION_FACTOR)) * 10f) / 10f;
                    mSettings.save(Settings.KEY_DISTORTION_FACTOR, strength);
                    label(getContext().getString(R.string.adjust_strength, String.valueOf(strength)));
                } else if (mAdjustMode == 1) {
                    mTouchX = e.getX();
                    mTouchY = e.getY();
                }
                invalidate();
                break;
            }
            case MotionEvent.ACTION_POINTER_UP:
                if (mAdjustMode == 3) {
                    mAdjustMode = 0; // the other finger stays down: do not jump the magnifier to it
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mAdjustMode = 0;
                break;
        }
        return true;
    }

    private static float span(MotionEvent e) {
        return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
    }

    private void label(String s) {
        if (mAdjustListener != null) {
            mAdjustListener.onAdjustLabel(s);
        }
    }

    private void drawAdjustRing(Canvas canvas) {
        if (!mAdjusting) {
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        int accent = androidx.core.content.ContextCompat.getColor(getContext(), R.color.brandAccent);
        mPaintRing.setStyle(Paint.Style.STROKE);
        mPaintRing.setStrokeWidth(2f * d);
        mPaintRing.setColor(accent);
        canvas.drawCircle(mTouchX, mTouchY, ringRadius(), mPaintRing);
        float[] h = ringHandle();
        mPaintRing.setStyle(Paint.Style.FILL);
        canvas.drawCircle(h[0], h[1], 11f * d, mPaintRing);
        // arrows on both sides of the dot, along the ring's radius: "stronger" out, "softer" in
        double a = Math.atan2(h[1] - mTouchY, h[0] - mTouchX);
        float ux = (float) Math.cos(a);
        float uy = (float) Math.sin(a);
        mPaintRing.setStyle(Paint.Style.STROKE);
        mPaintRing.setStrokeWidth(2f * d);
        mPaintRing.setStrokeCap(Paint.Cap.ROUND);
        chevron(canvas, h[0] + ux * 22 * d, h[1] + uy * 22 * d, ux, uy, d);
        chevron(canvas, h[0] - ux * 22 * d, h[1] - uy * 22 * d, -ux, -uy, d);
        mPaintDemoText.setColor(0xFFF5F5F7);
        mPaintDemoText.setTextSize(11f * getResources().getDisplayMetrics().scaledDensity);
        mPaintDemoText.setTextAlign(Paint.Align.CENTER);
        demoLabel(canvas, getContext().getString(R.string.adjust_stronger), h[0] + ux * 50 * d, h[1] + uy * 50 * d, d);
        demoLabel(canvas, getContext().getString(R.string.adjust_softer), h[0] - ux * 50 * d, h[1] - uy * 50 * d, d);
    }

    // a word on a small dark pill, so it reads over any app icon
    private void demoLabel(Canvas canvas, String t, float x, float y, float d) {
        float w = mPaintDemoText.measureText(t) / 2f + 7 * d;
        mPaintRing.setStyle(Paint.Style.FILL);
        int keep = mPaintRing.getColor();
        mPaintRing.setColor(0xCC141416);
        canvas.drawRoundRect(x - w, y - 10 * d, x + w, y + 8 * d, 9 * d, 9 * d, mPaintRing);
        mPaintRing.setColor(keep);
        canvas.drawText(t, x, y + 3.5f * d, mPaintDemoText);
    }

    // a small arrow head at (x, y) pointing along (ux, uy)
    private void chevron(Canvas canvas, float x, float y, float ux, float uy, float d) {
        float s = 6f * d;
        float px = -uy;
        float py = ux;
        canvas.drawLine(x, y, x - ux * s + px * s, y - uy * s + py * s, mPaintRing);
        canvas.drawLine(x, y, x - ux * s - px * s, y - uy * s - py * s, mPaintRing);
    }

    // Tray: the icons are laid out inside the tray, and the tray is drawn TRAY_PAD around the icons on every side, so
    // the space between the tray edge and the icons is the same at the top, bottom, left and right.
    private static final float TRAY_MARGIN = 12f; // dp from the screen edge to the tray
    private static final float TRAY_PAD = 16f;    // dp from the tray edge to the icons

    private float trayX() {
        return mTray && mDrawType == DrawType.APPS ? (TRAY_MARGIN + TRAY_PAD) * getResources().getDisplayMetrics().density : 0f;
    }

    private float trayY() {
        return mTray && mDrawType == DrawType.APPS ? (TRAY_PAD - 8f) * getResources().getDisplayMetrics().density : 0f;
    }

    // the grid for this frame: one place, so drawing, tapping, the launch animation and the magnet always agree
    private Grid gridFor(float gridTop, float gridBottom, int itemCount) {
        return cachedGrid((int) (getWidth() - (mInsets.left + mInsets.right) - 2 * trayX()),
                (int) (getHeight() - (gridTop + gridBottom) - 2 * trayY()), itemCount);
    }

    private void drawTray(Canvas canvas) {
        if (!mTray || mGridArea.isEmpty() || mApps == null || mApps.isEmpty()) {
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        mPaintTrayFill.setColor(mPageColor != 0 ? Color.argb(14, 36, 34, 31) // a faint graphite tint on the light page
                : mLightInk ? Color.argb(115, 255, 255, 255) : Color.argb(140, 20, 19, 21));
        mPaintTrayEdge.setStyle(Paint.Style.STROKE);
        mPaintTrayEdge.setStrokeWidth(1f * d);
        mPaintTrayEdge.setColor(mLightInk ? Color.argb(52, 0, 0, 0) : Color.argb(48, 245, 245, 247));
        iconArea(TRAY_PAD * d, mTrayRect);
        float r = 30 * d;
        growTrayForLetters(r);
        canvas.drawRoundRect(mTrayRect, r, r, mPaintTrayFill);
        canvas.drawRoundRect(mTrayRect, r, r, mPaintTrayEdge);
        mTrayClip.rewind();
        mTrayClip.addRoundRect(mTrayRect, r, r, android.graphics.Path.Direction.CW);
    }

    // the rectangle around the actual icons, grown by pad on every side (the tray is this with pad = TRAY_PAD)
    private void iconArea(float pad, RectF out) {
        Grid g = gridFor(mGridArea.top, getHeight() - mGridArea.bottom, gridCount());
        int cols = Math.max(1, g.getItemCountHorizontal());
        int rows = Math.max(1, g.getItemCountVertical());
        float iconLeft = mInsets.left + trayX() + g.getSpacingHorizontal();
        float iconTop = mGridArea.top + trayY() + g.getSpacingVertical();
        float iconRight = iconLeft + cols * g.getItemSize() + (cols - 1) * g.getSpacingHorizontal();
        float iconBottom = iconTop + rows * g.getItemSize() + (rows - 1) * g.getSpacingVertical();
        out.set(iconLeft - pad, iconTop - pad, iconRight + pad, iconBottom + pad);
    }

    // where a finger may start the magnifier: inside the tray only (or, with no tray, right around the icons).
    // Everywhere else belongs to the joystick, so a thumb resting near the edge or below the tray never magnifies.
    private boolean fingerMayStart(float x, float y) {
        if (mGridArea.isEmpty() || mApps == null || mApps.isEmpty()) {
            return false;
        }
        if (mTray && !mTrayRect.isEmpty()) {
            return mTrayRect.contains(x, y); // as big as it is drawn, letters included
        }
        RectF r = new RectF();
        iconArea((mTray ? TRAY_PAD : 8f) * getResources().getDisplayMetrics().density, r);
        return r.contains(x, y);
    }

    public void setReducedMotion(boolean reduced) {
        mReducedMotion = reduced;
        invalidate();
    }
    private boolean mHaloFromSystem = false;
    private android.text.TextPaint mPaintGridName;

    private float mTouchX = -Float.MAX_VALUE;
    private float mTouchY = -Float.MAX_VALUE;

    private boolean mInsideRect = false;
    private RectF mRectToSelect = new RectF(0, 0, 0, 0);
    private boolean mMustVibrate = true;
    private int mSelectIndex;

    private ArrayList<App> mApps;
    private ArrayList<Bitmap> mAppIcons;
    private PackageManager mPackageManager;

    private float mAnimationMultiplier = 0.0f;
    private boolean mAnimationHiding = false;

    private int mNumberOfCircles;
    private float mTouchSlop;
    private boolean mMoving;

    private Settings mSettings;

    private NinePatchDrawable mWorkspaceBackgroundDrawable;

    private Rect mInsets = new Rect(0, 0, 0, 0);

    // True while resetLens() cancels a running animation, so the hide animation's end does not launch an app.
    private boolean mSuppressLaunch = false;
    // True when the app was already opened on release, so the end of the close animation must not open it again.
    private boolean mLaunched = false;

    // Absolute y where the grid may start (below the home clock). 0 = just below the status bar.
    private float mGridTop = 0f;

    // Told how open the lens is (0 = closed, 1 = fully open), so the home screen can fade its clock.
    public interface LensListener {
        void onLensProgress(float progress);

        // the letter of the app under the magnifier (apps sorted by name), or null when there is none
        void onLensLetter(String letter);

        // the magnifier has rested on this app for a moment (its place in the list), or -1 when it moved on or closed
        void onRest(int index);
    }

    // ---- resting on an app: home may show its newest message
    private static final long REST_MS = 350L;
    private int mRestOn = -1;
    private boolean mRested = false;
    private final Runnable mRest = new Runnable() {
        @Override
        public void run() {
            if (mLensListener == null || mRestOn < 0 || !mMoving || mPicturing || mPickListener != null) return;
            mRested = true;
            mLensListener.onRest(mRestOn);
        }
    };

    private void noteRest(int index) {
        if (index == mRestOn) return;
        mRestOn = index;
        removeCallbacks(mRest);
        if (mRested) {
            mRested = false;
            if (mLensListener != null) mLensListener.onRest(-1);
        }
        if (index >= 0) postDelayed(mRest, REST_MS);
    }

    private LensListener mLensListener;

    public void setLensListener(LensListener lensListener) {
        mLensListener = lensListener;
    }

    // Space kept free at the bottom (for the joystick), measured from the bottom edge.
    private float mGridBottomReserve = 0f;
    // Grid area of the last frame, so the joystick can keep the lens inside it.
    private final RectF mGridArea = new RectF();
    // reused every frame by drawGrid, so drawing ~100 icons makes no garbage
    private final RectF mScratchRect = new RectF();
    private final RectF mNearestRect = new RectF();
    // Color.parseColor only when the setting's text changes, not every frame
    private final String[] mColorText = new String[2];
    private final int[] mColorValue = new int[2];

    private int parsedColor(String text, int slot) {
        if (text != null && !text.equals(mColorText[slot])) {
            mColorText[slot] = text;
            mColorValue[slot] = Color.parseColor(text);
        }
        return mColorValue[slot];
    }

    public void setGridBottomReserve(float reserve) {
        if (reserve != mGridBottomReserve) {
            mGridBottomReserve = reserve;
            invalidate();
        }
    }

    // ---- Joystick (roadmap step 8): drives the same lens as a finger, from the corner.

    // True from joystick press until the lens has closed after release.
    private boolean mJoystickDriving = false;
    // True from finger down on the grid until it lifts or is cancelled.
    private boolean mFingerDriving = false;
    // flick-to-cancel: finger speed at lift
    private android.view.VelocityTracker mVelocity;
    private Paint mPaintNotifDot;
    private Paint mPaintNotifRing;
    private String mDotAccent = null;

    // Joystick style "travelling dot": the dot leaves the corner and is drawn here, at the lens point.
    private boolean mTravellingDot = false;
    private Paint mPaintTravelDot;
    private Paint mPaintTravelRing;
    // Joystick crosshair: where the cursor really is, in the lines' ink, partly see-through
    private final Paint mPaintCross = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final int CROSS_ALPHA = 170;
    // the joystick magnifies less than a finger, so the icons around the cursor stay readable
    private static final float JOYSTICK_ZOOM = 0.5f;

    public void setTravellingDot(boolean travellingDot) {
        mTravellingDot = travellingDot;
    }

    // Cancel zone: push the lens (finger or joystick) up past the grid, into the clock area, and let go = nothing opens.
    private boolean mCancelArmed = false;
    private android.text.TextPaint mPaintCancelText;
    private Paint mPaintCancelPill;

    // Light wallpaper: graphite ink, light band between icon and ring (the reverse of the dark-wallpaper look)
    public void setLightWallpaper(boolean light) {
        mLightInk = light;
        int ink = nickrout.lenslauncher.util.Ink.inkFor(light);
        nickrout.lenslauncher.util.Ink.recolor(ink, mPaintGridName, mPaintHalo, mPaintHaloGlow, mPaintTravelDot, mPaintTravelRing,
                mPaintText); // the app's name over the magnifier too: white was lost on a light page
        mPaintCross.setColor(ink);
        mPaintHaloGap.setColor(light ? Color.argb(217, 255, 255, 255) : Color.argb(217, 0, 0, 0));
        mPaintGridName.setShadowLayer(LensCalculator.convertDpToPixel(2f, getContext()), 0, 0,
                light ? Color.argb(120, 255, 255, 255) : Color.argb(160, 0, 0, 0));
        invalidate();
    }

    private float cancelReach() {
        return LensCalculator.convertDpToPixel(130f, getContext());
    }

    private float cancelLine() {
        return mGridArea.top - LensCalculator.convertDpToPixel(6f, getContext());
    }

    /**
     * The thumb on the joystick can travel far up and inwards but only a little down and outwards before it meets the
     * screen edge. So the cursor starts that far (times the joystick gain) from the bottom outer corner of the grid:
     * every icon is then reachable, and the most room is where the thumb has the most room.
     */
    public void joystickBegin(float downRawX, float downRawY, float gain) {
        if (mDrawType != DrawType.APPS || mApps == null || mApps.isEmpty() || mFingerDriving || mAnimationHiding || mAdjusting) {
            return; // a finger already drives the magnifier
        }
        clearAnimation();
        mJoystickDriving = true;
        mReachStart = android.os.SystemClock.uptimeMillis();
        prepareLean();
        if (mTouchX < 0 || mTouchY < 0 || !mGridArea.contains(mTouchX, mTouchY)) {
            if (mGridArea.isEmpty()) {
                mTouchX = getWidth() / 2f;
                mTouchY = getHeight() / 2f;
            } else {
                android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
                float margin = 12f * dm.density; // the thumb never quite reaches the very edge
                View root = getRootView(); // the whole window, measured on screen (edge to edge)
                int[] at = new int[2];
                root.getLocationOnScreen(at);
                float screenLeft = at[0], screenRight = at[0] + root.getWidth(), screenBottom = at[1] + root.getHeight();
                boolean onRight = downRawX > (screenLeft + screenRight) / 2f;
                float slowest = gain * JoystickView.ACCEL_MIN; // reachable even when moving slowly
                float roomOut = Math.max(0f, (onRight ? screenRight - downRawX : downRawX - screenLeft) - margin) * slowest;
                float roomDown = Math.max(0f, screenBottom - downRawY - margin) * slowest;
                float inX = Math.min(roomOut, mGridArea.width() * 0.5f);
                float inY = Math.min(roomDown, mGridArea.height() * 0.5f);
                mTouchX = onRight ? mGridArea.right - inX : mGridArea.left + inX;
                mTouchY = mGridArea.bottom - inY;
            }
        }
        mSelectIndex = -1;
        mMoving = true;
        startAnimation(new LensAnimation(true));
        invalidate();
    }

    // Magnetic cursor (bubble cursor): on slow joystick moves the cursor is pulled gently towards the nearest icon
    // centre, so it settles on an app instead of between two. The pull is never more than about half the thumb's own move (it scales with Magnet strength),
    // so the thumb always wins and the cursor never drifts while the thumb rests.
    // Settings > Bottom bar > Magnet strength, 1..10. Level 5 is 0.35 pull, 60% cap, up to 0.35 dp/ms.
    private float mGridTopUsed = 0f;

    public void joystickMove(float dx, float dy, float speed) {
        if (mOpenGroup != null && mFolderByJoystick) {
            mFolderCX = Math.max(mFolderPanel.left, Math.min(mFolderPanel.right, mFolderCX + dx));
            mFolderCY = Math.max(mFolderPanel.top, Math.min(mFolderPanel.bottom, mFolderCY + dy));
            int hot = folderAppNear(mFolderCX, mFolderCY, true);
            if (hot != mFolderHot) {
                mFolderHot = hot;
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                invalidate();
            }
            return;
        }
        if (!mMoving || !mJoystickDriving) {
            return;
        }
        float x = mTouchX + dx;
        float y = mTouchY + dy;
        float move = (float) Math.hypot(dx, dy);
        boolean magnet = mSettings.getBoolean(Settings.KEY_MAGNET);
        int level = magnet ? Math.max(1, Math.min(10, mSettings.getInt(Settings.KEY_MAGNET_STRENGTH, Settings.DEFAULT_MAGNET_STRENGTH))) : 0;
        float magnetSpeed = 0.25f + 0.02f * level;   // dp per ms: faster than this, no pull at all
        float magnetStrength = 0.07f * level;        // share of the distance to the centre, per move
        if (magnet && speed < magnetSpeed && move > 0f && y >= mGridArea.top) {
            RectF lit = mLeaned && restRect(mSelectIndex, mLitRect) ? mLitRect : null; // pull towards the app that is lit
            float[] c = lit == null ? nearestIconCentre(x, y) : new float[]{lit.centerX(), lit.centerY()};
            if (c != null) {
                float px = (c[0] - x) * magnetStrength * (1f - speed / magnetSpeed);
                float py = (c[1] - y) * magnetStrength * (1f - speed / magnetSpeed);
                float pull = (float) Math.hypot(px, py);
                float cap = (0.4f + 0.04f * level) * move; // the thumb always keeps the upper hand
                if (pull > cap) {
                    px *= cap / pull;
                    py *= cap / pull;
                }
                x += px;
                y += py;
            }
        }
        mTouchX = Math.max(mGridArea.left, Math.min(mGridArea.right, x));
        float top = Math.max(0f, mGridArea.top - cancelReach());
        mTouchY = Math.max(top, Math.min(mGridArea.bottom, y));
        invalidate();
    }

    // Centre of the nearest filled grid slot, in the flat (unmagnified) grid. With the lens on that point the icon sits
    // exactly under it, because the lens never moves the item at its own centre.
    private float[] nearestIconCentre(float x, float y) {
        Grid g = mGridCache;
        if (g == null || g.getItemCountHorizontal() <= 0 || g.getItemCount() <= 0) {
            return null;
        }
        float item = g.getItemSize();
        float stepX = item + g.getSpacingHorizontal();
        float stepY = item + g.getSpacingVertical();
        float x0 = mInsets.left + trayX() + g.getSpacingHorizontal() + item / 2f;
        float y0 = mGridTopUsed + trayY() + g.getSpacingVertical() + item / 2f;
        int cols = g.getItemCountHorizontal();
        int rows = g.getItemCountVertical();
        int xi = Math.max(0, Math.min(cols - 1, Math.round((x - x0) / stepX)));
        int yi = Math.max(0, Math.min(rows - 1, Math.round((y - y0) / stepY)));
        if (yi == rows - 1) {
            xi = Math.max(0, Math.min(cols - 1, Math.round((x - lastRowShift(g) - x0) / stepX)));
        }
        if (yi * cols + xi >= g.getItemCount()) {
            // an empty slot in the last row: use the last icon of that row, or the row above
            int last = g.getItemCount() - 1;
            if (yi * cols > last) {
                yi = Math.max(0, yi - 1);
            } else {
                xi = last - yi * cols;
            }
        }
        if (mSlotToApp != null) {
            // free mode: an empty cell inside a box pulls to the nearest app instead
            int slot = yi * cols + xi;
            if (slot < mSlotToApp.length && mSlotToApp[slot] < 0) {
                int best = -1;
                float bestD = Float.MAX_VALUE;
                for (int k = 0; k < mSlotToApp.length; k++) {
                    if (mSlotToApp[k] < 0) continue;
                    float dx = k % cols - xi, dy = k / cols - yi;
                    if (dx * dx + dy * dy < bestD) {
                        bestD = dx * dx + dy * dy;
                        best = k;
                    }
                }
                if (best >= 0) {
                    xi = best % cols;
                    yi = best / cols;
                }
            }
        }
        float shift = yi == rows - 1 ? lastRowShift(g) : 0f;
        return new float[]{x0 + xi * stepX + shift, y0 + yi * stepY};
    }

    // ---- the empty space between icons leans towards the apps you open more (util/Lean.kt), joystick only: a finger
    // covers the icons it aims at and already lands right
    private float[] mHeadStart = new float[0];
    private boolean mLeaned = false; // the lit app was not the nearest one
    private final RectF mLitRect = new RectF();
    private long mReachStart = 0L;

    // once per reach, not per frame. Apps you are holding back (focus hours, a used-up limit, cool-down) get nothing
    private void prepareLean() {
        mLeaned = false;
        int n = mApps == null ? 0 : Math.min(mApps.size(), mIdentifiers.length);
        mHeadStart = new float[n];
        if (mPickListener != null || !mSettings.getBoolean(Settings.KEY_FAVOUR_USED)) return;
        int total = UsageTracker.totalOpens();
        for (int i = 0; i < n; i++) {
            float h = nickrout.lenslauncher.util.Lean.headStart(UsageTracker.opens(mIdentifiers[i]), total);
            if (h <= 0f) continue;
            String pkg = mApps.get(i).getPackageName().toString();
            if (!mCooling.contains(pkg) && (mFocusFaded == null || !mFocusFaded.contains(pkg))) mHeadStart[i] = h;
        }
    }

    // A cell's size on screen as Lean.score counts it. The magnifier squeezes distances the further out they are, so this is
    // taken where the border is, half a cell out: the border then moves as far as it was tested to, at any zoom
    private float leanCell(float step, float distortion) {
        float near = fromLens(0.4f * step, distortion), half = fromLens(0.5f * step, distortion), far = fromLens(0.6f * step, distortion);
        return Math.max(1f, (float) Math.sqrt(2f * half * (far - near) / 0.2f));
    }

    private float fromLens(float away, float distortion) {
        return Math.abs(LensCalculator.shiftPoint(mTouchX, mTouchX + away, getWidth(), mAnimationMultiplier, distortion) - mTouchX);
    }

    // one line for Settings › Magnifier › Your speed: how long it took and where you let go, never which app
    private void noteReach(nickrout.lenslauncher.util.Aim.End end) {
        if (mPickListener != null || mPicturing) return;
        if (end == nickrout.lenslauncher.util.Aim.End.OPENED && mSelectIndex < mApps.size()
                && nickrout.lenslauncher.util.FocusHours.blocks(getContext(), mApps.get(mSelectIndex).getPackageName().toString())) {
            return; // held back by focus hours or a limit: the pause screen comes, no app opens
        }
        float dx = 0f, dy = 0f;
        if (end == nickrout.lenslauncher.util.Aim.End.OPENED && mGridCache != null && restRect(mSelectIndex, mLitRect)) {
            dx = (mTouchX - mLitRect.centerX()) / (mGridCache.getItemSize() + mGridCache.getSpacingHorizontal());
            dy = (mTouchY - mLitRect.centerY()) / (mGridCache.getItemSize() + mGridCache.getSpacingVertical());
        }
        nickrout.lenslauncher.util.Aim.letGo(getContext(), new nickrout.lenslauncher.util.Aim.Try(System.currentTimeMillis(),
                mJoystickDriving ? nickrout.lenslauncher.util.Aim.How.JOYSTICK : nickrout.lenslauncher.util.Aim.How.FINGER,
                android.os.SystemClock.uptimeMillis() - mReachStart, end, mLeaned && mJoystickDriving, dx, dy, false));
    }

    /** A tap or a flick, not aiming: the magnifier shrinks back from wherever it got to, and nothing under it opens. */
    public void joystickLeave() {
        if (!mMoving || !mJoystickDriving) return;
        mAnimationHiding = true;
        mSelectIndex = -1;
        mRectToSelect = null;
        mLeaned = false;
        startAnimation(new LensAnimation(false));
        mMoving = false;
    }

    public void joystickEnd() {
        if (mOpenGroup != null && mFolderByJoystick) {
            mJoystickDriving = false;
            launchFromFolder(mFolderHot); // let go on an app in the box: open it
            return;
        }
        if (!mMoving || !mJoystickDriving) {
            return;
        }
        releaseLens();
        mMoving = false;
    }

    public void setGridTop(float gridTop) {
        if (gridTop != mGridTop) {
            mGridTop = gridTop;
            invalidate();
        }
    }

    private void notifyLensProgress(float progress) {
        if (mOpenGroup != null) {
            progress = 1f; // an open box keeps the clock and bar stepped back while the magnifier closes
        }
        if (progress <= 0f) {
            mShownLetter = null; // home cleared its letter: report it again next time
        }
        if (mLensListener != null) {
            mLensListener.onLensProgress(progress);
        }
    }

    public enum DrawType {
        APPS,
        CIRCLES
    }

    private DrawType mDrawType;

    public void setDrawType(DrawType drawType) {
        mDrawType = drawType;
        invalidate();
    }

    public LensView(Context context) {
        super(context);
        init();
    }

    public LensView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public LensView(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        init();
    }

    public void setApps(ArrayList<App> apps, ArrayList<Bitmap> appIcons) {
        mApps = apps;
        mAppIcons = appIcons;
        if (mAccessibility != null) {
            mAccessibility.invalidateRoot(); // TalkBack sees the new list
        }
        mIdentifiers = new String[apps.size()];
        mPackages = new String[apps.size()];
        mAppsVersion++;
        for (int i = 0; i < apps.size(); i++) {
            mPackages[i] = apps.get(i).getPackageName().toString();
            mIdentifiers[i] = AppPersistent.generateIdentifier(
                    apps.get(i).getPackageName().toString(), apps.get(i).getName().toString());
        }
        buildLetters();
        refreshFavourites();
        reloadFree();
        if (mJoystickDriving) prepareLean(); // an app came or went mid-reach: the head starts go by place in this list
        invalidate();
    }

    // Per-app keys and the halo setting, prepared once instead of on every frame.
    private String[] mIdentifiers = new String[0];
    private boolean mUsageRingsEnabled = true;
    private float mGridCellWidth = 0f;

    public void setPackageManager(PackageManager packageManager) {
        mPackageManager = packageManager;
    }

    private GridAccessibility mAccessibility;

    @Override
    public View view() {
        return this;
    }

    @Override
    public int appCount() {
        return mApps == null ? 0 : Math.min(mApps.size(), mAppIcons.size());
    }

    @Override
    public CharSequence appLabel(int index) {
        return mApps.get(index).getLabel();
    }

    @Override
    public boolean appBounds(int index, RectF out) {
        return restRect(index, out);
    }

    @Override
    public int appAt(float x, float y) {
        return hitTest(x, y, new RectF());
    }

    @Override
    public void openApp(int index) {
        if (index >= 0 && mApps != null && index < mApps.size()) {
            mSelectIndex = index;
            mRectToSelect = null;
            launchApp();
        }
    }

    @Override
    protected boolean dispatchHoverEvent(MotionEvent event) {
        return (mAccessibility != null && mAccessibility.dispatchHoverEvent(event)) || super.dispatchHoverEvent(event);
    }

    private void init() {
        mAccessibility = new GridAccessibility(this);
        androidx.core.view.ViewCompat.setAccessibilityDelegate(this, mAccessibility);
        mApps = new ArrayList<>();
        mAppIcons = new ArrayList<>();
        mDrawType = DrawType.APPS;
        setBackgroundColor(ContextCompat.getColor(getContext(), R.color.colorTransparent));
        if (android.os.Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false); // after a real keyboard's key Android greyed the whole home
        mSettings = new Settings(getContext());
        setupPaints();
        mWorkspaceBackgroundDrawable = (NinePatchDrawable) ContextCompat.getDrawable(getContext(), R.drawable.workspace_bg);
        mTouchSlop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
    }

    /**
     * Room for the bars and the camera hole, never for a keyboard: swipe home out of an app that is typing and Android
     * still counts that keyboard in for a moment, which squeezed the apps into the space above it. Nothing here needs
     * room for one: the app list makes its own (HomePanels.sheet).
     */
    @Override
    public android.view.WindowInsets onApplyWindowInsets(android.view.WindowInsets insets) {
        androidx.core.graphics.Insets bars = androidx.core.view.WindowInsetsCompat.toWindowInsetsCompat(insets, this).getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
        Rect now = new Rect(bars.left, bars.top, bars.right, bars.bottom);
        if (!now.equals(mInsets)) {
            mInsets = now;
            invalidate(); // new edges do not redraw a view by themselves: the old picture stayed until a touch
        }
        return insets;
    }

    private void setupPaints() {
        mPaintIcons = new Paint();
        mPaintIcons.setAntiAlias(true);
        mPaintIcons.setStyle(Paint.Style.FILL);
        mPaintIcons.setFilterBitmap(true);
        mPaintIcons.setDither(true);

        mPaintCircles = new Paint();
        mPaintCircles.setAntiAlias(true);
        mPaintCircles.setStyle(Paint.Style.FILL);
        mPaintCircles.setColor(ContextCompat.getColor(getContext(), R.color.colorCircles));

        mPaintTouchSelection = new Paint();
        mPaintTouchSelection.setAntiAlias(true);
        mPaintTouchSelection.setStyle(Paint.Style.STROKE);
        mPaintTouchSelection.setColor(Color.parseColor(mSettings.getString(Settings.KEY_HIGHLIGHT_COLOR)));
        mPaintTouchSelection.setStrokeWidth(getResources().getDimension(R.dimen.stroke_width_touch_selection));

        mPaintText = new Paint();
        mPaintText.setAntiAlias(true);
        mPaintText.setStyle(Paint.Style.FILL);
        mPaintText.setColor(ContextCompat.getColor(getContext(), R.color.colorWhite));
        mPaintText.setTextSize(getResources().getDimension(R.dimen.text_size_lens));
        mPaintText.setTextAlign(Paint.Align.CENTER);
        mPaintText.setTypeface(Typeface.createFromAsset(getContext().getAssets(),"fonts/RobotoCondensed-Regular.ttf"));

        mPaintTravelDot = new Paint(Paint.ANTI_ALIAS_FLAG);
        mPaintTravelDot.setColor(Color.rgb(245, 245, 247));
        mPaintTravelDot.setShadowLayer(LensCalculator.convertDpToPixel(4f, getContext()), 0, 0, Color.argb(140, 0, 0, 0));
        mPaintCross.setColor(Color.rgb(245, 245, 247));
        mPaintTravelRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        mPaintTravelRing.setStyle(Paint.Style.STROKE);
        mPaintTravelRing.setStrokeWidth(LensCalculator.convertDpToPixel(1f, getContext()));
        mPaintTravelRing.setColor(Color.argb(110, 245, 245, 247));

        mPaintCancelText = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        mPaintCancelText.setTextAlign(Paint.Align.CENTER);
        mPaintCancelText.setTextSize(LensCalculator.convertDpToPixel(14f, getContext()));
        mPaintCancelText.setColor(Color.rgb(17, 17, 17));
        mPaintCancelPill = new Paint(Paint.ANTI_ALIAS_FLAG);
        mPaintCancelPill.setColor(Color.rgb(245, 245, 247));

        mPaintGridName = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        mPaintGridName.setTextAlign(Paint.Align.CENTER);
        mPaintLetter.setTextAlign(Paint.Align.CENTER);
        mPaintLetter.setHinting(Paint.HINTING_OFF); // nothing to see at phone sharpness, and most of a size's memory
        mPaintLetter.setSubpixelText(true);
        mPaintLetter.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mPaintGridName.setTextSize(LensCalculator.convertDpToPixel(9f, getContext()));
        mPaintGridName.setColor(Color.argb(210, 245, 245, 247));
        mPaintGridName.setShadowLayer(LensCalculator.convertDpToPixel(2f, getContext()), 0, 0, Color.argb(160, 0, 0, 0));

        mPaintHalo = new Paint();
        mPaintHalo.setAntiAlias(true);
        mPaintHalo.setStyle(Paint.Style.STROKE);
        mPaintHalo.setColor(Color.WHITE);
        mPaintHalo.setStrokeWidth(LensCalculator.convertDpToPixel(1.2f, getContext()));
        // dark band between icon and ring, so the ring reads even on white icons
        mPaintHaloGap = new Paint(Paint.ANTI_ALIAS_FLAG);
        mPaintHaloGap.setStyle(Paint.Style.STROKE);
        mPaintHaloGap.setColor(Color.argb(217, 0, 0, 0));
        // soft glow behind the ring
        mPaintHaloGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
        mPaintHaloGlow.setStyle(Paint.Style.STROKE);
        mPaintHaloGlow.setColor(Color.WHITE);
        mPaintHaloGlow.setStrokeWidth(LensCalculator.convertDpToPixel(2.5f, getContext()));

        mPaintNewAppTag = new Paint();
        mPaintNewAppTag.setAntiAlias(true);
        mPaintNewAppTag.setStyle(Paint.Style.FILL);
        mPaintNewAppTag.setColor(Color.parseColor(mSettings.getString(Settings.KEY_HIGHLIGHT_COLOR)));
        mPaintNewAppTag.setDither(true);
        mPaintNewAppTag.setShadowLayer(getResources().getDimension(R.dimen.shadow_text),
                getResources().getDimension(R.dimen.shadow_text),
                getResources().getDimension(R.dimen.shadow_text),
                ContextCompat.getColor(getContext(), R.color.colorShadow));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (mDrawType == DrawType.APPS) {
            mUsageRingsEnabled = mSettings.getBoolean(Settings.KEY_USAGE_RINGS);
            mHaloStyle = mSettings.getInt(Settings.KEY_HALO_STYLE, Settings.DEFAULT_HALO_STYLE);
            if (mHaloStyle == 0 && mReducedMotion) {
                mHaloStyle = 1; // glow costs battery: keep the gap, drop the glow
            }
            mHaloFromSystem = mSettings.getInt(Settings.KEY_HALO_SOURCE, Settings.DEFAULT_HALO_SOURCE) == 1
                    && nickrout.lenslauncher.util.SystemUsage.hasAccessCached(getContext());
            mLettersEnabled = mSettings.getBoolean(Settings.KEY_TRAY_LETTERS);
            mFavMark = mSettings.getInt(Settings.KEY_FAV_MARK, Settings.DEFAULT_FAV_MARK);
            int letterSize = Math.max(1, Math.min(10, mSettings.getInt(Settings.KEY_LETTER_SIZE, Settings.DEFAULT_LETTER_SIZE)));
            mLetterScale = 0.5f + 0.1f * letterSize; // 5 = 1.0, 1 = 0.6, 10 = 1.5
            mLetterPlace = mSettings.getInt(Settings.KEY_LETTER_PLACE, Settings.DEFAULT_LETTER_PLACE);
            mLetterStyle = mSettings.letterStyle();
            mLetterColor = mSettings.getInt(Settings.KEY_LETTER_COLOR, Settings.DEFAULT_LETTER_COLOR);
            mFocusFaded = nickrout.lenslauncher.util.FocusHours.fadeNow(mSettings);
            scheduleFocusRedraw();
            if (!mPreviewingWallpaper && mSettings.getString(Settings.KEY_BACKGROUND).equals("Color")) {
                canvas.drawColor(parsedColor(mSettings.getString(Settings.KEY_BACKGROUND_COLOR), 0));
            }
            if (mPageColor != 0) {
                canvas.drawColor(mPageColor);
            }
            mPaintNewAppTag.setColor(parsedColor(mSettings.getString(Settings.KEY_HIGHLIGHT_COLOR), 1));
            drawWorkspaceBackground(canvas);
            updateGridArea(); // the tray is drawn before the grid: give it this frame's area, not the last one's
            drawTray(canvas);
            if (mApps != null) {
                // Tray: magnified icons stay inside the tray and are cut at its rounded edge, never spill over it
                boolean clip = mTray && !mTrayClip.isEmpty();
                if (clip) {
                    canvas.save();
                    canvas.clipPath(mTrayClip);
                }
                drawGrid(canvas, gridCount());
                if (!mPicturing) {
                    reportLetter();
                    checkJoystickDwell();
                }
                if (clip) {
                    canvas.restore();
                }
                drawOverlays(canvas);
                drawFolder(canvas);
            }
            if (mSettings.getBoolean(Settings.KEY_SHOW_TOUCH_SELECTION)) {
                drawTouchSelection(canvas);
            }
        } else if (mDrawType == DrawType.CIRCLES) {
            mNumberOfCircles = 100;
            mTouchX = getWidth() / 2;
            mTouchY = getHeight() / 2;
            drawGrid(canvas, mNumberOfCircles);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (mDrawType == DrawType.APPS && mOpenGroup != null && !mFolderByJoystick) {
            return folderTouch(event);
        }
        if (mDrawType == DrawType.APPS && mAdjusting) {
            return adjustTouch(event);
        }
        if (mDrawType == DrawType.APPS) {
            int a = event.getActionMasked();
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL || a == MotionEvent.ACTION_POINTER_DOWN) {
                removeCallbacks(mHoldEmpty);
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    if (mJoystickDriving || mAnimationHiding) {
                        return true; // joystick in use, or the magnifier is closing to open an app
                    }
                    float edge = LensCalculator.convertDpToPixel(EDGE_STRIP_DP, getContext());
                    if (event.getX() < edge || event.getX() > getWidth() - edge) {
                        return false; // a Back swipe from the screen edge: never magnify or open anything
                    }
                    if (!fingerMayStart(event.getX(), event.getY())) {
                        return false; // outside the tray: the finger does nothing here, the joystick is for that
                    }
                    mFingerDriving = true;
                    mReachStart = android.os.SystemClock.uptimeMillis();
                    if (mVelocity != null) mVelocity.recycle();
                    mVelocity = android.view.VelocityTracker.obtain();
                    mVelocity.addMovement(event);
                    if (event.getX() < 0.0f) {
                        mTouchX = 0.0f;
                    } else {
                        mTouchX = event.getX();
                    }
                    if (event.getY() < 0.0f) {
                        mTouchY = 0.0f;
                    } else {
                        mTouchY = event.getY();
                    }
                    mSelectIndex = -1;
                    mMoving = false;
                    // holding still on an empty spot between apps opens adjust mode (a plain hold shows no magnifier)
                    removeCallbacks(mHoldEmpty);
                    if (mAdjustListener != null && mGridArea.contains(mTouchX, mTouchY)
                            && hitTest(mTouchX, mTouchY, new RectF()) < 0) {
                        postDelayed(mHoldEmpty, HOLD_EMPTY_MS);
                    }
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (!mFingerDriving) {
                        return true;
                    }
                    if (Math.hypot(event.getX() - mTouchX, event.getY() - mTouchY) > mTouchSlop) {
                        removeCallbacks(mHoldEmpty);
                    }
                    if (mVelocity != null) mVelocity.addMovement(event);
                    if (!mMoving && Math.sqrt(Math.pow(event.getX() - mTouchX, 2) + Math.pow(event.getY() - mTouchY, 2)) > mTouchSlop) {
                        mMoving = true;
                        LensAnimation lensShowAnimation = new LensAnimation(true);
                        startAnimation(lensShowAnimation);
                    }

                    if (!mMoving) {
                        return true;
                    }

                    if (event.getX() < 0.0f) {
                        mTouchX = 0.0f;
                    } else {
                        mTouchX = event.getX();
                    }
                    if (event.getY() < 0.0f) {
                        mTouchY = 0.0f;
                    } else {
                        mTouchY = event.getY();
                    }
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    if (!mFingerDriving) {
                        return true;
                    }
                    mFingerDriving = false;
                    if (mMoving) {
                        if (isFlick(event)) {
                            mCancelArmed = true; // still moving fast when lifted: treat as "never mind"
                        }
                        releaseLens();
                        mMoving = false;
                    } else {
                        // a tap: find the icon under the finger now, instead of relying on a frame having
                        // been drawn between down and up (a quick tap could otherwise open nothing)
                        RectF hit = new RectF();
                        int index = hitTest(event.getX(), event.getY(), hit);
                        if (index >= 0) {
                            mSelectIndex = index;
                            mRectToSelect = hit;
                            mInsideRect = true;
                        }
                        nickrout.lenslauncher.util.FreeLayout.Group box = mPickListener == null ? groupOfIndex(mSelectIndex) : null;
                        if (box != null) {
                            mSelectIndex = -1; // a tap on a box opens it
                            openFolder(box, false);
                        } else {
                            performLaunchVibration();
                            launchApp();
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: {
                    // The system took the touch away (screen off, home gesture, app switch).
                    // Without this the lens stayed zoomed until the next touch.
                    resetLens();
                    return true;
                }
                default: {
                    return super.onTouchEvent(event);
                }
            }
        }
        return super.onTouchEvent(event);
    }

    // Thumb reach: slot -> app index (null = normal order)
    private int[] mSlotToApp = null;

    // Letters: when apps are sorted by name, the first app of each letter gets a faint letter at its top-left corner
    // Favourites (held in the app list > Add to favourites) wear a gold mark, outside where the usage ring sits
    private boolean[] mFavourite = new boolean[0];
    private int mFavMark = Settings.DEFAULT_FAV_MARK;
    private final Paint mPaintFav = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mFavOval = new RectF();
    private final android.util.SparseArray<android.graphics.PathEffect> mFavDashes = new android.util.SparseArray<>();

    public void refreshFavourites() {
        int n = mIdentifiers.length;
        boolean[] fav = new boolean[n];
        java.util.Set<String> pinned = PinStore.pinned(getContext());
        boolean changed = n != mFavourite.length;
        for (int i = 0; i < n; i++) {
            fav[i] = pinned.contains(mIdentifiers[i]);
            changed |= !changed && fav[i] != mFavourite[i];
        }
        mFavourite = fav;
        if (changed) {
            invalidate();
        }
    }

    // centred on the icon, a little outside the usage ring, so both can show on the same app
    private void drawFavouriteMark(Canvas canvas, RectF rect, int index) {
        if (!hasFavMark(index)) {
            return;
        }
        float w = rect.width();
        float radius = w * 0.77f; // a clear gap outside the usage ring (any of its four looks) and its glow
        float stroke = Math.max(LensCalculator.convertDpToPixel(1.2f, getContext()), w * 0.035f);
        mPaintFav.setStyle(Paint.Style.STROKE);
        mPaintFav.setStrokeCap(Paint.Cap.ROUND);
        mPaintFav.setStrokeWidth(stroke);
        mPaintFav.setColor(mLightInk ? Color.argb(235, 168, 120, 36) : Color.argb(235, 222, 178, 92));
        mPaintFav.setPathEffect(null);
        float cx = rect.centerX(), cy = rect.centerY();
        if (mFavMark == 1) {
            mFavOval.set(cx - radius, cy - radius, cx + radius, cy + radius);
            canvas.drawArc(mFavOval, 225f, 90f, false, mPaintFav); // the top quarter
            return;
        }
        if (mFavMark == 2) {
            int key = Math.round(radius);
            android.graphics.PathEffect dashes = mFavDashes.get(key);
            if (dashes == null) {
                float seg = (float) (2 * Math.PI * key) / 12f; // twelve dashes around
                dashes = new android.graphics.DashPathEffect(new float[]{seg * 0.55f, seg * 0.45f}, 0);
                mFavDashes.put(key, dashes);
            }
            mPaintFav.setPathEffect(dashes);
        }
        if (mFavMark == 3) {
            // gold glow: light that fades out from the ring. A wide faint halo, a closer brighter one, then a fine ring.
            int gold = mPaintFav.getColor();
            // on a light tray the halo is kept faint, or it smears
            mRingGlow.draw(canvas, cx, cy, radius, stroke * 4.5f, radius * 0.22f, gold, mLightInk ? 45 : 110);
            mRingGlow.draw(canvas, cx, cy, radius, stroke * 2f, radius * 0.10f, gold, mLightInk ? 90 : 200);
            mPaintFav.setStrokeWidth(stroke * 0.8f);
        }
        canvas.drawCircle(cx, cy, radius, mPaintFav);
    }

    // ---- Free mode (Settings > Home > Free mode): groups as boxes, the other apps packed around them.
    // Arranging happens on ArrangeActivity with big icons; home only shows the result.
    private boolean mFreeMode = false;
    private nickrout.lenslauncher.util.FreeLayout.State mFree;
    private nickrout.lenslauncher.util.FreeLayout.Placement mFreePlace;
    private int[] mFreeAppSlot;
    private String mFreeKey;
    private int mFreeVersion = 0;
    private final Paint mPaintGroup = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.text.TextPaint mPaintGroupLabel = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mSlotA = new RectF();
    private final RectF mBoxIconRect = new RectF();
    private static final float BOX_ICON_INSET = 0.18f; // icons in a box are 64% wide: their rings stay inside it
    private final RectF mSlotB = new RectF();

    public void setFreeMode(boolean on) {
        if (on != mFreeMode) {
            mFreeMode = on;
            buildLetters();
        }
        reloadFree();
        invalidate();
    }

    public boolean isFreeMode() {
        return mFreeMode;
    }

    // read the saved groups and order (arranged elsewhere), add new apps to the loose ones
    public void reloadFree() {
        mFreePlace = null;
        mFreeAppSlot = null;
        mFreeKey = null;
        mSlotToApp = null;
        if (!mFreeMode || mApps == null || mIdentifiers.length == 0) {
            mFree = null;
            return;
        }
        mFree = nickrout.lenslauncher.util.FreeLayout.load(getContext());
        nickrout.lenslauncher.util.FreeLayout.sync(mFree, mIdentifiers);
        nickrout.lenslauncher.util.FreeLayout.save(getContext(), mFree);
        mFreeVersion++;
        invalidate();
    }

    // where every app and box sits for the current grid size; recomputed only when something changed
    private void ensureFreePlacement() {
        if (mFree == null || getWidth() <= 0 || mApps == null) {
            return;
        }
        final float gridTop = Math.max(mInsets.top, mGridTop);
        final float gridBottom = Math.max(mInsets.bottom, mGridBottomReserve);
        String key = mFreeVersion + "|" + getWidth() + "|" + getHeight() + "|" + gridTop + "|" + gridBottom + "|" + trayX() + "|" + trayY();
        if (mFreePlace != null && key.equals(mFreeKey)) {
            return;
        }
        mFreeKey = key;
        mFreePlace = nickrout.lenslauncher.util.FreeLayout.place(mFree, mIdentifiers, n -> {
            Grid g = gridFor(gridTop, gridBottom, n);
            return new int[]{g.getItemCountHorizontal(), g.getItemCountVertical()};
        });
        Grid used = gridFor(gridTop, gridBottom, mFreePlace.count);
        nickrout.lenslauncher.util.FreeLayout.saveHomeGrid(getContext(), used.getItemCountHorizontal(),
                used.getItemCountVertical(), mFreePlace.count); // the arrange screen copies this exactly
        mFreeAppSlot = new int[mIdentifiers.length];
        java.util.Arrays.fill(mFreeAppSlot, -1);
        for (int slot = 0; slot < mFreePlace.cells.length; slot++) {
            if (mFreePlace.cells[slot] >= 0) mFreeAppSlot[mFreePlace.cells[slot]] = slot;
        }
        mSlotToApp = null;
    }

    // cells on the grid: one per app, or more in free mode (a box can leave a cell empty)
    private int gridCount() {
        if (mFree != null) {
            ensureFreePlacement();
            if (mFreePlace != null) return mFreePlace.count;
        }
        return mApps == null ? 0 : mApps.size();
    }

    // ---- a box opened like a folder: its apps at full size over a dimmed home
    private nickrout.lenslauncher.util.FreeLayout.Group mOpenGroup;
    private final RectF mFolderPanel = new RectF();
    private final java.util.ArrayList<RectF> mFolderRects = new java.util.ArrayList<>();
    private final java.util.ArrayList<Integer> mFolderApps = new java.util.ArrayList<>();
    private int mFolderHot = -1;
    private boolean mFolderByJoystick = false;
    private float mFolderCX, mFolderCY;
    private int mDwellGroup = -1;
    private long mDwellSince = 0L;
    private static final long JOYSTICK_OPEN_MS = 2000;
    private final Paint mPaintFolder = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mFolderEdit = new RectF();
    private Runnable mOnArrange;

    /** What the Edit button in an open box does (home opens the arrange screen). */
    public void setOnArrange(Runnable r) {
        mOnArrange = r;
    }
    private final android.text.TextPaint mPaintFolderText = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);

    private nickrout.lenslauncher.util.FreeLayout.Group groupOfIndex(int index) {
        if (mFree == null || index < 0 || index >= mIdentifiers.length) return null;
        return mFree.groupOf(mIdentifiers[index]);
    }

    public boolean isFolderOpen() {
        return mOpenGroup != null;
    }

    private void checkJoystickDwell() {
        nickrout.lenslauncher.util.FreeLayout.Group g = mJoystickDriving && mMoving && mOpenGroup == null ? groupOfIndex(mSelectIndex) : null;
        if (g == null) {
            mDwellGroup = -1;
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (g.id != mDwellGroup) {
            mDwellGroup = g.id;
            mDwellSince = now;
        } else if (now - mDwellSince >= JOYSTICK_OPEN_MS) {
            mDwellGroup = -1;
            // close the magnifier without opening anything, keep the joystick for the box
            mAnimationHiding = true;
            mSelectIndex = -1;
            startAnimation(new LensAnimation(false));
            mMoving = false;
            openFolder(g, true);
            return;
        }
        postInvalidateDelayed(100); // keep checking while resting
    }

    private void openFolder(nickrout.lenslauncher.util.FreeLayout.Group g, boolean byJoystick) {
        mOpenGroup = g;
        mFolderByJoystick = byJoystick;
        mFolderApps.clear();
        mFolderRects.clear();
        java.util.HashMap<String, Integer> index = new java.util.HashMap<>();
        for (int i = 0; i < mIdentifiers.length; i++) index.put(mIdentifiers[i], i);
        for (String id : g.apps) {
            Integer i = index.get(id);
            if (i != null && mAppIcons != null && i < mAppIcons.size()) mFolderApps.add(i);
        }
        float d = getResources().getDisplayMetrics().density;
        int n = Math.max(1, mFolderApps.size());
        int cols = Math.min(4, n);
        int rows = (n + cols - 1) / cols;
        float cellW = 78f * d, cellH = 92f * d, pad = 18f * d, title = 34f * d;
        float w = cols * cellW + 2 * pad, h = rows * cellH + title + 2 * pad;
        // a box with one or two apps is narrower than its name and the Edit button together: widen it, icons centred
        folderTitlePaint();
        float edit = mOnArrange != null && !byJoystick ? mPaintFolderText.measureText(getContext().getString(R.string.free_edit)) + 40f * d : 0f;
        w = Math.min(Math.max(w, 40f * d + mPaintFolderText.measureText(g.name.toUpperCase(java.util.Locale.getDefault())) + edit), Math.max(w, getWidth() - 32f * d));
        float side = (w - cols * cellW) / 2f;
        float cx = getWidth() / 2f;
        float cy = Math.max(mGridArea.top + h / 2f, Math.min(mGridArea.bottom - h / 2f, (mGridArea.top + mGridArea.bottom) / 2f));
        mFolderPanel.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        float icon = 54f * d;
        for (int k = 0; k < mFolderApps.size(); k++) {
            float x = mFolderPanel.left + side + (k % cols) * cellW + cellW / 2f;
            float y = mFolderPanel.top + pad + title + (k / cols) * cellH + icon / 2f + 6f * d;
            mFolderRects.add(new RectF(x - icon / 2f, y - icon / 2f, x + icon / 2f, y + icon / 2f));
        }
        mFolderCX = mFolderPanel.centerX();
        mFolderCY = mFolderPanel.centerY();
        mFolderHot = byJoystick ? folderAppNear(mFolderCX, mFolderCY, true) : -1;
        if (mLensListener != null) mLensListener.onLensProgress(1f);
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        invalidate();
    }

    /** Closes an open box; true if one was open (Back uses this). */
    public boolean closeFolder() {
        if (mOpenGroup == null) return false;
        mOpenGroup = null;
        mFolderHot = -1;
        mFolderByJoystick = false;
        if (mLensListener != null) mLensListener.onLensProgress(0f);
        invalidate();
        return true;
    }

    // the app in the open box under (x, y), or the nearest one when [nearest]
    private int folderAppNear(float x, float y, boolean nearest) {
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int k = 0; k < mFolderRects.size(); k++) {
            RectF r = mFolderRects.get(k);
            float dx = x - r.centerX(), dy = y - r.centerY();
            float dd = dx * dx + dy * dy;
            if (!nearest && !(Math.abs(dx) < r.width() * 0.75f && Math.abs(dy) < r.height() * 0.85f)) continue;
            if (dd < bestD) { bestD = dd; best = k; }
        }
        return best;
    }

    private void launchFromFolder(int k) {
        if (k < 0 || k >= mFolderApps.size()) { closeFolder(); return; }
        mSelectIndex = mFolderApps.get(k);
        mRectToSelect = new RectF(mFolderRects.get(k));
        performLaunchVibration();
        launchApp();
        closeFolder();
        mSelectIndex = -1;
    }

    private boolean folderTouch(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE: {
                int hot = folderAppNear(x, y, false);
                if (hot != mFolderHot) { mFolderHot = hot; invalidate(); }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (mFolderEdit.contains(x, y) && mOnArrange != null) {
                    closeFolder();
                    mOnArrange.run();
                    return true;
                }
                int hot = folderAppNear(x, y, false);
                if (hot >= 0) launchFromFolder(hot);
                else if (!mFolderPanel.contains(x, y)) closeFolder();
                else { mFolderHot = -1; invalidate(); }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mFolderHot = -1;
                invalidate();
                return true;
        }
        return true;
    }

    private void folderTitlePaint() {
        mPaintFolderText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mPaintFolderText.setTextSize(13f * getResources().getDisplayMetrics().density);
        mPaintFolderText.setLetterSpacing(0.08f);
    }

    private void drawFolder(Canvas canvas) {
        if (mOpenGroup == null) return;
        float d = getResources().getDisplayMetrics().density;
        mPaintFolder.setStyle(Paint.Style.FILL);
        mPaintFolder.setColor(mLightInk ? 0xB3F3F1EC : 0xC70D0D0F); // home steps back
        canvas.drawRect(0, 0, getWidth(), getHeight(), mPaintFolder);
        int c = mOpenGroup.colour;
        float radius = 26f * d;
        mPaintFolder.setColor(mLightInk ? 0xFFFFFFFF : 0xFF1C1B1F);
        canvas.drawRoundRect(mFolderPanel, radius, radius, mPaintFolder);
        mPaintFolder.setColor((c & 0x00FFFFFF) | 0x1F000000);
        canvas.drawRoundRect(mFolderPanel, radius, radius, mPaintFolder);
        mPaintFolder.setStyle(Paint.Style.STROKE);
        mPaintFolder.setStrokeWidth(1.5f * d);
        mPaintFolder.setColor((c & 0x00FFFFFF) | 0xC8000000);
        canvas.drawRoundRect(mFolderPanel, radius, radius, mPaintFolder);
        folderTitlePaint();
        mPaintFolderText.setColor(c);
        mPaintFolderText.setTextAlign(Paint.Align.LEFT);
        boolean withEdit = mOnArrange != null && !mFolderByJoystick;
        float room = mFolderPanel.width() - 40f * d - (withEdit ? mPaintFolderText.measureText(getContext().getString(R.string.free_edit)) + 24f * d : 0f);
        CharSequence name = android.text.TextUtils.ellipsize(mOpenGroup.name.toUpperCase(java.util.Locale.getDefault()), mPaintFolderText, room,
                android.text.TextUtils.TruncateAt.END);
        canvas.drawText(name, 0, name.length(), mFolderPanel.left + 20f * d, mFolderPanel.top + 32f * d, mPaintFolderText);
        if (withEdit) {
            // Edit: straight to the arrange screen
            String edit = getContext().getString(R.string.free_edit);
            mPaintFolderText.setTextAlign(Paint.Align.RIGHT);
            mPaintFolderText.setColor(mLightInk ? 0xFF1C1C1E : 0xFFE8E8EA);
            float ex = mFolderPanel.right - 20f * d, ey = mFolderPanel.top + 32f * d;
            canvas.drawText(edit, ex, ey, mPaintFolderText);
            float ew = mPaintFolderText.measureText(edit);
            mFolderEdit.set(ex - ew - 14f * d, ey - 24f * d, ex + 14f * d, ey + 12f * d);
            mPaintFolder.setStyle(Paint.Style.STROKE);
            mPaintFolder.setStrokeWidth(1f * d);
            mPaintFolder.setColor(mLightInk ? 0x661C1C1E : 0x66E8E8EA);
            canvas.drawRoundRect(mFolderEdit.left + 4f * d, mFolderEdit.top + 4f * d, mFolderEdit.right - 4f * d, mFolderEdit.bottom - 4f * d,
                    14f * d, 14f * d, mPaintFolder);
            mPaintFolderText.setColor(c);
            mPaintFolderText.setTextAlign(Paint.Align.LEFT);
        } else {
            mFolderEdit.setEmpty();
        }
        mPaintFolderText.setTypeface(Typeface.DEFAULT);
        mPaintFolderText.setTextSize(11.5f * d);
        mPaintFolderText.setLetterSpacing(0f);
        mPaintFolderText.setTextAlign(Paint.Align.CENTER);
        mPaintFolderText.setColor(mLightInk ? 0xFF1C1C1E : 0xFFE8E8EA);
        for (int k = 0; k < mFolderRects.size(); k++) {
            RectF r = mFolderRects.get(k);
            if (k == mFolderHot) {
                mPaintFolder.setStyle(Paint.Style.FILL);
                mPaintFolder.setColor((c & 0x00FFFFFF) | 0x40000000);
                canvas.drawCircle(r.centerX(), r.centerY(), r.width() * 0.68f, mPaintFolder);
            }
            drawAppIcon(canvas, r, mFolderApps.get(k));
            CharSequence label = android.text.TextUtils.ellipsize(mApps.get(mFolderApps.get(k)).getLabel(), mPaintFolderText,
                    74f * d, android.text.TextUtils.TruncateAt.END);
            canvas.drawText(label, 0, label.length(), r.centerX(), r.bottom + 17f * d, mPaintFolderText);
        }
    }

    // the group of the app the magnifier is on (free mode), for the clock
    private String groupNameOf(int index) {
        if (mFree == null || index < 0 || index >= mIdentifiers.length) return null;
        nickrout.lenslauncher.util.FreeLayout.Group g = mFree.groupOf(mIdentifiers[index]);
        return g == null ? null : g.name;
    }

    // where slot [slot] sits on the flat grid (no magnification)
    private boolean slotRectFlat(int slot, RectF out) {
        float gridTop = Math.max(mInsets.top, mGridTop);
        float gridBottom = Math.max(mInsets.bottom, mGridBottomReserve);
        Grid grid = gridFor(gridTop, gridBottom, gridCount());
        int cols = grid.getItemCountHorizontal();
        if (cols <= 0) {
            return false;
        }
        int xi = slot % cols;
        int yi = slot / cols;
        float left = mInsets.left + trayX() + (xi + 1) * grid.getSpacingHorizontal() + xi * grid.getItemSize()
                + (yi == grid.getItemCountVertical() - 1 ? lastRowShift(grid) : 0f);
        float top = gridTop + trayY() + (yi + 1) * grid.getSpacingVertical() + yi * grid.getItemSize();
        out.set(left, top, left + grid.getItemSize(), top + grid.getItemSize());
        return true;
    }

    // each group as a box around its apps, the name inside the top-left corner; it follows the magnifier
    private void drawGroups(Canvas canvas, Grid grid, float distortion) {
        if (mFreePlace == null || mFreePlace.boxes.isEmpty()) {
            return;
        }
        int cols = grid.getItemCountHorizontal();
        if (cols != mFreePlace.cols) {
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        float pad = Math.max(3f * d, Math.min(grid.getSpacingHorizontal(), grid.getSpacingVertical()) * 0.4f);
        boolean lens = mTouchX >= 0 && mTouchY >= 0 && distortion > 0f;
        float text = Math.min(9f * d, Math.max(7f * d, grid.getItemSize() * 0.2f));
        mPaintGroupLabel.setTextSize(text);
        mPaintGroupLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mPaintGroupLabel.setLetterSpacing(0.06f);
        int boxNumber = 0;
        for (nickrout.lenslauncher.util.FreeLayout.Box b : mFreePlace.boxes) {
            if (!slotRectFlat(b.row * cols + b.col, mSlotA)
                    || !slotRectFlat((b.row + b.h - 1) * cols + b.col + b.w - 1, mSlotB)) {
                return;
            }
            float sh = grid.getSpacingHorizontal() / 2f, sv = grid.getSpacingVertical() / 2f, item = grid.getItemSize();
            float glow = 3f * d;
            // the biggest ring an app can wear: the usage ring, or the gold favourite mark (drawn further out)
            float ringOf1 = Math.max(0.5f * 1.32f + glow / item, mFavMark == Settings.FAV_MARK_OFF ? 0f : 0.80f);
            float ringOut = item * ringOf1;                                   // an outside app's ring, from its centre
            float ringIn = item * (1f - 2f * BOX_ICON_INSET) * ringOf1;       // an inside app's ring
            // distance from the cell's edge into this box: outside rings reach (ringOut - item/2 - gap); inside rings
            // start at (item/2 + gap - ringIn). Put the line halfway between, never less than 2 dp from either.
            float outReach = ringOut - item / 2f - Math.min(sh, sv);
            float inStart = item / 2f + Math.min(sh, sv) - ringIn;
            float inset = Math.max(2f * d, (outReach + inStart) / 2f);
            float l = mSlotA.left - sh + inset, t = mSlotA.top - sv + inset, r = mSlotB.right + sh - inset, bt = mSlotB.bottom + sv - inset;
            // never past the tray's edge (or the screen's, without a tray)
            float edge = 4f * d;
            float minL = mTray && !mTrayRect.isEmpty() ? mTrayRect.left + edge : mInsets.left + edge;
            float maxR = mTray && !mTrayRect.isEmpty() ? mTrayRect.right - edge : getWidth() - mInsets.right - edge;
            float minT = mTray && !mTrayRect.isEmpty() ? mTrayRect.top + edge : mGridArea.top;
            float maxB = mTray && !mTrayRect.isEmpty() ? mTrayRect.bottom - edge : mGridArea.bottom;
            l = Math.max(l, minL); r = Math.min(r, maxR); t = Math.max(t, minT); bt = Math.min(bt, maxB);
            if (lens) {
                l = LensCalculator.shiftPoint(mTouchX, l, getWidth(), mAnimationMultiplier, distortion);
                r = LensCalculator.shiftPoint(mTouchX, r, getWidth(), mAnimationMultiplier, distortion);
                t = LensCalculator.shiftPoint(mTouchY, t, getHeight(), mAnimationMultiplier, distortion);
                bt = LensCalculator.shiftPoint(mTouchY, bt, getHeight(), mAnimationMultiplier, distortion);
            }
            float radius = Math.min(14f * d, (bt - t) / 4f);
            int c = b.group.colour;
            mPaintGroup.setStyle(Paint.Style.FILL);
            mPaintGroup.setColor((c & 0x00FFFFFF) | (mLightInk ? 0x26000000 : 0x26000000));
            canvas.drawRoundRect(l, t, r, bt, radius, radius, mPaintGroup);
            mPaintGroup.setStyle(Paint.Style.STROKE);
            mPaintGroup.setStrokeWidth(1.1f * d);
            mPaintGroup.setColor((c & 0x00FFFFFF) | 0xB0000000);
            canvas.drawRoundRect(l, t, r, bt, radius, radius, mPaintGroup);
            float lit = boxLight(boxNumber++);
            if (lit > 0f) { // idle moment: the box's edge glows in its own colour, twice over for a soft outside
                mPaintGroup.setStrokeWidth(5f * d);
                mPaintGroup.setColor((c & 0x00FFFFFF) | ((int) (70 * lit) << 24));
                canvas.drawRoundRect(l, t, r, bt, radius, radius, mPaintGroup);
                mPaintGroup.setStrokeWidth(2.2f * d);
                mPaintGroup.setColor((c & 0x00FFFFFF) | ((int) (255 * lit) << 24));
                canvas.drawRoundRect(l, t, r, bt, radius, radius, mPaintGroup);
            }
            mPaintGroupLabel.setColor((c & 0x00FFFFFF) | 0xF0000000);
            String name = android.text.TextUtils.ellipsize(b.group.name.toUpperCase(java.util.Locale.getDefault()),
                    mPaintGroupLabel, Math.max(1f, r - l - radius), android.text.TextUtils.TruncateAt.END).toString();
            canvas.drawText(name, l + Math.max(6f * d, radius * 0.5f), t + text + 2f * d, mPaintGroupLabel);
        }
    }

    private boolean mLettersOn = false; // sorted by name, more than one letter
    private boolean mLettersEnabled = false; // Settings > Home > Letters in the tray
    private float mLetterScale = 1f;
    private int mLetterPlace = 0; // 0 top corner, 1 under the app, 2 above it
    private int mLetterStyle = Settings.DEFAULT_LETTER_STYLE;
    private int mLetterColor = Settings.DEFAULT_LETTER_COLOR;
    // where the letter of the app just measured sits: its visual centre, and for "with a line" the line's two ends
    private float mLx, mLy, mLineX1, mLineY1, mLineX2, mLineY2;
    private final Paint mPaintLetterLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPaintLetterBadge = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int letterColour() {
        switch (mLetterColor) {
            case 1: return mLightInk ? Color.rgb(28, 28, 30) : Color.WHITE;
            case 2: return mLightInk ? Color.rgb(168, 120, 36) : Color.rgb(222, 178, 92);
            case 3: { int ink = mPaintGridName.getColor(); return (ink & 0x00FFFFFF) | (mLightInk ? 0xCC000000 : 0xBF000000); }
            default:
                try {
                    return Color.parseColor(mSettings.getString(Settings.KEY_HIGHLIGHT_COLOR)) | 0xFF000000;
                } catch (Exception e) {
                    return Color.rgb(224, 112, 72);
                }
        }
    }

    // The magnifier gives every letter a new size every frame, and Android keeps a font of its own for each size it has seen
    // (up to 2,048, about 100 KB each with hinting: 300 MB on one phone). Half-pixel steps make that a few dozen
    private void setLetterSize(float size) {
        mPaintLetter.setTextSize(Math.max(1f, Math.round(size * 2f) / 2f));
    }

    /** Sets up mPaintLetter for this icon size and style, and works out where the letter (and its line) go. */
    private void measureLetter(RectF rect, int index) {
        float w = rect.width(), r = w / 2f, cx = rect.centerX(), cy = rect.centerY();
        float size = w * mLetterScale * (mLetterStyle == 0 ? 0.40f : mLetterStyle == 1 ? 0.50f : mLetterStyle == 2 ? 0.78f
                : mLetterStyle == 3 ? 0.34f : 0.38f);
        setLetterSize(size);
        mPaintLetter.setTypeface(Typeface.create("sans-serif-medium", mLetterStyle == 1 || mLetterStyle == 2 || mLetterStyle == 4
                ? Typeface.BOLD : Typeface.NORMAL));
        // a circle the letter (with its outline), or the badge, fits in
        float half = size * (mLetterStyle == 3 ? 0.92f : 0.64f);
        boolean vertical = mLetterPlace == 1 || mLetterPlace == 2;
        mLetterLine = mLetterStyle == 4 && !vertical;
        // same grid at any magnification: k is how much bigger this app is drawn right now
        float k = mGridCache != null && mGridCache.getItemSize() > 0 ? w / mGridCache.getItemSize() : 1f;
        float colGap = mGridCache != null ? mGridCache.getSpacingHorizontal() * k : w * 0.5f;
        float rowGap = mGridCache != null ? mGridCache.getSpacingVertical() * k : w * 0.6f;
        int cols = mGridCache != null ? Math.max(1, mGridCache.getItemCountHorizontal()) : 1;
        float pad = w * 0.06f; // air between the letter and any ring
        if (mLetterPlace == 3) {
            // between apps: the letter sits where four apps meet (the point furthest from every app and its rings),
            // sized so it touches none of their rings or gold marks, and a white line runs down from it through the
            // middle of the gap before the letter's first app, the same space on both sides
            float px = cx - (w + colGap) / 2f, py = cy - (w + rowGap) / 2f;
            // how far the rings and gold marks of the apps around this spot actually reach
            float reach = Math.max(outerReach(rect, index), reachBefore(rect, index, cols));
            float room = (float) Math.hypot((w + colGap) / 2f, (w + rowGap) / 2f) - reach - w * 0.04f;
            room = Math.max(room, w * LETTER_FLOOR);
            // one size for every letter, about a third of an icon (the size setting scales it); smaller only where a
            // neighbour's ring would touch it
            if (mLetterStyle == 3) {
                size = w * 0.20f * mLetterScale; // the badge's circle
                size *= fitLetter(size, room) / 0.85f;
                half = size * 0.85f;
            } else {
                float cap = w * 0.30f * mLetterScale; // a capital fits a circle 0.62 of its height across
                cap *= fitLetter(cap * 0.62f, room);
                size = cap / 0.72f;
                half = cap / 2f;
            }
            setLetterSize(size);
            // the launcher's own type: the clock is thin, the date regular, so the letter is a light weight, not bold
            mPaintLetter.setTypeface(Typeface.create(mLetterStyle == 1 || mLetterStyle == 2 ? "sans-serif-medium" : "sans-serif",
                    mLetterStyle == 1 || mLetterStyle == 2 ? Typeface.BOLD : Typeface.NORMAL));
            mLetterLine = true;
            px = Math.max(px, half + 2f); // the first column: keep the letter on screen
            py = Math.max(py, half + 2f);
            mLetterHalf = half;
            mLx = mLineX1 = mLineX2 = px;
            mLy = py;
            mLineY1 = py + half + Math.max(w * 0.15f, 3f * getResources().getDisplayMetrics().density * k); // clear of the letter
            mLineY2 = cy + r * 0.80f;
            return;
        }
        float reach = mLetterPlace == 1 ? reachBelow(rect, index) : outerReach(rect, index);
        float start = Math.max(reach + pad, w * (mLetterPlace == 1 && mFavMark == 1 ? 0.75f : 0.83f)); // plain letters keep one distance, so a row of them lines up
        if (vertical) {
            float dir = mLetterPlace == 1 ? 1f : -1f;
            int next = index + (int) dir * cols;
            float tall = size * (mLetterStyle == 3 ? 0.92f : 0.51f); // half its height
            float end = w + rowGap - (next < 0 || next >= mApps.size() ? r : dir > 0 ? outerReach(rect, next) : reachBelow(rect, next)) - pad; // where the next row's app begins
            float room = (end - start) / 2f;
            // a tight gap still takes a small letter (the air around it gives a little); with no gap at all it stays
            // big enough to read and the ring goes behind it
            if (room < w * 0.13f) room = room + pad * 0.8f >= w * 0.08f ? Math.min(w * 0.13f, room + pad * 0.8f) : w * 0.13f;
            float fit = fitLetter(tall, room);
            size *= fit;
            tall *= fit;
            setLetterSize(size);
            mLx = cx;
            float at = Math.min(start + tall, Math.max((start + end) / 2f, end - tall));
            // nearer its own app than the next row's, or it reads as that one's letter; only its own rings push it out
            at = Math.min(at, Math.max((w + rowGap) / 2f - w * 0.06f, reach + pad + tall));
            mLy = cy + dir * at;
            mLetterHalf = tall;
            return;
        }
        // the corner: out towards the point where four apps meet, never past it
        float dx = w + colGap, dy = w + rowGap, far = (float) Math.hypot(dx, dy) / 2f;
        float ux = dx / 2f / far, uy = dy / 2f / far;
        float others = reachBefore(rect, index, cols);
        float lw = Math.max(1.3f * getResources().getDisplayMetrics().density, w * 0.035f);
        float gap = w * 0.06f + lw * 1.3f, len = w * 0.13f; // the line's own dark casing counts too
        float room = far - Math.max(reach, others) - pad;
        if (mLetterLine) room = Math.min(room, far - reach - gap - len - gap); // the line fits in between, touching neither
        room = Math.max(room, w * LETTER_FLOOR);
        float fit = fitLetter(half, room);
        size *= fit;
        half *= fit;
        setLetterSize(size);
        float d = (mLetterLine ? reach + gap + len + gap : mLetterStyle == 3 ? reach + pad : start) + half;
        d = Math.min(d, far);
        // clear of the app to the left and the one above as well; the meeting point is the safest place there is
        float toLeft = (float) Math.hypot(dx - d * ux, d * uy), toAbove = (float) Math.hypot(d * ux, dy - d * uy);
        if (Math.min(toLeft, toAbove) < others + pad + half) d = far;
        mLx = cx - d * ux;
        mLy = cy - d * uy;
        mLetterHalf = half;
        float lineIn = reach + gap, lineOut = d - half - gap;
        mLetterLine &= lineOut > lineIn;
        mLineX1 = cx - lineIn * ux; mLineY1 = cy - lineIn * uy;
        mLineX2 = cx - lineOut * ux; mLineY2 = cy - lineOut * uy;
    }

    /**
     * How much to shrink a letter [half] big at the chosen size so that size 10 still fits in [room]. Every step of the
     * size setting stays a different size: 10 fills the room, 5 stays as it is or takes most of it, 1 is well under.
     */
    private float fitLetter(float half, float room) {
        float normal = half / mLetterScale, most = normal * 1.5f; // mLetterScale: 0.6 at size 1, 1 at 5, 1.5 at 10
        if (most <= room) return 1f;
        float mid = Math.min(normal, room * 0.8f);
        float to = mLetterScale <= 1f ? mid * mLetterScale : mid + (room - mid) * (mLetterScale - 1f) / 0.5f;
        return to / half;
    }

    // the smallest a letter gets: on a very full home, gold circles all around leave no free spot, and there a letter
    // you can read on top of one (it has its own outline) beats one too small to see
    private static final float LETTER_FLOOR = 0.16f;

    /** Like outerReach, but downwards: the gold arc is only over the top. */
    private float reachBelow(RectF rect, int index) {
        if (mFavMark != 1 || !hasFavMark(index)) return outerReach(rect, index);
        int mark = mFavMark;
        mFavMark = Settings.FAV_MARK_OFF;
        try {
            return outerReach(rect, index);
        } finally {
            mFavMark = mark;
        }
    }

    // how far the rings of the apps to the left, above, and above left reach
    private float reachBefore(RectF rect, int index, int cols) {
        float reach = rect.width() / 2f;
        boolean left = index % cols != 0, above = index >= cols;
        if (left) reach = Math.max(reach, outerReach(rect, index - 1));
        if (left && NotificationDots.INSTANCE.getEnabled()) { // its orange dot sits in the corner on this side
            float dot = Math.max(LensCalculator.convertDpToPixel(3f, getContext()), rect.width() * 0.12f);
            reach = Math.max(reach, (rect.width() / 2f - dot * 0.6f) * 1.4142f + dot + LensCalculator.convertDpToPixel(1.5f, getContext()));
        }
        if (above) reach = Math.max(reach, outerReach(rect, index - cols));
        if (left && above) reach = Math.max(reach, outerReach(rect, index - cols - 1));
        return reach;
    }

    private float mLetterHalf = 0f; // measureLetter: half the letter's size, or the badge's radius

    /** The tray is as big as it has to be to hold its letters: the first column's and the top or bottom row's stick out. */
    private void growTrayForLetters(float corner) {
        if (!mLettersOn || !mLettersEnabled) return;
        float d = getResources().getDisplayMetrics().density, air = 5f * d;
        float left = mTrayRect.left, top = mTrayRect.top, right = mTrayRect.right, bottom = mTrayRect.bottom;
        for (int i = 0; i < mLetterStart.length; i++) {
            if (!mLetterStart[i] || !restRect(i, mLetterRest)) continue;
            measureLetter(mLetterRest, i);
            float half = mLetterHalf + air;
            left = Math.min(left, mLx - half);
            top = Math.min(top, mLy - half);
            bottom = Math.max(bottom, mLy + half);
            // inside the round corner too: the letter's circle has to fit in the corner's
            float x = mLx - left, y = mLy - top;
            if (x < corner && y < corner) {
                float in = Math.max(0f, corner - half) * 0.7071f;
                left = Math.min(left, mLx - (corner - in));
                top = Math.min(top, mLy - (corner - in));
            }
        }
        float side = Math.max(0f, mTrayRect.left - left); // the same on both sides, or it looks crooked
        left = Math.max(mInsets.left + 3f * d, mTrayRect.left - side);
        right = Math.min(getWidth() - mInsets.right - 3f * d, mTrayRect.right + side);
        mTrayRect.set(left, Math.max(mGridArea.top - 6f * d, top), right, Math.min(mGridArea.bottom + 6f * d, bottom));
    }

    private final RectF mLetterRest = new RectF();
    private boolean mLetterLine = false; // measureLetter: draw the line this time
    private char[] mAppLetter = new char[0];
    private boolean[] mLetterStart = new boolean[0];
    private String mShownLetter = null;
    private final Paint mPaintLetter = new Paint(Paint.ANTI_ALIAS_FLAG);

    // ---- Idle moments (docs/mockups/letters-and-idle-animations.html): HomeActivity picks one now and then when home
    // sits untouched; the ones drawn on the grid live here. Each is short, plays once, and draws nothing otherwise.
    public static final int IDLE_NONE = 0, IDLE_RING = 1, IDLE_GOLD = 2, IDLE_TRAY = 3, IDLE_PING = 4, IDLE_LETTERS = 5,
            IDLE_WAVE = 6, IDLE_RIPPLE = 7, IDLE_BOXES = 8;
    private int mIdleKind = IDLE_NONE;
    private int mIdleTarget = -1;
    private long mIdleStart = 0;
    private long mIdleLength = 1;
    private final RectF mIdleRect = new RectF();
    private int[] mLetterRank = new int[0];
    private final Paint mPaintIdle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private android.graphics.RadialGradient mIdleShader;
    private int mIdleShaderInk;
    private final android.graphics.Matrix mIdleMatrix = new android.graphics.Matrix();
    private final android.graphics.PathMeasure mIdleMeasure = new android.graphics.PathMeasure();
    private final float[] mIdlePos = new float[2];
    private final java.util.Random mIdleRandom = new java.util.Random();

    /** Which grid idle moments make sense right now (each kind as a bit: 1 << kind). */
    public int idleKinds() {
        if (mApps == null || mApps.isEmpty() || mMoving || mAnimationMultiplier > 0.02f) return 0;
        int kinds = 1 << IDLE_WAVE | 1 << IDLE_RIPPLE; // the apps themselves: every layout has them
        if (mFree != null) { // boxes: the marks below are placed for the plain grid
            return mFreePlace != null && !mFreePlace.boxes.isEmpty() ? kinds | 1 << IDLE_BOXES : kinds;
        }
        if (pickIdleTarget(IDLE_RING) >= 0) kinds |= 1 << IDLE_RING;
        if (pickIdleTarget(IDLE_GOLD) >= 0) kinds |= 1 << IDLE_GOLD;
        if (mTray && !mTrayRect.isEmpty()) kinds |= 1 << IDLE_TRAY;
        if (pickIdleTarget(IDLE_PING) >= 0) kinds |= 1 << IDLE_PING;
        if (mLettersOn && mLettersEnabled) kinds |= 1 << IDLE_LETTERS;
        return kinds;
    }

    // a random app that fits the moment: one you use (ring), a favourite (gold) or a new one (ping)
    private int pickIdleTarget(int kind) {
        java.util.List<Integer> fit = new java.util.ArrayList<>();
        int n = Math.min(mApps.size(), mAppIcons == null ? 0 : mAppIcons.size());
        for (int i = 0; i < n; i++) {
            if (mFocusFaded != null && mFocusFaded.contains(mApps.get(i).getPackageName().toString())) continue;
            boolean ok = kind == IDLE_RING ? haloIntensity(i) > 0.35f : kind == IDLE_GOLD ? hasFavMark(i) : kind == IDLE_PING && isNewApp(i);
            if (ok) fit.add(i);
        }
        return fit.isEmpty() ? -1 : fit.get(mIdleRandom.nextInt(fit.size()));
    }

    public void playIdle(int kind) {
        mIdleKind = kind;
        mIdleTarget = kind == IDLE_RING || kind == IDLE_GOLD || kind == IDLE_PING ? pickIdleTarget(kind) : -1;
        mIdleRect.setEmpty();
        mIdleStart = android.os.SystemClock.uptimeMillis();
        int letters = 0;
        for (boolean b : mLetterStart) if (b) letters++;
        int cols = mGridCache == null ? 1 : mGridCache.getItemCountHorizontal(), rows = mGridCache == null ? 1 : mGridCache.getItemCountVertical();
        if (kind == IDLE_RIPPLE) { // from any spot in the middle half of the grid
            mRippleCol = cols * (0.25f + 0.5f * mIdleRandom.nextFloat());
            mRippleRow = rows * (0.25f + 0.5f * mIdleRandom.nextFloat());
        }
        mIdleLength = kind == IDLE_WAVE ? (long) ((cols + rows) * WAVE_STEP + WAVE_BUMP)
                : kind == IDLE_RIPPLE ? (long) (Math.hypot(cols, rows) * RIPPLE_STEP + WAVE_BUMP)
                : kind == IDLE_BOXES ? 700 + (mFreePlace == null ? 0 : mFreePlace.boxes.size()) * 260L
                : kind == IDLE_RING ? 1500 : kind == IDLE_GOLD ? 1100 : kind == IDLE_TRAY ? 3200 : kind == IDLE_PING ? 1400
                : 600 + letters * 90L;
        invalidate();
    }

    /** Any touch ends the moment at once. */
    public void stopIdle() {
        if (mIdleKind != IDLE_NONE) {
            mIdleKind = IDLE_NONE;
            invalidate();
        }
    }

    private float idleProgress() {
        if (mIdleKind == IDLE_NONE) return -1f;
        float p = (android.os.SystemClock.uptimeMillis() - mIdleStart) / (float) mIdleLength;
        if (p >= 1f || mMoving) {
            mIdleKind = IDLE_NONE;
            return -1f;
        }
        return p;
    }

    // the wave runs corner to corner through the apps, the ripple spreads from one spot; each app swells a little in turn
    private static final float WAVE_STEP = 55f, RIPPLE_STEP = 95f, WAVE_BUMP = 460f;
    private float mRippleCol, mRippleRow;

    private void waveApp(RectF rect, int col, int row) {
        if (mIdleKind != IDLE_WAVE && mIdleKind != IDLE_RIPPLE) return;
        float after = mIdleKind == IDLE_WAVE ? (col + row) * WAVE_STEP
                : (float) Math.hypot(col - mRippleCol, row - mRippleRow) * RIPPLE_STEP;
        float t = (android.os.SystemClock.uptimeMillis() - mIdleStart - after) / WAVE_BUMP;
        if (t <= 0f || t >= 1f) return;
        float bump = (float) Math.sin(Math.PI * t);
        float grow = rect.width() * 0.09f * bump, lift = mIdleKind == IDLE_WAVE ? rect.width() * 0.12f * bump : 0f;
        rect.inset(-grow, -grow);
        rect.offset(0f, -lift);
    }

    // how brightly box number n is lit while the boxes light up one after another
    private float boxLight(int n) {
        if (mIdleKind != IDLE_BOXES) return 0f;
        float t = (android.os.SystemClock.uptimeMillis() - mIdleStart - n * 260f) / 700f;
        return t <= 0f || t >= 1f ? 0f : (float) Math.sin(Math.PI * t);
    }

    // how far the A to Z wave has lifted this letter: 0 to 1 and back, one letter after another
    private float letterWave(int index) {
        if (mIdleKind != IDLE_LETTERS || index >= mLetterRank.length || mLetterRank[index] < 0) return 0f;
        float t = (android.os.SystemClock.uptimeMillis() - mIdleStart) - mLetterRank[index] * 90f;
        if (t < 0 || t > 420) return 0f;
        return (float) Math.sin(Math.PI * t / 420f);
    }

    private void drawIdle(Canvas canvas) {
        float p = idleProgress();
        if (p < 0f) return;
        float d = getResources().getDisplayMetrics().density;
        float env = (float) Math.sin(Math.PI * p); // fade in and out
        mPaintIdle.setShader(null);
        mPaintIdle.setStyle(Paint.Style.STROKE);
        mPaintIdle.setStrokeCap(Paint.Cap.ROUND);
        int ink = mLightInk ? Color.rgb(40, 40, 44) : Color.WHITE;
        if ((mIdleKind == IDLE_RING || mIdleKind == IDLE_GOLD || mIdleKind == IDLE_PING) && mIdleRect.isEmpty()) {
            postInvalidateOnAnimation(); // the target is drawn this frame; the effect starts on the next
            return;
        }
        float cx = mIdleRect.centerX(), cy = mIdleRect.centerY(), r = mIdleRect.width() / 2f;
        if (mIdleKind == IDLE_RING) {
            // a short bright arc runs once around the app's white ring
            float rad = mHaloStyle == 3 ? r * 1.22f : r * 1.30f;
            mPaintIdle.setStrokeWidth(Math.max(2f * d, r * 0.09f));
            mPaintIdle.setColor(ink);
            mPaintIdle.setAlpha((int) (235 * env));
            RectF o = new RectF(cx - rad, cy - rad, cx + rad, cy + rad);
            canvas.drawArc(o, -90f + 360f * p, 46f, false, mPaintIdle);
        } else if (mIdleKind == IDLE_GOLD) {
            // a four-point sparkle on the gold mark, top right
            float rad = mIdleRect.width() * 0.77f, a = (float) Math.toRadians(-45);
            float sx = cx + (float) Math.cos(a) * rad, sy = cy + (float) Math.sin(a) * rad;
            float len = Math.max(5f * d, r * 0.34f) * (0.3f + 0.9f * env);
            mPaintIdle.setStrokeWidth(Math.max(1.6f * d, r * 0.06f));
            mPaintIdle.setColor(mLightInk ? Color.rgb(168, 120, 36) : Color.rgb(241, 208, 138));
            mPaintIdle.setAlpha((int) (255 * env));
            canvas.save();
            canvas.rotate(45f * p, sx, sy);
            canvas.drawLine(sx - len, sy, sx + len, sy, mPaintIdle);
            canvas.drawLine(sx, sy - len, sx, sy + len, mPaintIdle);
            canvas.restore();
        } else if (mIdleKind == IDLE_PING) {
            // the orange new-app dot sends out one ring
            float ring = newDotRingRadius(mIdleRect, mIdleTarget);
            float py = ring > 0f ? cy + ring : mIdleRect.bottom + getResources().getDimension(R.dimen.margin_new_app_tag);
            float rr = getResources().getDimension(R.dimen.radius_new_app_tag);
            mPaintIdle.setStrokeWidth(1.5f * d);
            mPaintIdle.setColor(mPaintNewAppTag.getColor());
            mPaintIdle.setAlpha((int) (230 * (1f - p)));
            canvas.drawCircle(cx, py, rr * (1f + 2.6f * p), mPaintIdle);
        } else if (mIdleKind == IDLE_TRAY) {
            // a soft light travels once around the tray's edge
            mIdleMeasure.setPath(mTrayClip, true);
            float len = mIdleMeasure.getLength();
            if (len > 0f && mIdleMeasure.getPosTan(len * p, mIdlePos, null)) {
                float g = 26f * d;
                mPaintIdle.setStyle(Paint.Style.FILL);
                if (mIdleShader == null || mIdleShaderInk != ink) { // one unit gradient, moved with a matrix
                    mIdleShader = new android.graphics.RadialGradient(0f, 0f, 1f,
                            Color.argb(150, Color.red(ink), Color.green(ink), Color.blue(ink)), Color.TRANSPARENT,
                            android.graphics.Shader.TileMode.CLAMP);
                    mIdleShaderInk = ink;
                }
                mIdleMatrix.setScale(g, g);
                mIdleMatrix.postTranslate(mIdlePos[0], mIdlePos[1]);
                mIdleShader.setLocalMatrix(mIdleMatrix);
                mPaintIdle.setShader(mIdleShader);
                mPaintIdle.setAlpha((int) (255 * env));
                canvas.drawCircle(mIdlePos[0], mIdlePos[1], g, mPaintIdle);
                mPaintIdle.setShader(null);
                mPaintIdle.setAlpha(255);
            }
        }
        postInvalidateOnAnimation();
    }

    // ---- Suggestions (util/Suggestions.kt): a green ring on the app you usually open around now. It takes the place of the
    // usage ring on that app and never reaches past it, so nothing else on home has to move. It comes up once, stays a few
    // seconds and goes: a hint in the background, not something that asks for attention.
    private String mSuggested = null;
    private long mRingStay = RING_STAY_MS;
    private Runnable mSuggestInside = null; // open this chat rather than the app
    private String mSuggestedWhy = null; // "first thing in the day", said with the name under the magnifier
    private long mSuggestedSince = 0;
    private Runnable mSuggestSeen = null;
    private static final long RING_POP_MS = 220L, RING_BLINK_MS = 460L, RING_IN_MS = RING_POP_MS + 2 * RING_BLINK_MS, RING_STAY_MS = 8000L, RING_STAY_LONG_MS = 14000L, RING_OUT_MS = 700L, RING_SEEN_MS = 1500L;
    private final Paint mPaintSuggest = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable mSuggestEnd = new Runnable() {
        @Override
        public void run() {
            endSuggestion();
        }
    };

    private static final int COOL_ALPHA = 105;
    private java.util.Set<String> mCooling = java.util.Collections.emptySet();

    public void setCooling(java.util.Set<String> pkgs) {
        java.util.Set<String> next = pkgs == null ? java.util.Collections.<String>emptySet() : pkgs;
        if (next.equals(mCooling)) return;
        mCooling = next;
        invalidate();
    }

    /** Show the ring on [pkg] once. [seen] runs when it has been on screen long enough to be seen. */
    public void showSuggestion(String pkg, String why, Runnable seen) {
        showSuggestion(pkg, why, seen, false, null);
    }

    /** [longer]: a habit you confirmed is overdue, the ring waits for you. [inside]: letting go on it opens this instead (one chat); [why] says so. */
    public void showSuggestion(String pkg, String why, Runnable seen, boolean longer, Runnable inside) {
        if (mSuggested != null) {
            if (mSuggested.equals(pkg)) return; // on its way already
            endSuggestion();
        }
        if (pkg == null) return;
        mSuggested = pkg;
        mSuggestedWhy = why;
        mSuggestSeen = seen;
        mSuggestInside = inside;
        mRingStay = longer ? RING_STAY_LONG_MS : RING_STAY_MS;
        mSuggestedSince = android.os.SystemClock.uptimeMillis();
        removeCallbacks(mSuggestEnd);
        postDelayed(mSuggestEnd, RING_IN_MS + mRingStay + RING_OUT_MS);
        invalidate();
    }

    /** The ring goes now (its time is over, or home is left). Counts as seen when it was there for a moment. */
    public void endSuggestion() {
        removeCallbacks(mSuggestEnd);
        if (mSuggested == null) return;
        boolean long_ = android.os.SystemClock.uptimeMillis() - mSuggestedSince >= RING_SEEN_MS;
        Runnable seen = mSuggestSeen;
        mSuggested = null;
        mSuggestedWhy = null;
        mSuggestSeen = null;
        mSuggestInside = null;
        invalidate();
        if (long_ && seen != null) seen.run();
    }

    private boolean ringOn(int index) {
        if (mApps == null || index < 0 || index >= mApps.size()) return false;
        if (mPicturing) return index == mExGlow && mSettings.getBoolean(Settings.KEY_SUGGESTIONS);
        return mSuggested != null && mSuggested.equals(mApps.get(index).getPackageName().toString());
    }

    // 0 to 1: it pops up, blinks twice so that it is noticed, stays, goes. Without motion it is simply there, then gone
    private float ringStrength() {
        if (mPicturing || mReducedMotion) return 1f;
        long t = android.os.SystemClock.uptimeMillis() - mSuggestedSince;
        if (t < RING_POP_MS) return t / (float) RING_POP_MS;
        if (t < RING_IN_MS) return 0.5f + 0.5f * (float) Math.cos(2 * Math.PI * (t - RING_POP_MS) / RING_BLINK_MS);
        return Math.max(0f, Math.min(1f, (RING_IN_MS + mRingStay + RING_OUT_MS - t) / (float) RING_OUT_MS));
    }

    /** The ring stands in for the usage ring now (they change over half way through the fade). */
    private boolean isSuggested(int index) {
        if (!ringOn(index)) return false;
        long t = android.os.SystemClock.uptimeMillis() - mSuggestedSince;
        // while it blinks the usage ring stays away: green and nothing, not green and white
        return t >= RING_POP_MS && t < RING_IN_MS || ringStrength() >= 0.5f;
    }

    private float suggestStroke(float w) {
        return Math.max(LensCalculator.convertDpToPixel(2.2f, getContext()), w * 0.1f);
    }

    // its outer edge is the usage ring's outer edge, whatever the size
    private float suggestRadius(float w) {
        return usageReach(w) - suggestStroke(w) / 2f;
    }

    private float usageReach(float w) {
        if (mHaloStyle == 3 && mUsageRingsEnabled) { // the ring of dots is a hair smaller
            return w * 0.61f + Math.max(LensCalculator.convertDpToPixel(1.0f, getContext()), w * 0.04f);
        }
        return w * 0.65f + LensCalculator.convertDpToPixel(1.2f, getContext());
    }

    private int suggestGreen() {
        return mLightInk ? Color.rgb(22, 146, 72) : Color.rgb(74, 226, 122);
    }

    private void drawSuggestionRing(Canvas canvas, RectF rect, int index) {
        if (!ringOn(index)) return;
        float strength = ringStrength();
        float w = rect.width();
        mPaintSuggest.setStyle(Paint.Style.STROKE);
        mPaintSuggest.setColor(suggestGreen());
        mPaintSuggest.setAlpha(Math.round(255 * strength));
        mPaintSuggest.setStrokeWidth(suggestStroke(w));
        long t = android.os.SystemClock.uptimeMillis() - mSuggestedSince;
        // popping up it grows out of the icon to its size, never past it
        float grown = mPicturing || mReducedMotion || t >= RING_POP_MS ? 1f : 0.75f + 0.25f * strength;
        canvas.drawCircle(rect.centerX(), rect.centerY(), suggestRadius(w) * grown, mPaintSuggest);
        if (mPicturing || mReducedMotion) return;
        if (t < RING_IN_MS || strength < 1f) {
            postInvalidateOnAnimation();
        } else if (t < RING_IN_MS + mRingStay) {
            postInvalidateDelayed(RING_IN_MS + mRingStay - t); // nothing moves until it starts to go
        }
    }

    private void buildLetters() {
        int n = mApps == null ? 0 : mApps.size();
        mAppLetter = new char[n];
        mLetterStart = new boolean[n];
        int groups = 0;
        for (int i = 0; i < n; i++) {
            CharSequence label = mApps.get(i).getLabel();
            char c = label == null || label.length() == 0 ? '#' : Character.toUpperCase(label.charAt(0));
            mAppLetter[i] = Character.isLetter(c) ? c : '#';
            mLetterStart[i] = i == 0 || mAppLetter[i] != mAppLetter[i - 1];
            if (mLetterStart[i]) groups++;
        }
        mLetterRank = new int[n];
        int rank = 0;
        for (int i = 0; i < n; i++) {
            mLetterRank[i] = mLetterStart[i] ? rank++ : -1;
        }
        nickrout.lenslauncher.util.AppSorter.SortType sort = mSettings.getSortType();
        mLettersOn = !mFreeMode && groups > 1 && (sort == nickrout.lenslauncher.util.AppSorter.SortType.LABEL_ASCENDING
                || sort == nickrout.lenslauncher.util.AppSorter.SortType.LABEL_DESCENDING);
    }

    // small and faint, tucked into the empty corner of the icon's square, so it is there when you look for it
    // and easy to ignore when you don't. Scales with the icon, so it grows under the magnifier too.
    /** A letter is drawn under this app (not in the corner). */
    private boolean letterUnder(int index) {
        return mLettersOn && mLettersEnabled && mLetterPlace == 1
                && index >= 0 && index < mLetterStart.length && mLetterStart[index];
    }

    // letters are drawn last, on top of every icon and ring around them (only a few: the first app of each letter)
    private final java.util.ArrayList<RectF> mLetterRects = new java.util.ArrayList<>();
    private final java.util.ArrayList<Integer> mLetterIndexes = new java.util.ArrayList<>();
    private int mLetterCount = 0;

    private void queueLetter(RectF rect, int index) {
        if (!mLettersOn || !mLettersEnabled || index < 0 || index >= mLetterStart.length || !mLetterStart[index]) {
            return;
        }
        if (mLetterCount == mLetterRects.size()) {
            mLetterRects.add(new RectF());
            mLetterIndexes.add(0);
        }
        mLetterRects.get(mLetterCount).set(rect);
        mLetterIndexes.set(mLetterCount, index);
        mLetterCount++;
    }

    private void drawQueuedLetters(Canvas canvas) {
        for (int i = 0; i < mLetterCount; i++) {
            drawCornerLetter(canvas, mLetterRects.get(i), mLetterIndexes.get(i));
        }
        mLetterCount = 0;
    }

    private final Paint mPaintLetterOutline = new Paint(Paint.ANTI_ALIAS_FLAG);

    private void drawCornerLetter(Canvas canvas, RectF rect, int index) {
        if (!mLettersOn || !mLettersEnabled || index < 0 || index >= mLetterStart.length || !mLetterStart[index]) {
            return;
        }
        int col = letterColour();
        measureLetter(rect, index);
        mPaintLetter.setColor(col);
        int saved = -1;
        float bump = letterWave(index);
        if (bump > 0f) {
            saved = canvas.save();
            float sc = 1f + 0.35f * bump; // the wave: each letter grows a little in turn, A first
            canvas.scale(sc, sc, mLx, mLy);
        }
        try {
            drawLetterNow(canvas, rect, index, col);
        } finally {
            if (saved >= 0) canvas.restoreToCount(saved);
        }
    }

    private void drawLetterNow(Canvas canvas, RectF rect, int index, int col) {
        float centre = -(mPaintLetter.descent() + mPaintLetter.ascent()) / 2f;
        String letter = String.valueOf(mAppLetter[index]);
        int bg = mLightInk ? Color.argb(235, 244, 242, 238) : Color.argb(235, 13, 13, 15);
        if (mLetterLine) {
            float lw = Math.max(1.3f * getResources().getDisplayMetrics().density, rect.width() * 0.035f);
            mPaintLetterLine.setStrokeCap(Paint.Cap.ROUND);
            mPaintLetterLine.setStyle(Paint.Style.STROKE);
            mPaintLetterLine.setColor(bg);
            mPaintLetterLine.setStrokeWidth(lw * 2.6f);
            canvas.drawLine(mLineX1, mLineY1, mLineX2, mLineY2, mPaintLetterLine);
            // between apps the line is plain ink (white, dark in light mode) and only the letter wears the colour
            mPaintLetterLine.setColor(mLetterPlace == 3 ? (mLightInk ? Color.argb(150, 40, 40, 44) : Color.argb(150, 245, 245, 247)) : col);
            mPaintLetterLine.setStrokeWidth(mLetterPlace == 3 ? lw * 0.7f : lw);
            canvas.drawLine(mLineX1, mLineY1, mLineX2, mLineY2, mPaintLetterLine);
        }
        if (mLetterStyle == 3) {
            // badge: the letter in a small circle the tray's colour, with a coloured edge
            float rb = mPaintLetter.getTextSize() * 0.85f;
            mPaintLetterBadge.setStyle(Paint.Style.FILL);
            mPaintLetterBadge.setColor(bg);
            canvas.drawCircle(mLx, mLy, rb, mPaintLetterBadge);
            mPaintLetterBadge.setStyle(Paint.Style.STROKE);
            mPaintLetterBadge.setStrokeWidth(Math.max(1.2f * getResources().getDisplayMetrics().density, rb * 0.12f));
            mPaintLetterBadge.setColor(col);
            canvas.drawCircle(mLx, mLy, rb, mPaintLetterBadge);
            canvas.drawText(letter, mLx, mLy + centre, mPaintLetter);
            return;
        }
        // an outline in the tray's colour keeps the letter (and its line) readable where it crosses a ring or an icon
        mPaintLetterOutline.set(mPaintLetter);
        mPaintLetterOutline.setStyle(Paint.Style.STROKE);
        mPaintLetterOutline.setStrokeJoin(Paint.Join.ROUND);
        mPaintLetterOutline.setStrokeWidth(mPaintLetter.getTextSize() * (mLetterPlace == 3 ? 0.12f : 0.22f));
        mPaintLetterOutline.setColor(bg);
        canvas.drawText(letter, mLx, mLy + centre, mPaintLetterOutline);
        canvas.drawText(letter, mLx, mLy + centre, mPaintLetter);
    }

    // tell home which letter the magnifier is on, only when it changes
    private void reportLetter() {
        String letter = mLettersOn && mLettersEnabled && mMoving && mSelectIndex >= 0 && mSelectIndex < mAppLetter.length
                ? String.valueOf(mAppLetter[mSelectIndex]) : null;
        if (mFree != null) {
            letter = mMoving ? groupNameOf(mSelectIndex) : null; // free mode: the clock shows the group you are in
        }
        if (!android.text.TextUtils.equals(letter, mShownLetter)) {
            mShownLetter = letter;
            if (mLensListener != null) {
                mLensListener.onLensLetter(letter);
            }
        }
    }

    private String[] mPackages = new String[0];
    private int mAppsVersion = 0;
    private String mSlotKey = "";
    private long mSlotAt = 0;

    // cheap when nothing changed: the full mapping is only rebuilt when the grid, the apps or the settings change,
    // or once a minute (usage moves slowly)
    private void updateSlotMap(Grid grid) {
        if (mFreePlace != null) {
            mSlotToApp = mFreePlace.cells;
            mSlotKey = null;
            return;
        }
        if (mApps == null || mSettings.getSortType() != nickrout.lenslauncher.util.AppSorter.SortType.THUMB_REACH
                || grid.getItemCountHorizontal() <= 0) {
            mSlotToApp = null;
            return;
        }
        boolean screenTime = mSettings.getInt(Settings.KEY_HALO_SOURCE, Settings.DEFAULT_HALO_SOURCE) == 1
                && nickrout.lenslauncher.util.SystemUsage.hasAccessCached(getContext());
        boolean left = mSettings.getBoolean(Settings.KEY_LEFT_HANDED);
        String key = mAppsVersion + "|" + grid.getItemCountHorizontal() + "|" + grid.getItemCountVertical() + "|" + left + "|" + screenTime;
        long now = System.currentTimeMillis();
        if (mSlotToApp != null && key.equals(mSlotKey) && now - mSlotAt < 60_000L) {
            return;
        }
        mSlotKey = key;
        mSlotAt = now;
        mSlotToApp = nickrout.lenslauncher.util.ThumbReach.mapping(getContext(), mIdentifiers, mPackages,
                grid.getItemCountHorizontal(), grid.getItemCountVertical(), left, screenTime);
    }

    private int appAtSlot(int slot) {
        if (mSlotToApp == null || slot < 0 || slot >= mSlotToApp.length) {
            return slot;
        }
        return mSlotToApp[slot];
    }

    // Where app [index] sits on the resting grid (no magnification). False if it is not on the grid.
    private boolean restRect(int index, RectF out) {
        if (mApps == null || index < 0 || index >= mApps.size()) {
            return false;
        }
        float gridTop = Math.max(mInsets.top, mGridTop);
        float gridBottom = Math.max(mInsets.bottom, mGridBottomReserve);
        Grid grid = gridFor(gridTop, gridBottom, gridCount());
        if (grid.getItemCountHorizontal() <= 0) {
            return false;
        }
        updateSlotMap(grid);
        int slot = mSlotToApp == null ? index : (mFreePlace != null && mSlotToApp == mFreePlace.cells) ? mFreeAppSlot[index] : nickrout.lenslauncher.util.ThumbReach.slotOf(index);
        int xi = slot % grid.getItemCountHorizontal();
        int yi = slot / grid.getItemCountHorizontal();
        float left = mInsets.left + trayX() + (xi + 1) * grid.getSpacingHorizontal() + xi * grid.getItemSize()
                + (yi == grid.getItemCountVertical() - 1 ? lastRowShift(grid) : 0f);
        float top = gridTop + trayY() + (yi + 1) * grid.getSpacingVertical() + yi * grid.getItemSize();
        out.set(left, top, left + grid.getItemSize(), top + grid.getItemSize());
        return true;
    }

    // Index of the app icon at (x, y) on the resting grid (no magnification), or -1. Fills outRect.
    private int hitTest(float x, float y, RectF outRect) {
        if (mApps == null || mApps.isEmpty()) {
            return -1;
        }
        float gridTop = Math.max(mInsets.top, mGridTop);
        float gridBottom = Math.max(mInsets.bottom, mGridBottomReserve);
        Grid grid = gridFor(gridTop, gridBottom, gridCount());
        updateSlotMap(grid);
        for (int yi = 0; yi < grid.getItemCountVertical(); yi++) {
            for (int xi = 0; xi < grid.getItemCountHorizontal(); xi++) {
                int index = yi * grid.getItemCountHorizontal() + xi;
                if (index >= gridCount()) {
                    return -1;
                }
                float left = mInsets.left + trayX() + (xi + 1) * grid.getSpacingHorizontal() + xi * grid.getItemSize()
                        + (yi == grid.getItemCountVertical() - 1 ? lastRowShift(grid) : 0f);
                float top = gridTop + trayY() + (yi + 1) * grid.getSpacingVertical() + yi * grid.getItemSize();
                if (x >= left && x <= left + grid.getItemSize() && y >= top && y <= top + grid.getItemSize()) {
                    outRect.set(left, top, left + grid.getItemSize(), top + grid.getItemSize());
                    int app = appAtSlot(index);
                    return app < 0 ? -1 : app; // an empty cell inside a box
                }
            }
        }
        return -1;
    }

    private boolean isFlick(MotionEvent up) {
        if (mVelocity == null || !mSettings.getBoolean(Settings.KEY_FLICK_CANCEL)) {
            return false;
        }
        mVelocity.addMovement(up);
        mVelocity.computeCurrentVelocity(1000);
        float speed = (float) Math.hypot(mVelocity.getXVelocity(), mVelocity.getYVelocity());
        mVelocity.recycle();
        mVelocity = null;
        return speed > LensCalculator.convertDpToPixel(FLICK_DP_PER_S, getContext());
    }

    // Let go while the lens is open: freeze the selection and open the app right away (the window grows out of the
    // magnified icon), while the lens closes underneath. Waiting for the close animation added 200 ms to every launch.
    // In the cancel zone nothing is selected, so nothing opens.
    private void releaseLens() {
        mAnimationHiding = true; // stops the next frame from changing the selection before the animation starts
        if (mCancelArmed) {
            noteReach(nickrout.lenslauncher.util.Aim.End.CANCELLED);
            mSelectIndex = -1;
            mRectToSelect = null;
            if (mSettings.getBoolean(Settings.KEY_VIBRATE_APP_LAUNCH)) {
                performHapticFeedback(android.os.Build.VERSION.SDK_INT >= 30
                        ? HapticFeedbackConstants.REJECT : HapticFeedbackConstants.LONG_PRESS); // double: nothing opens
            }
        } else {
            performLaunchVibration();
            nickrout.lenslauncher.util.FreeLayout.Group box = mPickListener == null ? groupOfIndex(mSelectIndex) : null;
            if (box != null) {
                mSelectIndex = -1; // lifted on a box: open it
                openFolder(box, false);
            } else if (mSelectIndex >= 0) {
                noteReach(nickrout.lenslauncher.util.Aim.End.OPENED);
                launchApp();
                mLaunched = true;
            } else {
                noteReach(nickrout.lenslauncher.util.Aim.End.NOTHING);
            }
        }
        startAnimation(new LensAnimation(false));
    }

    // Close the lens instantly without launching anything.
    public void resetLens() {
        mJoystickDriving = false;
        mFingerDriving = false;
        mCancelArmed = false;
        mSuppressLaunch = true;
        clearAnimation(); // fires onAnimationEnd synchronously for a running animation
        mSuppressLaunch = false;
        mLaunched = false;
        notifyLensProgress(0f);
        mMoving = false;
        mAnimationHiding = false;
        mAnimationMultiplier = 0.0f;
        mSelectIndex = -1;
        mTouchX = -Float.MAX_VALUE;
        mTouchY = -Float.MAX_VALUE;
        invalidate();
    }

    private void drawWorkspaceBackground(Canvas canvas) {
        // the shading is there to lift icons off a photo; a solid light page does not need it (it turned the edges grey)
        // nor does a light wallpaper, where the icons and letters are dark on light already
        if (mPageColor == 0 && !mLightInk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            mWorkspaceBackgroundDrawable.setBounds(0, 0, getWidth(), getHeight());
            mWorkspaceBackgroundDrawable.draw(canvas);
        }
    }

    private void drawTouchSelection(Canvas canvas) {
        canvas.drawCircle(mTouchX, mTouchY, getResources().getDimension(R.dimen.radius_touch_selection), mPaintTouchSelection);
    }

    // calculateGrid only changes with the area, the app count and the icon size: compute it once, not every frame
    private Grid mGridCache;
    private int mGridCacheW = -1, mGridCacheH = -1, mGridCacheCount = -1;
    private float mGridCacheIcon = -1f;

    private Grid cachedGrid(int gridW, int gridH, int itemCount) {
        float iconSize = mSettings.getFloat(Settings.KEY_ICON_SIZE);
        if (mGridCache == null || gridW != mGridCacheW || gridH != mGridCacheH || itemCount != mGridCacheCount
                || iconSize != mGridCacheIcon) {
            mGridCache = LensCalculator.calculateGrid(getContext(), gridW, gridH, itemCount);
            mGridCacheW = gridW;
            mGridCacheH = gridH;
            mGridCacheCount = itemCount;
            mGridCacheIcon = iconSize;
        }
        return mGridCache;
    }

    // A short last row (fewer apps than columns) slides left, to the centre, or right (Settings > Home > Last row)
    private float lastRowShift(Grid g) {
        int cols = g.getItemCountHorizontal();
        int rows = g.getItemCountVertical();
        if (cols <= 0 || rows <= 0) {
            return 0f;
        }
        int inLast = g.getItemCount() - (rows - 1) * cols;
        if (inLast <= 0 || inLast >= cols) {
            return 0f;
        }
        int align = mSettings.getInt(Settings.KEY_LAST_ROW, Settings.DEFAULT_LAST_ROW);
        float empty = (cols - inLast) * (g.getItemSize() + g.getSpacingHorizontal());
        return align == 2 ? empty : align == 1 ? empty / 2f : 0f;
    }

    private void updateGridArea() {
        float gridTop = mDrawType == DrawType.APPS ? Math.max(mInsets.top, mGridTop) : mInsets.top;
        float gridBottom = mDrawType == DrawType.APPS ? Math.max(mInsets.bottom, mGridBottomReserve) : mInsets.bottom;
        mGridArea.set(mInsets.left, gridTop, getWidth() - mInsets.right, getHeight() - gridBottom);
    }

    private void drawGrid(Canvas canvas, int itemCount) {
        float gridTop = mDrawType == DrawType.APPS ? Math.max(mInsets.top, mGridTop) : mInsets.top;
        float gridBottom = mDrawType == DrawType.APPS ? Math.max(mInsets.bottom, mGridBottomReserve) : mInsets.bottom;
        Grid grid = gridFor(gridTop, gridBottom, itemCount);
        final float tx = trayX();
        final float ty = trayY();
        // read once per frame, not once per icon
        final float distortion = currentDistortion() * (mJoystickDriving ? JOYSTICK_ZOOM : 1f);
        final float scale = mSettings.getFloat(Settings.KEY_SCALE_FACTOR);
        mGridArea.set(mInsets.left, gridTop, getWidth() - mInsets.right, getHeight() - gridBottom);
        mGridTopUsed = gridTop;
        if (mDrawType == DrawType.APPS) {
            updateSlotMap(grid);
        }
        mGridCellWidth = grid.getItemSize() + grid.getSpacingHorizontal();
        final float lastRowShift = lastRowShift(grid);
        final int lastRow = grid.getItemCountVertical() - 1;
        if (mDrawType == DrawType.APPS) {
            drawGroups(canvas, grid, distortion);
        }
        mInsideRect = false;
        // joystick: if the lens point is between icons, snap to the nearest one so letting go always opens what you see
        int nearestIndex = -1;
        RectF previousRect = null; // where the currently selected app is drawn this frame
        float nearestDistance = Float.MAX_VALUE;
        int plainNearest = -1; // without anyone's head start
        float plainDistance = Float.MAX_VALUE;
        final float leanCell = mJoystickDriving ? leanCell(Math.min(grid.getItemSize() + grid.getSpacingHorizontal(),
                grid.getItemSize() + grid.getSpacingVertical()), distortion) : 1f;
        RectF nearestRect = null;
        int selectIndex = -1;
        mRectToSelect = null;

        for (int yi = 0; yi < grid.getItemCountVertical(); yi++) {
            float y = yi;
            for (int xi = 0; xi < grid.getItemCountHorizontal(); xi++) {
                float x = xi;

                int currentItem = (int) (y * ((float) grid.getItemCountHorizontal()) + (x + 1.0f));
                int currentIndex = appAtSlot(currentItem - 1); // thumb reach rearranges which app sits where
                if (mDrawType == DrawType.APPS && currentIndex < 0) {
                    continue; // free mode: an empty cell inside a box
                }

                if (currentItem <= grid.getItemCount() || mDrawType == DrawType.CIRCLES) {
                    RectF rect = mScratchRect;
                    rect.left = mInsets.left + tx + (x + 1.0f) * grid.getSpacingHorizontal() + x * grid.getItemSize()
                            + (yi == lastRow && mDrawType == DrawType.APPS ? lastRowShift : 0f);
                    rect.top = gridTop + ty + (y + 1.0f) * grid.getSpacingVertical() + y * grid.getItemSize();
                    rect.right = rect.left + grid.getItemSize();
                    rect.bottom = rect.top + grid.getItemSize();

                    float animationMultiplier;
                    if (mDrawType == DrawType.APPS) {
                        animationMultiplier = mAnimationMultiplier;
                    } else {
                        animationMultiplier = 1.0f;
                    }

                    if (mTouchX >= 0 && mTouchY >= 0) {
                        float shiftedCenterX = LensCalculator.shiftPoint(mTouchX, rect.centerX(), getWidth(), animationMultiplier, distortion);
                        float shiftedCenterY = LensCalculator.shiftPoint(mTouchY, rect.centerY(), getHeight(), animationMultiplier, distortion);
                        float scaledCenterX = LensCalculator.scalePoint(mTouchX, rect.centerX(), rect.width(), getWidth(), animationMultiplier, distortion, scale);
                        float scaledCenterY = LensCalculator.scalePoint(mTouchY, rect.centerY(), rect.height(), getHeight(), animationMultiplier, distortion, scale);
                        float newSize = LensCalculator.calculateSquareScaledSize(scaledCenterX, shiftedCenterX, scaledCenterY, shiftedCenterY);

                        if (distortion > 0.0f && scale > 0.0f) {
                            LensCalculator.calculateRect(rect, shiftedCenterX, shiftedCenterY, newSize);
                        } else if (distortion > 0.0f && scale == 0.0f) {
                            LensCalculator.calculateRect(rect, shiftedCenterX, shiftedCenterY, rect.width());
                        }

                        if (currentIndex == mSelectIndex) {
                            previousRect = new RectF(rect); // kept past this icon: copy (once a frame)
                        }
                        if (LensCalculator.isInsideRect(mTouchX, mTouchY, rect)) {
                            mInsideRect = true;
                            selectIndex = currentIndex;
                            mRectToSelect = new RectF(rect);
                        } else if (mJoystickDriving && currentItem <= grid.getItemCount()) {
                            float distance = (float) LensCalculator.calculateDistance(mTouchX, rect.centerX(), mTouchY, rect.centerY());
                            if (distance < plainDistance) {
                                plainDistance = distance;
                                plainNearest = currentIndex;
                            }
                            distance = nickrout.lenslauncher.util.Lean.score(distance, leanCell,
                                    currentIndex < mHeadStart.length ? mHeadStart[currentIndex] : 0f);
                            if (distance < nearestDistance) {
                                nearestDistance = distance;
                                nearestIndex = currentIndex;
                                nearestRect = mNearestRect;
                                nearestRect.set(rect);
                            }
                        }
                    }

                    if (mDrawType == DrawType.APPS) waveApp(rect, xi, yi);
                    if (mDrawType == DrawType.APPS && groupOfIndex(currentIndex) != null) {
                        // inside a box: smaller, a touch lower, so the box has room for its name and an edge
                        float k = rect.width() * BOX_ICON_INSET;
                        mBoxIconRect.set(rect.left + k, rect.top + k * 1.3f, rect.right - k, rect.bottom - k * 0.7f);
                        drawAppIcon(canvas, mBoxIconRect, currentIndex);
                    } else if (mDrawType == DrawType.APPS) {
                        drawAppIcon(canvas, rect, currentIndex);
                        queueLetter(rect, currentIndex); // drawn after every icon, so no neighbour paints over it
                    } else if (mDrawType == DrawType.CIRCLES) {
                        drawCircle(canvas, rect);
                    }
                }
            }
        }

        drawQueuedLetters(canvas);
        drawIdle(canvas);

        boolean held = false; // kept from the frame before, not picked in this one
        if (mMoving && !mAnimationHiding && mSelectIndex >= 0 && selectIndex != mSelectIndex && previousRect != null
                && !(mTouchY < cancelLine())) { // never hold on to an app while the finger is in the cancel zone
            // hysteresis: stay on the current app until the finger is clearly past its edge (no flicker)
            RectF sticky = new RectF(previousRect);
            float pad = previousRect.width() * 0.18f;
            sticky.inset(-pad, -pad);
            if (sticky.contains(mTouchX, mTouchY)) {
                held = true;
                selectIndex = mSelectIndex;
                mRectToSelect = previousRect;
                mInsideRect = true;
            }
        }

        boolean cancel = mDrawType == DrawType.APPS && mMoving && !mGridArea.isEmpty() && mTouchY < cancelLine()
                && selectIndex < 0;
        if (cancel) {
            if (!mCancelArmed && mSettings.getBoolean(Settings.KEY_VIBRATE_APP_HOVER)) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); // entered the cancel zone
            }
            selectIndex = -1;
            nearestIndex = -1;
            mInsideRect = false;
            mRectToSelect = null;
        }
        if (!mAnimationHiding) {
            mCancelArmed = cancel;
        }

        if (selectIndex < 0 && nearestIndex >= 0) {
            mInsideRect = true;
            selectIndex = nearestIndex;
            mRectToSelect = new RectF(nearestRect);
        }
        if (!mAnimationHiding) {
            // a head start made the choice, not the hold above and not the crosshair being right on the icon
            if (!held) {
                mLeaned = mJoystickDriving && selectIndex >= 0 && plainNearest >= 0 && selectIndex != plainNearest
                        && selectIndex < mHeadStart.length && plainNearest < mHeadStart.length
                        && mHeadStart[selectIndex] > mHeadStart[plainNearest]
                        && !(mRectToSelect != null && mRectToSelect.contains(mTouchX, mTouchY));
            }
        }

        if (selectIndex >= 0) {
            if (selectIndex != mSelectIndex) {
                mMustVibrate = true;
            } else {
                mMustVibrate = false;
            }
        } else {
            mMustVibrate = false;
        }

        if (!mAnimationHiding) {
            mSelectIndex = selectIndex;
        }
        if (mDrawType == DrawType.APPS && !mPicturing) noteRest(mMoving && !mAnimationHiding ? mSelectIndex : -1);

        if (mDrawType == DrawType.APPS) {
            performHoverVibration();
        }

    }

    // App name, cancel pill, travelling dot and crosshair: drawn after the tray clip is lifted, so never cut by it
    private void drawOverlays(Canvas canvas) {
        drawAdjustRing(canvas);
        if (mRectToSelect != null && mDrawType == DrawType.APPS && mApps != null && mSelectIndex >= 0) {
            drawAppName(canvas, mRectToSelect);
        }
        if (mCancelArmed && mDrawType == DrawType.APPS) {
            drawCancelPill(canvas);
        }
        if (mTravellingDot && mJoystickDriving && mDrawType == DrawType.APPS && mTouchX >= 0 && mTouchY >= 0) {
            float a = mAnimationMultiplier; // fades in and out with the lens
            mPaintTravelDot.setAlpha((int) (255 * a));
            mPaintTravelRing.setAlpha((int) (110 * a));
            canvas.drawCircle(mTouchX, mTouchY, LensCalculator.convertDpToPixel(6f, getContext()), mPaintTravelDot);
            canvas.drawCircle(mTouchX, mTouchY, LensCalculator.convertDpToPixel(14f, getContext()), mPaintTravelRing);
        }
        if (mJoystickDriving && mDrawType == DrawType.APPS && mTouchX >= 0 && mTouchY >= 0) {
            drawCrosshair(canvas, mSettings.getInt(Settings.KEY_CROSSHAIR, Settings.DEFAULT_CROSSHAIR));
        }
    }

    // 0 open cross, 1 open cross with a dot, 2 full cross, 3 off. Fades in and out with the lens.
    private void drawCrosshair(Canvas canvas, int style) {
        if (style == 3) {
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        float arm = 15f * d;
        float gap = style == 2 ? 0f : 5.5f * d;
        float x = mTouchX, y = mTouchY;
        mPaintCross.setStyle(Paint.Style.STROKE);
        mPaintCross.setStrokeWidth(1.6f * d);
        mPaintCross.setStrokeCap(Paint.Cap.BUTT);
        mPaintCross.setAlpha((int) (CROSS_ALPHA * mAnimationMultiplier));
        if (style == 2) {
            canvas.drawLine(x - arm, y, x + arm, y, mPaintCross);
            canvas.drawLine(x, y - arm, x, y + arm, mPaintCross);
            return;
        }
        canvas.drawLine(x - arm, y, x - gap, y, mPaintCross);
        canvas.drawLine(x + gap, y, x + arm, y, mPaintCross);
        canvas.drawLine(x, y - arm, x, y - gap, mPaintCross);
        canvas.drawLine(x, y + gap, x, y + arm, mPaintCross);
        if (style == 1) {
            mPaintCross.setStyle(Paint.Style.FILL);
            canvas.drawCircle(x, y, 2.4f * d, mPaintCross);
        }
    }

    private final Rect mIconSrc = new Rect();

    // Focus hours: apps to draw faint right now (null = none), and one redraw when the hours start or end
    private java.util.Set<String> mFocusFaded = null;
    private long mFocusWakeAt = 0L;
    private static final int FOCUS_ALPHA = 51; // about 20%
    private final Runnable mFocusRedraw = new Runnable() {
        @Override
        public void run() {
            mFocusWakeAt = 0L;
            invalidate();
        }
    };

    private void scheduleFocusRedraw() {
        long wait = nickrout.lenslauncher.util.FocusHours.msToNextChange(mSettings);
        if (wait < 0) {
            if (mFocusWakeAt != 0L) {
                removeCallbacks(mFocusRedraw);
                mFocusWakeAt = 0L;
            }
            return;
        }
        long at = System.currentTimeMillis() + wait;
        if (Math.abs(at - mFocusWakeAt) > 2000L) { // only when the target moved, not every frame
            removeCallbacks(mFocusRedraw);
            postDelayed(mFocusRedraw, wait);
            mFocusWakeAt = at;
        }
    }

    private void drawAppIcon(Canvas canvas, RectF rect, int index) {
        if (index < mAppIcons.size()) {
            Bitmap appIcon = mAppIcons.get(index);
            mIconSrc.set(0, 0, appIcon.getWidth(), appIcon.getHeight());
            if (mFocusFaded != null && mFocusFaded.contains(mApps.get(index).getPackageName().toString())) {
                // focus hours: just a faint icon, no ring, name, dot or tag
                mPaintIcons.setAlpha(FOCUS_ALPHA);
                canvas.drawBitmap(appIcon, mIconSrc, rect, mPaintIcons);
                mPaintIcons.setAlpha(255);
                return;
            }
            boolean cool = mCooling.contains(mApps.get(index).getPackageName().toString())
                    || (mPicturing && index == mExCool && mSettings.getBoolean(Settings.KEY_COOL_DOWN));
            if (cool) mPaintIcons.setAlpha(COOL_ALPHA); // cool-down: opened again and again this hour, it steps back a little
            canvas.drawBitmap(appIcon, mIconSrc, rect, mPaintIcons);
            if (cool) mPaintIcons.setAlpha(255);
            if (index == mHighlightIndex) {
                float d = getResources().getDisplayMetrics().density;
                mPaintHighlight.setStyle(Paint.Style.STROKE);
                mPaintHighlight.setStrokeWidth(3f * d);
                mPaintHighlight.setColor(androidx.core.content.ContextCompat.getColor(getContext(), R.color.brandAccent));
                canvas.drawCircle(rect.centerX(), rect.centerY(),
                        Math.max(rect.width() / 2f + 5f * d, outerReach(rect, index) + 4f * d), mPaintHighlight);
            }
            if (mHaloStyle == 3) {
                drawFavouriteMark(canvas, rect, index); // dots on top: the gold glow must not tint them
                drawUsageHalo(canvas, rect, index);
            } else {
                drawUsageHalo(canvas, rect, index);
                drawFavouriteMark(canvas, rect, index);
            }
            drawSuggestionRing(canvas, rect, index);
            drawNotificationDot(canvas, rect, index);
            if (index == mIdleTarget && mIdleKind != IDLE_NONE) {
                mIdleRect.set(rect); // where the idle effect for this app is drawn, after the grid
            }

            /**
             * Check if the app was installed Settings.SHOW_NEW_APP_TAG_DURATION ago, and if it has been opened since.
             * If not, drawNewAppTag()
             */
            if (isNewApp(index)) {
                drawNewAppTag(canvas, rect, index);
            }
        }
    }

    // Feedback for the cancel zone: what letting go will do.
    private void drawCancelPill(Canvas canvas) {
        String text = getResources().getString(R.string.lens_release_to_cancel);
        float padX = LensCalculator.convertDpToPixel(16f, getContext());
        float h = LensCalculator.convertDpToPixel(36f, getContext());
        float w = mPaintCancelText.measureText(text) + 2 * padX;
        float cx = mGridArea.centerX();
        float cy = Math.max(mInsets.top + h, mGridArea.top - cancelReach() / 2f);
        RectF pill = new RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        mPaintCancelPill.setAlpha((int) (255 * mAnimationMultiplier));
        mPaintCancelText.setAlpha((int) (255 * mAnimationMultiplier));
        canvas.drawRoundRect(pill, h / 2f, h / 2f, mPaintCancelPill);
        canvas.drawText(text, cx, cy - (mPaintCancelText.descent() + mPaintCancelText.ascent()) / 2f, mPaintCancelText);
    }

    // Small terracotta dot on apps with notifications waiting (Settings > Notification dots)
    private void drawNotificationDot(Canvas canvas, RectF rect, int index) {
        if (!hasNotifDot(index)) {
            return;
        }
        String accent = mSettings.getString(Settings.KEY_HIGHLIGHT_COLOR);
        if (mPaintNotifDot == null || !accent.equals(mDotAccent)) {
            mDotAccent = accent;
            mPaintNotifDot = new Paint(Paint.ANTI_ALIAS_FLAG);
            mPaintNotifDot.setColor(Color.parseColor(accent));
            mPaintNotifRing = new Paint(Paint.ANTI_ALIAS_FLAG);
            mPaintNotifRing.setColor(Color.rgb(13, 13, 15));
        }
        float r = Math.max(LensCalculator.convertDpToPixel(3f, getContext()), rect.width() * 0.12f);
        float cx = rect.right - r * 0.6f;
        float cy = rect.top + r * 0.6f;
        mPaintNotifRing.setColor(dotOutline());
        canvas.drawCircle(cx, cy, r + LensCalculator.convertDpToPixel(1.5f, getContext()), mPaintNotifRing);
        canvas.drawCircle(cx, cy, r, mPaintNotifDot);
    }

    // the thin edge around the orange dots: the tray's own colour, so it reads as a cut-out on dark and on light
    private int dotOutline() {
        return mLightInk ? Color.rgb(236, 233, 226) : Color.rgb(13, 13, 15);
    }

    /** Installed in the last 12 hours and not opened yet (never Melancholy itself), with the dot switched on. */
    private boolean isNewApp(int index) {
        if (mPicturing && index == mExNew) return mSettings.getBoolean(Settings.KEY_SHOW_NEW_APP_TAG);
        return mSettings.getBoolean(Settings.KEY_SHOW_NEW_APP_TAG)
                && mApps.get(index).getInstallDate() >= (System.currentTimeMillis() - Settings.SHOW_NEW_APP_TAG_DURATION)
                && !getContext().getPackageName().equals(mApps.get(index).getPackageName().toString())
                && AppPersistent.getAppOpenCount(
                mApps.get(index).getPackageName().toString(), mApps.get(index).getName().toString()) == 0;
    }

    /** The radius the new-app dot sits on when the app wears a ring: the white ring (or dots), else the gold mark. */
    private float newDotRingRadius(RectF rect, int index) {
        float r = rect.width() / 2f;
        if (isSuggested(index)) return suggestRadius(rect.width());
        if (haloIntensity(index) > 0f) return mHaloStyle == 3 ? r * 1.22f : r * 1.30f;
        if (hasFavMark(index)) return rect.width() * 0.77f;
        return 0f;
    }

    // ---- Pictures for Settings (ui/HomePicture.kt): the grid drawn once with the magnifier open, or with every mark on a
    // few apps, without touching what is on screen. Example marks: these apps wear them only in that picture.
    private boolean mPicturing = false;
    private int mExRing = -1, mExFavRing = -1, mExDot = -1, mExNew = -1, mExGlow = -1, mExCool = -1, mExFav = -1;
    private float mWasX, mWasY, mWasOpen;
    private int mWasTouchAlpha, mWasTextAlpha, mWasTouchColor;

    public void startPicture() {
        mPicturing = true;
        mWasX = mTouchX;
        mWasY = mTouchY;
        mWasOpen = mAnimationMultiplier;
        mWasTouchColor = mPaintTouchSelection.getColor();
        mWasTouchAlpha = mPaintTouchSelection.getAlpha();
        mWasTextAlpha = mPaintText.getAlpha();
    }

    /** Open the magnifier on an app, by finger or by joystick (which adds the crosshair). */
    public void openForPicture(int app, boolean byJoystick) {
        RectF r = new RectF();
        if (!restRect(app, r)) return;
        mTouchX = r.centerX();
        mTouchY = r.centerY();
        if (byJoystick) { // between four apps, so the crosshair is on the background and not lost on an icon
            RectF beside = new RectF();
            float cell = cellWidth();
            int next = nearestApp(r.centerX() + cell, r.centerY() + cell);
            if (next >= 0 && next != app && restRect(next, beside)) {
                mTouchX = (r.centerX() + beside.centerX()) / 2f;
                mTouchY = (r.centerY() + beside.centerY()) / 2f;
            }
        }
        mAnimationMultiplier = 1f;
        mMoving = true;
        mJoystickDriving = byJoystick;
        mSelectIndex = app;
        mPaintTouchSelection.setColor(parsedColor(mSettings.getString(Settings.KEY_HIGHLIGHT_COLOR), 1));
        mPaintTouchSelection.setAlpha(255);
        mPaintText.setAlpha(255);
        notifyLensProgress(1f);
    }

    /** Put one of each mark that is switched on around this app. */
    public void examplesForPicture(int app) {
        RectF r = new RectF();
        if (!restRect(app, r)) return;
        float cx = r.centerX(), cy = r.centerY();
        float dx = mGridCellWidth > 0f ? mGridCellWidth : r.width() * 1.3f;
        mExFavRing = app;
        mExRing = nearestApp(cx - dx, cy);
        mExNew = nearestApp(cx + dx, cy);
        mExFav = nearestApp(cx - dx, cy - dx);
        mExDot = nearestApp(cx + dx, cy - dx);
        mExGlow = nearestApp(cx - dx, cy + dx);
        mExCool = nearestApp(cx + dx, cy + dx);
    }

    /** The settings (by name) behind the marks this app wears in the picture, the most special first. */
    public java.util.List<String> marksOn(int index) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (index < 0 || index >= mApps.size()) return out;
        if (hasNotifDot(index)) java.util.Collections.addAll(out, "setting_notification_dots", "setting_peek");
        if (isNewApp(index)) out.add("setting_show_new_app_tag");
        if (ringOn(index)) java.util.Collections.addAll(out, "setting_suggestions", "setting_suggestions_learned");
        if (hasFavMark(index)) out.add("setting_fav_mark");
        if (haloIntensity(index) > 0f) java.util.Collections.addAll(out, "setting_usage_rings", "setting_halo_style", "setting_halo_source");
        if (index == mExCool && mSettings.getBoolean(Settings.KEY_COOL_DOWN)) out.add("setting_cool_down");
        if (mLettersOn && index < mLetterStart.length && mLetterStart[index]) java.util.Collections.addAll(out, "setting_tray_letters", "setting_letter_style", "setting_letter_place", "setting_letter_color", "setting_letter_size");
        return out;
    }

    public void endPicture() {
        if (mAnimationMultiplier != mWasOpen) notifyLensProgress(mWasOpen);
        mPicturing = false;
        mExRing = mExFavRing = mExDot = mExNew = mExGlow = mExCool = mExFav = -1;
        mTouchX = mWasX;
        mTouchY = mWasY;
        mAnimationMultiplier = mWasOpen;
        mMoving = false;
        mJoystickDriving = false;
        mSelectIndex = -1;
        mRectToSelect = null;
        mInsideRect = false;
        mPaintTouchSelection.setColor(mWasTouchColor);
        mPaintTouchSelection.setAlpha(mWasTouchAlpha);
        mPaintText.setAlpha(mWasTextAlpha);
        invalidate();
    }

    /** True while a finger, the joystick, a box or adjusting has the grid: not the moment for a picture. */
    public boolean isBusy() {
        return mMoving || mJoystickDriving || mFingerDriving || mAdjusting || mOpenGroup != null;
    }

    /** The app whose icon rests nearest to this point, or -1. */
    public int nearestApp(float x, float y) {
        RectF r = new RectF();
        int best = -1;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < appCount(); i++) {
            if (!restRect(i, r)) continue;
            float d = (float) Math.hypot(r.centerX() - x, r.centerY() - y);
            if (d < least) {
                least = d;
                best = i;
            }
        }
        return best;
    }

    /** Where the last row rests (its icons together), for the picture of "Last row". */
    public boolean lastRowBounds(RectF out) {
        RectF r = new RectF();
        out.setEmpty();
        for (int i = 0; i < appCount() && restRect(i, r); i++) { // thumb reach and boxes: not always the last apps
            if (out.isEmpty() || r.top > out.top + r.height() / 2f) out.set(r);
            else if (Math.abs(r.top - out.top) < r.height() / 2f) out.union(r);
        }
        return !out.isEmpty();
    }

    /** The app with the most first-of-a-letter apps close around it, so a picture of the letters shows some. */
    public int mostLettersNear(float halfW, float halfH) {
        int best = -1, most = -1;
        RectF r = new RectF();
        int n = Math.min(appCount(), mLetterStart.length);
        float[] xs = new float[n], ys = new float[n];
        for (int i = 0; i < n; i++) {
            if (!restRect(i, r)) return -1;
            xs[i] = r.centerX();
            ys[i] = r.centerY();
        }
        for (int i = 0; i < n; i++) {
            int count = 0;
            for (int j = 0; j < n; j++) {
                if (mLetterStart[j] && Math.abs(xs[j] - xs[i]) < halfW && Math.abs(ys[j] - ys[i]) < halfH) count++;
            }
            if (count > most) {
                most = count;
                best = i;
            }
        }
        return best;
    }

    /** Width of one place in the grid (an icon and the gap beside it). */
    public float cellWidth() {
        RectF a = new RectF();
        if (mGridCellWidth <= 0f && restRect(0, a)) return a.width() * 1.3f;
        return mGridCellWidth;
    }

    private boolean hasNotifDot(int index) {
        return (mPicturing && index == mExDot && NotificationDots.INSTANCE.getEnabled())
                || NotificationDots.has(mApps.get(index).getPackageName().toString())
                // a newer version is out: the same small dot on Melancholy's own icon
                || (!mPicturing && getContext().getPackageName().equals(mApps.get(index).getPackageName().toString())
                        && nickrout.lenslauncher.util.Updates.available(getContext()) != null);
    }

    private float haloIntensity(int index) {
        if (isSuggested(index)) return 0f; // the green ring is in its place
        if (!mUsageRingsEnabled || index < 0 || index >= mIdentifiers.length) {
            return 0f;
        }
        if (mPicturing && (index == mExRing || index == mExFavRing)) {
            return index == mExRing ? 0.55f : 1f;
        }
        return mHaloFromSystem
                ? nickrout.lenslauncher.util.SystemUsage.intensity(mApps.get(index).getPackageName().toString())
                : UsageTracker.haloIntensity(mIdentifiers[index]);
    }

    private boolean hasFavMark(int index) {
        return mFavMark != Settings.FAV_MARK_OFF && index >= 0 && index < mFavourite.length
                && (mFavourite[index] || (mPicturing && (index == mExFavRing || index == mExFav)));
    }

    /**
     * How far from the icon's centre its rings reach (the gold mark, then the white ring or dots), or just the icon's
     * edge. Whatever sits under or around an icon (its name, the new-app dot, the search highlight) starts outside this.
     */
    private float outerReach(RectF rect, int index) {
        float w = rect.width(), r = w / 2f;
        if (hasFavMark(index)) {
            float stroke = Math.max(LensCalculator.convertDpToPixel(1.2f, getContext()), w * 0.035f);
            return w * 0.77f + stroke * (mFavMark == 3 ? 2.5f : 0.5f);
        }
        if (isSuggested(index)) return usageReach(w);
        if (haloIntensity(index) > 0f) {
            return mHaloStyle == 3 ? r * 1.22f + Math.max(LensCalculator.convertDpToPixel(1.0f, getContext()), r * 0.08f)
                    : r * 1.30f + LensCalculator.convertDpToPixel(1.2f, getContext());
        }
        return r;
    }

    // White ring around apps used a lot in the last 14 days; brighter = more opens.
    private void drawUsageHalo(Canvas canvas, RectF rect, int index) {
        float intensity = haloIntensity(index);
        if (intensity <= 0f) {
            return;
        }
        float alpha = 0.3f + 0.7f * intensity;
        float r = rect.width() / 2f;
        float cx = rect.centerX();
        float cy = rect.centerY();
        boolean gap = mHaloStyle == 0 || mHaloStyle == 1;
        boolean glow = mHaloStyle == 0 || mHaloStyle == 2;
        float radius = mHaloStyle == 3 ? r + r * 0.28f : r + r * 0.30f;
        if (mHaloStyle == 3) {
            radius = r * 1.22f; // dots: in the band the Gap look uses, clear of the icon's edge
        }
        if (gap) {
            float gapW = r * 0.22f;
            mPaintHaloGap.setStrokeWidth(gapW + 1f);
            canvas.drawCircle(cx, cy, r + gapW / 2f + 0.5f, mPaintHaloGap);
        }
        if (glow) {
            mRingGlow.draw(canvas, cx, cy, radius, mPaintHaloGlow.getStrokeWidth(), r * 0.16f, mPaintHaloGlow.getColor(), (int) (230f * alpha));
        }
        mPaintHalo.setAlpha((int) (255f * alpha));
        if (mHaloStyle == 3) {
            // dots: a ring of small white dots around the icon
            Paint.Style was = mPaintHalo.getStyle();
            mPaintHalo.setStyle(Paint.Style.FILL);
            // twenty-two small dots with clear gaps, big enough not to blend into the icon
            float dot = Math.max(LensCalculator.convertDpToPixel(1.0f, getContext()), r * 0.08f);
            // the orange notification dot sits on this ring: leave the dots under it out, with a little room
            boolean badge = hasNotifDot(index);
            float br = Math.max(LensCalculator.convertDpToPixel(3f, getContext()), rect.width() * 0.12f);
            float bx = rect.right - br * 0.6f, by = rect.top + br * 0.6f;
            float clear = br + LensCalculator.convertDpToPixel(1.5f, getContext()) + dot * 1.6f;
            boolean newOnRing = isNewApp(index) && !letterUnder(index);
            for (int i = 0; i < 22; i++) {
                double a = Math.PI * 2 * i / 22 - Math.PI / 2;
                float x = cx + (float) Math.cos(a) * radius, y = cy + (float) Math.sin(a) * radius;
                if (badge && Math.hypot(x - bx, y - by) < clear) {
                    continue;
                }
                if (i == 11 && newOnRing) {
                    continue; // the bottom dot: the orange new-app dot sits here
                }
                canvas.drawCircle(x, y, dot, mPaintHalo);
            }
            mPaintHalo.setStyle(was);
            return;
        }
        canvas.drawCircle(cx, cy, radius, mPaintHalo);
    }

    private void drawCircle(Canvas canvas, RectF rect) {
        canvas.drawCircle(rect.centerX(), rect.centerY(), rect.width() / 2.0f, mPaintCircles);
    }

    private void drawAppName(Canvas canvas, RectF rect) {
        if (mSettings.getBoolean(Settings.KEY_SHOW_NAME_APP_HOVER) && mMoving) {
            String name = String.valueOf(mApps.get(mSelectIndex).getLabel());
            float y = rect.top - getResources().getDimension(R.dimen.margin_lens_text);
            canvas.drawText(name, nameX(name, rect), y, mPaintText);
            if (mSuggestedWhy != null && ringOn(mSelectIndex)) { // and why it wears the ring
                float size = mPaintText.getTextSize();
                int ink = mPaintText.getColor(), alpha = mPaintText.getAlpha();
                mPaintText.setTextSize(size * 0.8f);
                mPaintText.setColor(suggestGreen());
                mPaintText.setAlpha(alpha);
                canvas.drawText(mSuggestedWhy, nameX(mSuggestedWhy, rect), y - size * 1.15f, mPaintText);
                mPaintText.setTextSize(size);
                mPaintText.setColor(ink);
                mPaintText.setAlpha(alpha);
            }
        }
    }

    // centred on the app, but never cut by the edge of the screen
    private float nameX(String text, RectF rect) {
        float half = mPaintText.measureText(text) / 2f + LensCalculator.convertDpToPixel(4f, getContext());
        return half * 2f >= getWidth() ? getWidth() / 2f : Math.max(half, Math.min(getWidth() - half, rect.centerX()));
    }

    private void drawNewAppTag(Canvas canvas, RectF rect, int index) {
        if (!mSettings.getBoolean(Settings.KEY_SHOW_NEW_APP_TAG)) {
            return;
        }
        if (letterUnder(index)) {
            // the letter sits where the dot would: the dot goes beside it, on its baseline, like a full stop
            // (docs/mockups/letter-dot.png, option 2)
            measureLetter(rect, index);
            float half = mLetterStyle == 3 ? mPaintLetter.getTextSize() * 0.85f : mPaintLetter.getTextSize() * 0.36f;
            float r = getResources().getDimension(R.dimen.radius_new_app_tag) * 0.8f;
            float lw = mLetterStyle == 3 ? half * 2f : mPaintLetter.measureText(String.valueOf(mAppLetter[index]));
            canvas.drawCircle(mLx + lw / 2f + mPaintLetter.getTextSize() * 0.14f + r, mLy + half - r, r, mPaintNewAppTag);
            return;
        }
        float rr = getResources().getDimension(R.dimen.radius_new_app_tag);
        float ring = newDotRingRadius(rect, index);
        if (ring > 0f) {
            // the app wears a ring: the dot sits on it at the bottom, outlined like the notification dot, so it never
            // reaches into the row below
            float y = rect.centerY() + ring;
            if (mPaintNotifRing == null) {
                mPaintNotifRing = new Paint(Paint.ANTI_ALIAS_FLAG);
                mPaintNotifRing.setColor(Color.rgb(13, 13, 15));
            }
            mPaintNotifRing.setColor(dotOutline());
            canvas.drawCircle(rect.centerX(), y, rr + LensCalculator.convertDpToPixel(1.5f, getContext()), mPaintNotifRing);
            canvas.drawCircle(rect.centerX(), y, rr, mPaintNewAppTag);
            return;
        }
        canvas.drawCircle(rect.centerX(), rect.bottom + getResources().getDimension(R.dimen.margin_new_app_tag), rr, mPaintNewAppTag);
    }

    private void performHoverVibration() {
        if (mPicturing) return;
        if (mInsideRect) {
            if (mMustVibrate) {
                if (mSettings.getBoolean(Settings.KEY_VIBRATE_APP_HOVER) && !mAnimationHiding) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); // light: the target changed
                }
                mMustVibrate = false;
            }
        } else {
            mMustVibrate = true;
        }
    }

    private void performLaunchVibration() {
        if (mInsideRect) {
            if (mSettings.getBoolean(Settings.KEY_VIBRATE_APP_LAUNCH)) {
                performHapticFeedback(android.os.Build.VERSION.SDK_INT >= 30
                        ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.VIRTUAL_KEY); // firm: it opens
            }
        }
    }

    // ---- thumb test: instead of opening an app, report what was picked and where the finger was
    public interface PickListener {
        void onPick(int index, float touchX, float touchY, boolean joystick);
    }

    private PickListener mPickListener;
    private int mHighlightIndex = -1;
    private final Paint mPaintHighlight = new Paint(Paint.ANTI_ALIAS_FLAG);

    public void setPickListener(PickListener listener) {
        mPickListener = listener;
    }

    /** The app to ring in the accent colour (the thumb test's target), or -1. */
    public void setHighlightIndex(int index) {
        mHighlightIndex = index;
        invalidate();
    }

    /** Where an app sits on the grid at rest, without the magnifier. */
    public boolean getRestRect(int index, RectF out) {
        return restRect(index, out);
    }

    public RectF getGridArea() {
        return new RectF(mGridArea);
    }

    private void launchApp() {
        if (mPickListener != null) {
            mPickListener.onPick(mSelectIndex, mTouchX, mTouchY, mJoystickDriving);
            return;
        }
        // only when its name was there to read, so you knew what would open
        if (mSuggestInside != null && ringOn(mSelectIndex) && mMoving && mSettings.getBoolean(Settings.KEY_SHOW_NAME_APP_HOVER)) {
            mSuggestInside.run();
            return;
        }
        if (mPackageManager != null && mApps != null && mSelectIndex >= 0 && mSelectIndex < mApps.size()) {
            AppUtil.launchComponent(
                    getContext(),
                    (String) mApps.get(mSelectIndex).getPackageName(),
                    (String) mApps.get(mSelectIndex).getName(),
                    this,
                    mRectToSelect == null ? null :
                            new Rect((int) mRectToSelect.left, (int) mRectToSelect.top,
                                    (int) mRectToSelect.right, (int) mRectToSelect.bottom));
        }
    }

    private class LensAnimation extends Animation {

        private boolean mShow;
        private final float mFrom = mAnimationMultiplier; // closing starts from where it is, also when it was still opening

        public LensAnimation(boolean show) {
            mShow = show;
            setInterpolator(show ? SPRING : new android.view.animation.AccelerateInterpolator(1.2f));
            setDuration(mReducedMotion
                    ? Math.min(80, mSettings.getLong(Settings.KEY_ANIMATION_TIME)) : mSettings.getLong(Settings.KEY_ANIMATION_TIME));
            setAnimationListener(new AnimationListener() {
                @Override
                public void onAnimationStart(Animation animation) {
                    if (!mShow) {
                        mAnimationHiding = true;
                        mPaintText.clearShadowLayer();
                    } else {
                        mAnimationHiding = false;
                    }
                }

                @Override
                public void onAnimationEnd(Animation animation) {
                    if (!mShow) {
                        if (!mSuppressLaunch && !mLaunched) {
                            launchApp();
                        }
                        mLaunched = false;
                        mTouchX = -Float.MAX_VALUE;
                        mTouchY = -Float.MAX_VALUE;
                        mAnimationHiding = false;
                        mJoystickDriving = false;
                        mCancelArmed = false;
                    } else {
                        mPaintText.setShadowLayer(
                                getResources().getDimension(R.dimen.shadow_text),
                                getResources().getDimension(R.dimen.shadow_text),
                                getResources().getDimension(R.dimen.shadow_text),
                                mLightInk ? Color.argb(160, 255, 255, 255) : ContextCompat.getColor(getContext(), R.color.colorShadow));
                    }
                }

                @Override
                public void onAnimationRepeat(Animation animation) {
                }
            });
        }

        @Override
        protected void applyTransformation(float interpolatedTime, Transformation t) {
            super.applyTransformation(interpolatedTime, t);
            if (mShow) {
                mAnimationMultiplier = interpolatedTime;
                notifyLensProgress(interpolatedTime);
                mPaintTouchSelection.setColor(Color.parseColor(mSettings.getString(Settings.KEY_HIGHLIGHT_COLOR)));
                mPaintTouchSelection.setAlpha((int) (255.0f * interpolatedTime));
                mPaintText.setAlpha((int) (255.0f * interpolatedTime));
            } else {
                float left = mFrom * (1.0f - interpolatedTime);
                mAnimationMultiplier = left;
                notifyLensProgress(Math.min(1f, left));
                mPaintTouchSelection.setColor(Color.parseColor(mSettings.getString(Settings.KEY_HIGHLIGHT_COLOR)));
                mPaintTouchSelection.setAlpha((int) (255.0f * Math.min(1f, left)));
                mPaintText.setAlpha((int) (255.0f * Math.min(1f, left)));
            }
            postInvalidate();
        }
    }
}
