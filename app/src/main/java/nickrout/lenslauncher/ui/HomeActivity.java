package nickrout.lenslauncher.ui;

import android.annotation.TargetApi;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.DialogInterface;
import android.os.Bundle;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import android.provider.AlarmClock;
import android.widget.Toast;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Observable;
import java.util.Observer;

import butterknife.BindView;
import butterknife.ButterKnife;
import nickrout.lenslauncher.R;
import nickrout.lenslauncher.background.BackgroundChangedObservable;
import nickrout.lenslauncher.background.NightModeObservable;
import nickrout.lenslauncher.background.VisibilityChangedObservable;
import nickrout.lenslauncher.model.App;
import nickrout.lenslauncher.model.AppPersistent;
import nickrout.lenslauncher.AppsSingleton;
import nickrout.lenslauncher.background.LoadedObservable;
import nickrout.lenslauncher.LensLauncherApplication;
import nickrout.lenslauncher.util.Settings;
import nickrout.lenslauncher.background.PollexAccessibilityService;

/**
 * Created by nickrout on 2016/04/02.
 */
public class HomeActivity extends BaseActivity implements Observer {

    private final static String TAG = "HomeActivity";

    @BindView(R.id.lens_view_apps)
    LensView mLensView;

    @BindView(R.id.hand_flip_zone)
    View mHandFlipZone;

    @BindView(R.id.clock_home)
    View mClock;

    @BindView(R.id.pad_home)
    GesturePadView mPad;

    @BindView(R.id.pad_label)
    TextView mPadLabel;

    @BindView(R.id.clock_home_meta)
    android.widget.LinearLayout mClockMeta;

    @BindView(R.id.clock_divider)
    View mClockDivider;

    @BindView(R.id.focus_row)
    android.widget.LinearLayout mFocusRow;

    @BindView(R.id.clock_home_extra)
    TextView mClockExtra;

    @BindView(R.id.clock_home_focus)
    TextView mClockFocus;
    @BindView(R.id.clock_home_zone)
    android.widget.TextClock mClockZone;

    @BindView(R.id.joystick_home)
    JoystickView mJoystick;

    @BindView(R.id.progress_home)
    View mProgress;

    @BindView(R.id.scrim_top)
    View mScrimTop;

    @BindView(R.id.scrim_bottom)
    View mScrimBottom;

    @BindView(R.id.clock_letter)
    TextView mClockLetter;

    @BindView(R.id.clock_home_time)
    TextView mClockTime;

    @BindView(R.id.clock_home_date)
    TextView mClockDate;

    @BindView(R.id.clock_home_weather)
    TextView mClockWeather;

    @BindView(R.id.clock_home_weather_line)
    TextView mClockWeatherLine;

    private PackageManager mPackageManager;
    private ArrayList<App> mApps;
    private ArrayList<Bitmap> mAppIcons;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);
        ButterKnife.bind(this);
        sHome = new java.lang.ref.WeakReference<>(this);
        mPackageManager = getPackageManager();
        mLensView.setPackageManager(mPackageManager);
        setupClock();
        nickrout.lenslauncher.util.NotificationDots.addListener(mDotsChanged);
        listenForWallpaperChanges();
        listenForHeadphones();
        listenForCharger();
        // Back on the home screen does nothing (predictive back skips onBackPressed on Android 16)
        android.view.ViewGroup content = findViewById(android.R.id.content);
        mPanels = new HomePanels(this, content, content.getChildAt(0));
        mPanels.setOnChange(new kotlin.jvm.functions.Function1<Boolean, kotlin.Unit>() {
            @Override
            public kotlin.Unit invoke(Boolean covered) {
                if (covered) {
                    mIdleHandler.removeCallbacks(mIdleTick);
                    stopTouch();
                    mLensView.stopIdle();
                    mLensView.endSuggestion();
                } else {
                    startIdleClock();
                    if (mResumed) { // the ring went when the panel came
                        mSuggestHandler.removeCallbacks(mSuggestTick);
                        mSuggestHandler.post(mSuggestTick);
                    }
                }
                return kotlin.Unit.INSTANCE;
            }
        });
        mPanels.setOnOver(new kotlin.jvm.functions.Function1<Boolean, kotlin.Unit>() {
            @Override
            public kotlin.Unit invoke(Boolean over) {
                applyBarIcons();
                return kotlin.Unit.INSTANCE;
            }
        });
        mPanels.setOnChanged(new kotlin.jvm.functions.Function0<kotlin.Unit>() {
            @Override
            public kotlin.Unit invoke() {
                mLensView.refreshFavourites();
                mLensView.reloadFree();
                applyClockSetting();
                applyFocus();
                nickrout.lenslauncher.util.Changes.look(HomeActivity.this);
                return kotlin.Unit.INSTANCE;
            }
        });
        if (savedInstanceState != null) {
            mPanels.restorePendingWidget(savedInstanceState.getInt(STATE_PENDING_WIDGET, -1));
            mPanels.restore(savedInstanceState);
        }
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackProgressed(androidx.activity.BackEventCompat e) {
                if (mPanels.isOpen()) mPanels.backProgress(e.getProgress());
            }

            @Override
            public void handleOnBackCancelled() {
                if (mPanels.isOpen()) mPanels.backCancelled();
            }

            @Override
            public void handleOnBackPressed() {
                if (mPanels.isOpen()) {
                    mPanels.close();
                    return;
                }
                if (mLensView.closeFolder()) {
                    return; // Back closes an open box
                }
                if (mLensView.isAdjusting()) {
                    exitAdjust(false); // Back while adjusting = Done
                    return;
                }
                if (mPreviewBar != null && !mApplyingWallpaper) {
                    cancelWallpaperPreview(); // Back leaves the preview, nothing set
                }
            }
        });
        mLensView.setOnArrange(new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(HomeActivity.this, ArrangeActivity.class)); // the Edit button in an open box
            }
        });
        mLensView.setAdjustListener(new LensView.AdjustListener() {
            @Override
            public void onHoldEmpty() {
                if (mLensView.isFreeMode()) {
                    // free mode: holding an empty spot opens arranging, which is what you want to change there
                    startActivity(new Intent(HomeActivity.this, ArrangeActivity.class));
                    return;
                }
                enterAdjust();
            }

            @Override
            public void onAdjustLabel(String label) {
                if (mAdjustLabel != null) {
                    mAdjustLabel.setText(label);
                }
            }
        });
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_ADJUST, false)) {
            getIntent().removeExtra(EXTRA_ADJUST);
            mLensView.post(new Runnable() {
                @Override
                public void run() {
                    enterAdjust();
                }
            });
        }

        if (savedInstanceState != null && savedInstanceState.getParcelable(EXTRA_WALLPAPER_PREVIEW) != null) {
            mPhotoPlaceWas = savedInstanceState.getFloatArray(STATE_PHOTO_PLACE);
            startWallpaperPreview((android.net.Uri) savedInstanceState.getParcelable(EXTRA_WALLPAPER_PREVIEW));
        }

        mLensView.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        assignApps(AppsSingleton.getInstance().getApps(), AppsSingleton.getInstance().getAppIcons());
        LoadedObservable.getInstance().addObserver(this);
        VisibilityChangedObservable.getInstance().addObserver(this);
        BackgroundChangedObservable.getInstance().addObserver(this);
        NightModeObservable.getInstance().addObserver(this);
    }

    private void setupClock() {
        mClock.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, android.view.MotionEvent event) {
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
                } else if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP
                        || event.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                }
                return false; // keep the normal click
            }
        });
        mClock.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Intent alarms = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
                alarms.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(alarms);
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(HomeActivity.this, R.string.error_app_not_found, Toast.LENGTH_SHORT).show();
                }
            }
        });
        // the date opens the calendar; long-press anywhere on the clock opens Pollex settings
        mClockDate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                Intent calendar = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR);
                calendar.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(calendar);
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(HomeActivity.this, R.string.error_app_not_found, Toast.LENGTH_SHORT).show();
                }
            }
        });
        View.OnLongClickListener openSettings = new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View view) {
                view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                startActivity(new Intent(HomeActivity.this, SettingsActivity.class)); // opens where you left it
                overridePendingTransition(R.anim.fade_in, R.anim.home_recede);
                return true;
            }
        };
        mClock.setOnLongClickListener(openSettings);
        mClockDate.setOnLongClickListener(openSettings);
        // each line under the time opens where its information comes from
        View.OnClickListener openWeather = new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                openWeatherApp();
            }
        };
        mClockWeather.setOnClickListener(openWeather);
        mClockWeatherLine.setOnClickListener(openWeather);
        mClockExtra.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                openExtraSource();
            }
        });
        for (View v : new View[]{mClockWeather, mClockWeatherLine, mClockExtra}) {
            v.setOnLongClickListener(openSettings);
        }
        setupHandFlip();
        // The grid starts just under the clock; recomputed whenever the clock is laid out.
        mClock.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                updateGridTop();
            }
        });
        mLensView.setLensListener(new LensView.LensListener() {
            @Override
            public void onLensProgress(float progress) {
                mClock.setAlpha(1f - progress);
                mLensProgress = progress;
                if (progress <= 0f) {
                    mClockLetter.setText(""); // lens closed: next time starts clean
                }
                mClockLetter.setAlpha(mClockLetter.length() > 0 && !peeking() ? progress : 0f);
                if (progress <= 0f) showPeek(-1);
                // the joystick stays visible while the thumb is on it; it fades for finger zooming
                mJoystick.setAlpha(mJoystick.isActive() ? 1f : 1f - progress);
                mPad.setAlpha(1f - progress);
                mClockDivider.setAlpha(1f - progress); // home styles: editorial line and focus row fade too
                mFocusRow.setAlpha(1f - progress);
            }

            @Override
            public void onRest(int index) {
                showPeek(index);
            }

            @Override
            public void onLensLetter(String letter) {
                if (letter == null) {
                    return; // keep the last letter while it fades out with the lens
                }
                if (mClockLetter.length() == 0) {
                    matchClockLetterToClock();
                }
                // a group name (free mode) is longer than a letter: shrink it so it fits where the time was
                float full = mClockTime.getTextSize();
                mClockLetter.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                        letter.length() <= 2 ? full : full * Math.max(0.35f, 2.6f / letter.length()));
                mClockLetter.setText(letter);
                if (!peeking()) mClockLetter.setAlpha(mLensProgress); // the lens may already be fully open when the first letter arrives
            }
        });
        mJoystick.setLensView(mLensView);
        mJoystick.setQuick(mQuick);
        setupPad();
        mJoystick.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                updateGridBottom();
            }
        });
        applyClockSetting();
    }

    // ---- Read a message without opening it: the magnifier rests on an app with a dot, and its newest message takes the
    // clock's place until it moves on (util/NotificationDots.kt)
    private android.widget.LinearLayout mPeek;
    private TextView mPeekApp, mPeekTitle, mPeekText;

    private boolean peeking() {
        return mPeek != null && mPeek.getVisibility() == View.VISIBLE && mPeek.getTag() == null;
    }

    private void showPeek(int index) {
        nickrout.lenslauncher.util.NotificationDots.Note note = null;
        String pkg = index >= 0 && mApps != null && index < mApps.size() ? mApps.get(index).getPackageName().toString() : null;
        // an app in focus hours or over its limit stays quiet here too
        if (pkg != null && mSettings.getBoolean(Settings.KEY_PEEK) && !nickrout.lenslauncher.util.FocusHours.blocks(this, pkg)) {
            note = nickrout.lenslauncher.util.NotificationDots.note(pkg);
        }
        if (note == null) {
            if (!peeking()) return;
            mPeek.setTag("going");
            mPeek.animate().cancel();
            mPeek.animate().alpha(0f).setDuration(110).withEndAction(new Runnable() {
                @Override
                public void run() {
                    mPeek.setVisibility(View.GONE);
                    mPeek.setTag(null);
                    mPeekTitle.setText(""); // nothing of it stays behind
                    mPeekText.setText("");
                }
            }).start();
            if (mClockLetter.length() > 0) mClockLetter.setAlpha(mLensProgress);
            return;
        }
        if (mPeek == null) makePeek();
        mPeek.animate().cancel();
        mPeek.setTag(null);
        String app = mApps.get(index).getLabel().toString();
        mPeekApp.setText(note.count > 1 ? getString(R.string.peek_more, app, note.count) : app);
        mPeekTitle.setText(note.title);
        mPeekTitle.setVisibility(note.title.isEmpty() ? View.GONE : View.VISIBLE);
        mPeekText.setText(note.text);
        mPeekText.setVisibility(note.text.isEmpty() ? View.GONE : View.VISIBLE);
        android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) mPeek.getLayoutParams();
        androidx.core.view.WindowInsetsCompat insets = androidx.core.view.ViewCompat.getRootWindowInsets(getWindow().getDecorView());
        lp.topMargin = (insets == null ? 0 : insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                | androidx.core.view.WindowInsetsCompat.Type.displayCutout()).top) + (int) (10 * getResources().getDisplayMetrics().density);
        mPeek.setLayoutParams(lp);
        if (mPeek.getVisibility() != View.VISIBLE) {
            mPeek.setVisibility(View.VISIBLE);
            mPeek.setAlpha(0f);
            mPeek.setScaleX(0.94f);
            mPeek.setScaleY(0.94f);
        }
        mPeek.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(nickrout.lenslauncher.util.Motion.reduced(this) ? 0 : 170)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).withEndAction(null).start();
        mClockLetter.setAlpha(0f);
    }

    private void makePeek() {
        float d = getResources().getDisplayMetrics().density;
        mPeek = new android.widget.LinearLayout(this);
        mPeek.setOrientation(android.widget.LinearLayout.VERTICAL);
        mPeek.setPadding((int) (18 * d), (int) (13 * d), (int) (18 * d), (int) (15 * d));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(22 * d);
        bg.setColor(androidx.core.content.ContextCompat.getColor(this, R.color.settingsCard));
        bg.setStroke(Math.max(1, (int) d), (androidx.core.content.ContextCompat.getColor(this, R.color.panelMute) & 0x00FFFFFF) | 0x40000000);
        mPeek.setBackground(bg);
        mPeek.setElevation(8 * d);
        mPeekApp = peekLine(12f, R.color.panelMute, 1);
        mPeekTitle = peekLine(16f, R.color.panelInk, 1);
        mPeekTitle.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        mPeekText = peekLine(14.5f, R.color.panelInk, 3);
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.TOP);
        lp.setMargins((int) (18 * d), 0, (int) (18 * d), 0);
        mPeek.setVisibility(View.GONE);
        ((android.view.ViewGroup) mLensView.getParent()).addView(mPeek, lp);
    }

    private TextView peekLine(float size, int ink, int lines) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setTextColor(androidx.core.content.ContextCompat.getColor(this, ink));
        t.setMaxLines(lines);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setLineSpacing(0f, 1.1f);
        mPeek.addView(t);
        return t;
    }

    // ---- the app list and the widgets, part of home (HomePanels)
    private HomePanels mPanels;
    private static final String STATE_PENDING_WIDGET = "pending_widget";
    private final Runnable mWarmUp = new Runnable() {
        @Override
        public void run() {
            if (mResumed && !mPanels.isOpen() && !mLensView.isBusy() && mApps != null) mPanels.warmUp();
        }
    };

    @Override
    protected void onStart() {
        super.onStart();
        mPanels.started();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        mPanels.widgetsResult(request, result, data);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        mPanels.permissionResult(request);
    }

    // ---- quick touches on the joystick: a flick to one of three apps, a tap for the last one (util/Flick.kt, util/LastApps.kt)
    private static final int FLICKS_TO_LEARN = 20; // the icons round the joystick show until then
    private final JoystickView.Quick mQuick = new JoystickView.Quick() {
        private final Runnable mHintsAway = new Runnable() {
            @Override
            public void run() {
                flickHints().show(false);
            }
        };

        @Override
        public nickrout.lenslauncher.util.Flick.Thumb thumb() {
            return nickrout.lenslauncher.util.Flick.thumb(mSettings);
        }

        @Override
        public boolean leftHanded() {
            return mSettings.getBoolean(Settings.KEY_LEFT_HANDED);
        }

        @Override
        public boolean ready() {
            return !mLensView.isAdjusting() && !mLensView.isFolderOpen() && !previewing() && !mPanels.isOpen();
        }

        @Override
        public void onDown() {
            nickrout.lenslauncher.util.Flick.Thumb thumb = thumb();
            if (thumb == null || !ready() || mSettings.getInt(Settings.KEY_FLICK_USES, 0) >= FLICKS_TO_LEARN) return;
            showFlickHints(thumb, 90L);
        }

        @Override
        public void onAiming() {
            mJoystick.removeCallbacks(mHintsAway);
            flickHints().show(false);
        }

        @Override
        public void onTouch(int what, float angle, long ms) {
            mJoystick.removeCallbacks(mHintsAway);
            if (what == nickrout.lenslauncher.util.Flick.UNCLEAR) {
                showFlickHints(thumb(), 0L); // which way was that? here is where they are
                mJoystick.postDelayed(mHintsAway, 900L);
                return;
            }
            flickHints().show(false);
            if (what == nickrout.lenslauncher.util.Flick.TAP) {
                if (mSettings.getBoolean(Settings.KEY_TAP_LAST)) openLastApp(ms);
            } else if (what >= 0) {
                String id = nickrout.lenslauncher.util.Flick.apps(mSettings).get(what);
                int uses = mSettings.getInt(Settings.KEY_FLICK_USES, 0);
                if (uses < FLICKS_TO_LEARN) mSettings.save(Settings.KEY_FLICK_USES, uses + 1);
                for (App a : AppsSingleton.getInstance().getApps()) {
                    if (id.equals(AppPersistent.generateIdentifier(a.getPackageName().toString(), a.getName().toString()))) {
                        openFromJoystick(a, nickrout.lenslauncher.util.Aim.How.FLICK, ms);
                        return;
                    }
                }
            }
        }
    };

    private FlickHints flickHints() {
        return findViewById(R.id.flick_hints);
    }

    private void showFlickHints(nickrout.lenslauncher.util.Flick.Thumb thumb, long after) {
        if (thumb == null) return;
        FlickHints hints = flickHints();
        java.util.List<Bitmap> icons = new java.util.ArrayList<>();
        ArrayList<App> apps = AppsSingleton.getInstance().getApps();
        ArrayList<Bitmap> all = AppsSingleton.getInstance().getAppIcons();
        for (String id : nickrout.lenslauncher.util.Flick.apps(mSettings)) {
            Bitmap icon = null;
            for (int i = 0; i < apps.size() && i < all.size(); i++) {
                if (id.equals(AppPersistent.generateIdentifier(apps.get(i).getPackageName().toString(), apps.get(i).getName().toString()))) icon = all.get(i);
            }
            icons.add(icon);
        }
        hints.setIcons(icons);
        hints.setCentres(thumb.getCentres());
        hints.setLeftHanded(mSettings.getBoolean(Settings.KEY_LEFT_HANDED));
        hints.setCx(mJoystick.getX() + mJoystick.getWidth() / 2f);
        hints.setCy(mJoystick.getY() + mJoystick.getHeight() / 2f);
        hints.show(true, after);
    }

    private void openLastApp(final long ms) {
        nickrout.lenslauncher.util.LastApps.INSTANCE.target(new kotlin.jvm.functions.Function1<nickrout.lenslauncher.util.LastApps.Was, kotlin.Unit>() {
            @Override
            public kotlin.Unit invoke(nickrout.lenslauncher.util.LastApps.Was was) {
                if (isFinishing() || !mResumed) return kotlin.Unit.INSTANCE;
                App a = was == null ? null : iconOf(was);
                if (a != null) openFromJoystick(a, nickrout.lenslauncher.util.Aim.How.TAP, ms);
                else Toast.makeText(HomeActivity.this, R.string.tap_last_none, Toast.LENGTH_SHORT).show();
                return kotlin.Unit.INSTANCE;
            }
        });
    }

    // two icons can share a package (Phone and Contacts on some phones): the one whose page it was, else the one opened last
    private App iconOf(nickrout.lenslauncher.util.LastApps.Was was) {
        java.util.List<App> same = new java.util.ArrayList<>();
        for (App a : AppsSingleton.getInstance().getApps()) {
            if (!was.getPkg().contentEquals(a.getPackageName())) continue;
            if (was.getScreen().contentEquals(a.getName())) return a;
            same.add(a);
        }
        if (same.size() > 1) {
            for (String id : nickrout.lenslauncher.util.UsageTracker.recentIdentifiers(30)) {
                for (App a : same) if (id.equals(AppPersistent.generateIdentifier(a.getPackageName().toString(), a.getName().toString()))) return a;
            }
        }
        return same.isEmpty() ? null : same.get(0);
    }

    private void openFromJoystick(App a, nickrout.lenslauncher.util.Aim.How how, long ms) {
        mJoystick.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
        String pkg = a.getPackageName().toString();
        if (!nickrout.lenslauncher.util.FocusHours.blocks(this, pkg)) {
            nickrout.lenslauncher.util.Aim.letGo(this, new nickrout.lenslauncher.util.Aim.Try(System.currentTimeMillis(), how, ms,
                    nickrout.lenslauncher.util.Aim.End.OPENED, false, 0f, 0f, false));
        }
        android.graphics.Rect r = new android.graphics.Rect(0, 0, mJoystick.getWidth(), mJoystick.getHeight());
        nickrout.lenslauncher.util.AppUtil.launchComponent(this, pkg, a.getName().toString(), mJoystick, r);
    }

    private void refreshLastApps() {
        ArrayList<App> apps = AppsSingleton.getInstance().getApps();
        if (apps == null || apps.isEmpty() || !mSettings.getBoolean(Settings.KEY_TAP_LAST) || !mSettings.getBoolean(Settings.KEY_JOYSTICK)) return;
        java.util.Set<String> all = new java.util.HashSet<>();
        for (App a : apps) all.add(a.getPackageName().toString());
        nickrout.lenslauncher.util.LastApps.refresh(this, all);
    }

    private float mLensProgress = 0f;

    // the letter takes the clock's place: same font, size, ink and shadow, centred on the time
    private void matchClockLetterToClock() {
        mClockLetter.setTypeface(mClockTime.getTypeface());
        mClockLetter.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, mClockTime.getTextSize());
        mClockLetter.setTextColor(mClockTime.getCurrentTextColor());
        mClockLetter.setShadowLayer(mClockTime.getShadowRadius(), mClockTime.getShadowDx(), mClockTime.getShadowDy(),
                mClockTime.getShadowColor());
        android.view.ViewGroup.LayoutParams lp = mClockLetter.getLayoutParams();
        if (lp.width != mClockTime.getWidth() || lp.height != mClockTime.getHeight()) {
            lp.width = mClockTime.getWidth();
            lp.height = mClockTime.getHeight();
            mClockLetter.setLayoutParams(lp);
        }
        mClockLetter.setX(mClock.getX() + mClockTime.getX());
        mClockLetter.setY(mClock.getY() + mClockTime.getY());
    }

    private void updateGridBottom() {
        int top = Integer.MAX_VALUE;
        if (mFocusRow.getVisibility() == View.VISIBLE && mFocusRow.getTop() > 0) top = Math.min(top, mFocusRow.getTop());
        if (mJoystick.getVisibility() == View.VISIBLE) top = Math.min(top, mJoystick.getTop());
        if (mPad.getVisibility() == View.VISIBLE) top = Math.min(top, mPad.getTop());
        if (top != Integer.MAX_VALUE && mLensView.getHeight() > 0 && top > 0) {
            mLensView.setGridBottomReserve(mLensView.getHeight() - top
                    + getResources().getDimension(R.dimen.home_joystick_grid_gap));
        } else {
            mLensView.setGridBottomReserve(0f);
        }
    }

    private void setupPad() {
        mFocusRow.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                updateGridBottom();
            }
        });
        mPad.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                updateGridBottom();
            }
        });
        mPad.setListener(new GesturePadView.Listener() {
            @Override
            public void onGestureProgress(GesturePadView.Action action, boolean armed) {
                showPadLabel(action, armed);
            }

            @Override
            public void onGesture(GesturePadView.Action action) {
                runPadAction(action);
            }

            @Override
            public void onAppListHold() {
                mPanels.open(HomePanels.Side.APPS, true);
            }

            @Override
            public void onPull(GesturePadView.Action action, float pulled) {
                mPanels.drag(sideOf(action), pulled);
            }

            @Override
            public void onPullEnd(GesturePadView.Action action, float pulled, float speed) {
                float d = getResources().getDisplayMetrics().density;
                if (HomePanels.opens(pulled / d, speed / d) && mSettings.getBoolean(Settings.KEY_PAD_HAPTICS)) {
                    mPad.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
                }
                mPanels.release(sideOf(action), pulled, speed);
                mSettings.save(KEY_PAD_USES, mSettings.getInt(KEY_PAD_USES, 0) + 1);
            }

            private HomePanels.Side sideOf(GesturePadView.Action action) {
                return action == GesturePadView.Action.APP_LIST ? HomePanels.Side.APPS : HomePanels.Side.WIDGETS;
            }
        });
    }

    private void showPadLabel(GesturePadView.Action action, boolean armed) {
        if (action == null) {
            mPadLabel.setVisibility(View.INVISIBLE);
            return;
        }
        int name;
        switch (action) {
            case APP_LIST: name = R.string.pad_app_list; break;
            case WIDGETS: name = R.string.pad_widgets; break;
            case NOTIFICATIONS: name = R.string.pad_notifications; break;
            default: name = R.string.pad_lock; break;
        }
        String hint = getString(armed
                ? (action == GesturePadView.Action.APP_LIST && mPad.getHoldPossible() ? R.string.pad_release_or_hold : R.string.pad_release)
                : R.string.pad_keep_going);
        mPadLabel.setText(getString(name) + "  \u00b7  " + hint);
        mPadLabel.setAlpha(armed ? 1f : 0.7f);
        if (mPadLabel.getVisibility() != View.VISIBLE) {
            mPadLabel.setScaleX(0.9f);
            mPadLabel.setScaleY(0.9f);
            mPadLabel.animate().scaleX(1f).scaleY(1f).setDuration(160)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        mPadLabel.setVisibility(View.VISIBLE);
        mPadLabel.post(new Runnable() {
            @Override
            public void run() {
                mPadLabel.setX(mPad.getX() + (mPad.getWidth() - mPadLabel.getWidth()) / 2f);
                mPadLabel.setY(mPad.getY() - mPadLabel.getHeight()
                        - getResources().getDimension(R.dimen.home_pad_label_gap));
            }
        });
    }

    private static final String KEY_PAD_USES = "pad_uses"; // how often the pad was used (for the first-use hint)

    private void runPadAction(GesturePadView.Action action) {
        mSettings.save(KEY_PAD_USES, mSettings.getInt(KEY_PAD_USES, 0) + 1);
        if (mSettings.getBoolean(Settings.KEY_PAD_HAPTICS)) {
            mPad.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
        }
        switch (action) {
            case APP_LIST:
                mPanels.open(HomePanels.Side.APPS, false);
                break;
            case WIDGETS:
                mPanels.open(HomePanels.Side.WIDGETS, false);
                break;
            case NOTIFICATIONS:
                if (!PollexAccessibilityService.openNotifications() && !expandNotificationsFallback()) {
                    askForAccessibility();
                }
                break;
            case LOCK:
                if (!PollexAccessibilityService.lockScreen()) {
                    askForAccessibility();
                }
                break;
        }
    }

    // Works on many phones without Accessibility (hidden API, EXPAND_STATUS_BAR permission).
    private boolean expandNotificationsFallback() {
        try {
            Object statusBar = getSystemService("statusbar");
            statusBar.getClass().getMethod("expandNotificationsPanel").invoke(statusBar);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void askForAccessibility() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.pad_needs_accessibility_title)
                .setMessage(R.string.pad_needs_accessibility_body)
                .setPositiveButton(R.string.pad_open_settings, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Intent intent = new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(intent);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // The weather opens a weather app on the phone if there is one (any launchable app with "weather" in its package
    // name), otherwise a weather search in the browser. Open-Meteo itself has no page for people, only data.
    private void openWeatherApp() {
        android.content.pm.PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(main, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.toLowerCase(java.util.Locale.ROOT).contains("weather")) {
                Intent launch = pm.getLaunchIntentForPackage(pkg);
                if (launch != null) {
                    startSafely(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                }
            }
        }
        startSafely(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/search?q=weather"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    // The line under the date: the event opens that event in the calendar, the alarm opens alarms, the battery opens
    // battery use. With no event (or no calendar access) it opens the calendar.
    private void openExtraSource() {
        int mode = mSettings.getInt(Settings.KEY_CLOCK_SUBTITLE, Settings.DEFAULT_CLOCK_SUBTITLE);
        if (mode == 1) {
            startSafely(new Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else if (mode == 2) {
            startSafely(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else if (mode == 4 && nickrout.lenslauncher.util.NextEvent.getShownId() > 0) {
            Intent event = new Intent(Intent.ACTION_VIEW, android.content.ContentUris.withAppendedId(
                    android.provider.CalendarContract.Events.CONTENT_URI, nickrout.lenslauncher.util.NextEvent.getShownId()))
                    .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, nickrout.lenslauncher.util.NextEvent.getShownBegin())
                    .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, nickrout.lenslauncher.util.NextEvent.getShownEnd())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            // open it in the same calendar app the date opens, so Android does not ask which app to use
            android.content.pm.ResolveInfo cal = getPackageManager().resolveActivity(
                    Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR), 0);
            if (cal != null && cal.activityInfo != null && !"android".equals(cal.activityInfo.packageName)) {
                Intent inCal = new Intent(event).setPackage(cal.activityInfo.packageName);
                if (inCal.resolveActivity(getPackageManager()) != null) {
                    event = inCal;
                }
            }
            startSafely(event);
        } else {
            mClockDate.performClick(); // the calendar
        }
    }

    private void startSafely(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.error_app_not_found, Toast.LENGTH_SHORT).show();
        }
    }

    // Double tap the empty space left of the clock: the bottom bar mirrors to the other hand, like a card turning
    // over. Double, not single, so a stray touch never moves the joystick.
    private boolean mFlipping = false;

    private void setupHandFlip() {
        final android.view.GestureDetector detector = new android.view.GestureDetector(this,
                new android.view.GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDown(android.view.MotionEvent e) {
                        return true;
                    }

                    @Override
                    public boolean onDoubleTap(android.view.MotionEvent e) {
                        flipHand();
                        return true;
                    }
                });
        mHandFlipZone.bringToFront(); // above the clock block, so the clock's wide rows never cover it
        mHandFlipZone.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, android.view.MotionEvent event) {
                return detector.onTouchEvent(event);
            }
        });
    }

    private void flipHand() {
        if (mFlipping || mLensView.isAdjusting()) {
            return;
        }
        mFlipping = true;
        mHandFlipZone.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
        final View[] bar = {mJoystick, mPad};
        final float centre = getWindow().getDecorView().getWidth() / 2f;
        for (View v : bar) {
            v.setPivotX(centre - v.getLeft()); // turn around the middle of the screen, so 1 to -1 is the mirror image
        }
        android.animation.ValueAnimator turn = android.animation.ValueAnimator.ofFloat(1f, -1f);
        turn.setDuration(nickrout.lenslauncher.util.Motion.reduced(this) ? 0 : 340);
        turn.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        turn.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(android.animation.ValueAnimator a) {
                float x = (float) a.getAnimatedValue();
                for (View v : bar) v.setScaleX(x);
            }
        });
        turn.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator a) {
                mSettings.save(Settings.KEY_LEFT_HANDED, !mSettings.getBoolean(Settings.KEY_LEFT_HANDED));
                applyBottomControls(); // the real layout is now where the mirror image was
                for (View v : bar) {
                    v.setScaleX(1f);
                    v.setPivotX(v.getWidth() / 2f);
                }
                mLensView.invalidate();
                mFlipping = false;
            }
        });
        turn.start();
    }

    // Left-hand mode swaps the joystick and the pad.
    private void applyBottomControls() {
        boolean leftHanded = mSettings.getBoolean(Settings.KEY_LEFT_HANDED);
        boolean joystickOn = mSettings.getBoolean(Settings.KEY_JOYSTICK);
        boolean padOn = mSettings.getBoolean(Settings.KEY_GESTURE_PAD);
        int edge = (int) getResources().getDimension(R.dimen.home_joystick_margin);
        int besideJoystick = joystickOn
                ? edge + (int) getResources().getDimension(R.dimen.home_joystick_size)
                    + (int) getResources().getDimension(R.dimen.home_pad_gap)
                : edge;

        android.widget.FrameLayout.LayoutParams jp = (android.widget.FrameLayout.LayoutParams) mJoystick.getLayoutParams();
        jp.gravity = android.view.Gravity.BOTTOM | (leftHanded ? android.view.Gravity.START : android.view.Gravity.END);
        jp.setMarginStart(leftHanded ? edge : 0);
        jp.setMarginEnd(leftHanded ? 0 : edge);
        mJoystick.setLayoutParams(jp);

        android.widget.FrameLayout.LayoutParams pp = (android.widget.FrameLayout.LayoutParams) mPad.getLayoutParams();
        pp.setMarginStart(leftHanded ? besideJoystick : edge);
        pp.setMarginEnd(leftHanded ? edge : besideJoystick);
        mPad.setLayoutParams(pp);
        mPad.setVisibility(padOn ? View.VISIBLE : View.GONE);
        mPad.setStyle(GesturePadView.Style.values()[Math.max(0, Math.min(GesturePadView.Style.values().length - 1,
                mSettings.getInt(Settings.KEY_PAD_STYLE, Settings.DEFAULT_PAD_STYLE)))]);
        mJoystick.setStyle(JoystickView.styleFromIndex(mSettings.getInt(Settings.KEY_JOYSTICK_STYLE, Settings.DEFAULT_JOYSTICK_STYLE)));
        int speed = mSettings.getInt(Settings.KEY_JOYSTICK_SPEED, Settings.DEFAULT_JOYSTICK_SPEED);
        mJoystick.setGain(speed == 0 ? 2f : speed == 2 ? 4f : 3f);
        mPad.setHapticsEnabled(mSettings.getBoolean(Settings.KEY_PAD_HAPTICS));

        // Split bottom bar [ ][ ] | [ ]: pad = two thirds, joystick = one third. Each part keeps its place and switches
        // on and off by itself (Settings > Bottom bar): an empty third stays empty, the middle line is its own switch.
        if (mSettings.getInt(Settings.KEY_BOTTOM_LAYOUT, Settings.DEFAULT_BOTTOM_LAYOUT) == 1) {
            int usable = getResources().getDisplayMetrics().widthPixels - 2 * edge;
            int third = usable / 3;
            jp.width = third;
            mJoystick.setLayoutParams(jp);
            pp.setMarginStart(leftHanded ? edge + third : edge);
            pp.setMarginEnd(leftHanded ? edge : edge + third);
            mPad.setLayoutParams(pp);
            mJoystick.setZone(true); // same look as Separate, in the middle of the third
            mJoystick.setDividerOnRight(leftHanded);
            mJoystick.setShowDivider(mSettings.getBoolean(Settings.KEY_SPLIT_LINE));
            mJoystick.setInert(!joystickOn);
            if (!joystickOn) {
                mJoystick.setStyle(JoystickView.Style.EMPTY); // switched off: only the middle line stays
            }
            mJoystick.setVisibility(View.VISIBLE); // holds the middle line even with the joystick off
        } else {
            jp.width = (int) getResources().getDimension(R.dimen.home_joystick_size);
            mJoystick.setLayoutParams(jp);
            mJoystick.setZone(false);
            mJoystick.setShowDivider(true);
            mJoystick.setInert(false);
            mJoystick.setVisibility(joystickOn ? View.VISIBLE : View.GONE);
        }
    }

    // Legible on any wallpaper: graphite ink on light wallpapers, off-white on dark ones, soft scrims top and bottom.
    private Boolean mLightWallpaper = null;
    // the wallpaper's lightness, asked from the system once and again only when its colours change (not every resume)
    private Boolean mWallpaperIsLight = null;
    private boolean mLightPageApplied = false; // part of the cache key: the scrims depend on the page too
    private Object mWallpaperListener; // WallpaperManager.OnColorsChangedListener on Android 8.1+

    // ---- Pictures for Settings (ui/HomePicture.kt): home draws itself with a look that is not chosen yet. It puts the
    // pretend values on, draws, and takes them off again before anything else can run, so nothing on screen or saved changes.
    private static java.lang.ref.WeakReference<HomeActivity> sHome = new java.lang.ref.WeakReference<>(null);
    private static int sHomeWidth = 0, sHomeHeight = 0; // as last seen on screen
    private static androidx.core.view.WindowInsetsCompat sHomeInsets;
    private boolean mPicturing = false;
    private String mEventLine; // the next event as last read, for pictures
    private int mPictureNote = 0; // what in the picture is made up (weather or an event you have not allowed yet)

    // home, when it is there and calm enough to be drawn
    private static HomeActivity homeForPicture() {
        HomeActivity home = sHome.get();
        if (home == null || home.isFinishing() || home.isDestroyed() || home.previewing() || home.mPicturing || home.mLensView.isBusy()
                || home.mApps == null || home.mApps.isEmpty()) {
            return null;
        }
        View root = home.pictureRoot();
        if (root.getWidth() <= 0 || root.getHeight() <= 0) {
            // made again behind Settings (light or dark was switched) and never shown yet: the size and edges it had before
            if (sHomeWidth <= 0) {
                return null;
            }
            if (sHomeInsets != null) {
                androidx.core.view.ViewCompat.dispatchApplyWindowInsets(root, sHomeInsets);
            }
            root.layout(0, 0, sHomeWidth, sHomeHeight);
            home.layOutForPicture();
        } else {
            sHomeWidth = root.getWidth();
            sHomeHeight = root.getHeight();
            androidx.core.view.WindowInsetsCompat insets = androidx.core.view.ViewCompat.getRootWindowInsets(root);
            if (insets != null) {
                sHomeInsets = insets;
            }
        }
        return home;
    }

    private View pictureRoot() {
        return findViewById(android.R.id.content);
    }

    /** How wide a picture of the whole phone is at this height, 0 when home is not there to be drawn. */
    static int pictureWidth(int height) {
        HomeActivity home = homeForPicture();
        return home == null ? 0 : Math.round(height * home.pictureRoot().getWidth() / (float) home.pictureRoot().getHeight());
    }

    /** The apps the close-up shows, by their place in the grid: their icons are loaded in the look being tried. */
    static java.util.Map<Integer, App> appsInCloseUp(HomePicture.Spot spot, int closeW, int closeH) {
        HomeActivity home = homeForPicture();
        if (home == null) return null;
        android.graphics.RectF part = home.closeUp(spot, home.centreApp(spot, closeW, closeH), closeW, closeH);
        android.graphics.RectF r = new android.graphics.RectF();
        java.util.Map<Integer, App> out = new java.util.HashMap<>();
        for (int i = 0; i < home.mApps.size(); i++) {
            if (home.mLensView.appBounds(i, r) && android.graphics.RectF.intersects(r, part)) out.put(i, home.mApps.get(i));
        }
        return out;
    }

    /** Home drawn with these values instead of the saved ones, or null when it cannot be drawn. Nothing is saved. */
    static HomePicture.Shot picture(java.util.Map<String, Object> tried, HomePicture.Spot spot, int phoneW, int closeW, int h,
                                    java.util.Map<Integer, Bitmap> icons) {
        HomeActivity home = homeForPicture();
        return home == null ? null : home.drawPicture(tried, spot, phoneW, closeW, h, icons);
    }

    private HomePicture.Shot drawPicture(java.util.Map<String, Object> tried, HomePicture.Spot spot, int phoneW, int closeW, int h,
                                         java.util.Map<Integer, Bitmap> icons) {
        CharSequence extraWas = mClockExtra.getText();
        java.util.Map<Integer, Bitmap> iconsWere = new java.util.HashMap<>();
        boolean sorted = tried.containsKey(Settings.KEY_SORT_TYPE);
        mPicturing = true;
        mPictureNote = 0;
        mLensView.animate().cancel(); // home just made again fades its apps in: not in a picture
        mLensView.setAlpha(1f);
        mLensView.setScaleX(1f);
        mLensView.setScaleY(1f);
        mLensView.startPicture();
        Settings.startTrying(tried);
        try {
            if (icons != null) {
                for (java.util.Map.Entry<Integer, Bitmap> e : icons.entrySet()) {
                    if (e.getKey() < mAppIcons.size()) iconsWere.put(e.getKey(), mAppIcons.set(e.getKey(), e.getValue()));
                }
            }
            if (sorted) sortForPicture();
            applyInk();
            applyClockSetting();
            for (TextView t : new TextView[]{mClockTime, mClockDate, mClockZone}) { // clocks stand still while home is away: bring them up to now
                ((android.widget.TextClock) t).setFormat12Hour(((android.widget.TextClock) t).getFormat12Hour());
            }
            layOutForPicture();
            int centre = centreApp(spot, closeW, h);
            if (spot == HomePicture.Spot.MARKS || spot == HomePicture.Spot.COLOUR) mLensView.examplesForPicture(centre);
            boolean lens = spot == HomePicture.Spot.LENS || spot == HomePicture.Spot.JOYSTICK_LENS || spot == HomePicture.Spot.COLOUR;
            android.graphics.RectF part = closeUp(spot, centre, closeW, h);
            if (lens) {
                mLensView.openForPicture(centre, spot == HomePicture.Spot.JOYSTICK_LENS);
                if (spot == HomePicture.Spot.JOYSTICK_LENS) mJoystick.setAlpha(1f); // it stays while the thumb is on it
            }
            View root = pictureRoot();
            Bitmap phone = icons != null || spot == HomePicture.Spot.ICONS ? null // only the apps in the close-up have the new icons
                    : drawPart(root, new android.graphics.RectF(0, 0, root.getWidth(), root.getHeight()), phoneW, h);
            int note = mPictureNote != 0 ? mPictureNote
                    : spot == HomePicture.Spot.MARKS || spot == HomePicture.Spot.COLOUR ? R.string.preview_note_marks
                    : spot == HomePicture.Spot.WHOLE && !lightPage() && !mSettings.getString(Settings.KEY_BACKGROUND).equals("Color")
                    ? R.string.preview_note_wallpaper : 0;
            return new HomePicture.Shot(phone, drawPart(root, part, closeW, h), note);
        } finally {
            Settings.stopTrying();
            mLensView.endPicture();
            for (java.util.Map.Entry<Integer, Bitmap> e : iconsWere.entrySet()) mAppIcons.set(e.getKey(), e.getValue());
            if (sorted) mLensView.setApps(mApps, mAppIcons);
            applyInk();
            applyClockSetting();
            mClockExtra.setText(extraWas);
            layOutForPicture();
            mPicturing = false;
        }
    }

    /**
     * What is at this place of a picture of home, as a share of its width and height: the settings behind it. [spot] = the
     * close-up it was tapped in, null for the whole phone, which is too small to hit one app on.
     */
    static HomePicture.Thing whatIsAt(float px, float py, HomePicture.Spot spot, int closeW, int h) {
        HomeActivity home = homeForPicture();
        return home == null ? null : home.thingAt(px, py, spot, closeW, h);
    }

    private HomePicture.Thing thing(int title, String... keys) {
        return new HomePicture.Thing(getString(title), java.util.Arrays.asList(keys));
    }

    private HomePicture.Thing thingAt(float px, float py, HomePicture.Spot spot, int closeW, int h) {
        View root = pictureRoot();
        int centre = -1;
        android.graphics.RectF part = new android.graphics.RectF(0, 0, root.getWidth(), root.getHeight());
        if (spot != null) {
            centre = centreApp(spot, closeW, h);
            part = closeUp(spot, centre, closeW, h);
        }
        if (spot == HomePicture.Spot.JOYSTICK_LENS) return thing(R.string.thing_crosshair, "setting_crosshair", "setting_magnet", "setting_magnet_strength", "setting_favour_used", "setting_joystick_speed");
        if (spot == HomePicture.Spot.LENS || spot == HomePicture.Spot.COLOUR) return thing(R.string.thing_lens, "setting_adjust_home", "setting_thumb_test", "setting_highlight_color", "setting_show_name_app_hover",
                "setting_show_touch_selection", "setting_fine_tune", "setting_vibrate_app_hover");
        float x = part.left + px * part.width(), y = part.top + py * part.height();
        float slop = 10 * getResources().getDisplayMetrics().density;
        if (mClock.getVisibility() == View.VISIBLE && y <= mClock.getBottom() + slop) return thing(R.string.thing_clock, "setting_show_clock", "setting_clock_subtitle", "setting_weather", "setting_second_zone", "setting_home_style");
        if (mFocusRow.getVisibility() == View.VISIBLE && y >= mFocusRow.getTop() - slop && y <= mFocusRow.getBottom() + slop) return thing(R.string.thing_focus_row, "setting_focus_row_apps", "setting_focus_row_pick",
                "setting_focus_row_count", "setting_focus_row_size", "setting_home_style");
        float bar = Math.min(mJoystick.getVisibility() == View.VISIBLE ? mJoystick.getTop() : root.getHeight(), mPad.getVisibility() == View.VISIBLE ? mPad.getTop() : root.getHeight());
        if (y >= bar) {
            boolean stick = mJoystick.getVisibility() == View.VISIBLE && x >= mJoystick.getLeft() - slop && x <= mJoystick.getRight() + slop;
            return stick ? thing(R.string.thing_joystick, "setting_joystick", "setting_joystick_style", "setting_flick", "setting_flick_apps", "setting_tap_last", "setting_joystick_speed", "setting_crosshair", "setting_left_handed")
                    : thing(R.string.thing_pad, "setting_gesture_pad", "setting_pad_style", "setting_pad_haptics", "setting_bottom_layout", "setting_split_line", "setting_left_handed");
        }
        if (spot == null) return thing(R.string.thing_grid, "setting_home_style", "setting_looks", "setting_sort_apps", "setting_tray_letters", "setting_usage_rings", "setting_fav_mark", "setting_icon_style", "setting_icon_pack",
                "setting_free_mode", "setting_adjust_home", "setting_background", "setting_try_wallpaper");
        int app = mLensView.nearestApp(x, y);
        android.graphics.RectF r = new android.graphics.RectF();
        if (app < 0 || !mLensView.appBounds(app, r)) return null;
        java.util.List<String> keys = new java.util.ArrayList<>();
        boolean on = Math.hypot(r.centerX() - x, r.centerY() - y) < mLensView.cellWidth() * 0.75f;
        if (on) {
            mLensView.startPicture();
            if (spot == HomePicture.Spot.MARKS) mLensView.examplesForPicture(centre);
            keys.addAll(mLensView.marksOn(app));
            mLensView.endPicture();
            keys.addAll(java.util.Arrays.asList("setting_icon_style", "setting_icon_pack", "setting_adjust_home"));
            return new HomePicture.Thing(getString(R.string.thing_app, mLensView.appLabel(app)), keys);
        }
        return thing(R.string.thing_between, "setting_home_style", "setting_tray_letters", "setting_letter_place", "setting_last_row", "setting_free_mode", "setting_background", "setting_try_wallpaper");
    }

    private void sortForPicture() {
        ArrayList<App> apps = new ArrayList<>(mApps);
        java.util.IdentityHashMap<App, Bitmap> of = new java.util.IdentityHashMap<>();
        for (int i = 0; i < mApps.size() && i < mAppIcons.size(); i++) of.put(mApps.get(i), mAppIcons.get(i));
        nickrout.lenslauncher.util.AppSorter.sort(apps, mSettings.getSortType());
        ArrayList<Bitmap> icons = new ArrayList<>();
        for (App a : apps) icons.add(of.get(a));
        mLensView.setApps(apps, icons);
    }

    // home is not on screen, so nothing lays it out for us; twice, because the grid's place follows the clock and the row
    private void layOutForPicture() {
        View root = pictureRoot();
        int w = root.getWidth(), h = root.getHeight(), l = root.getLeft(), t = root.getTop();
        for (int pass = 0; pass < 2; pass++) {
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            root.layout(l, t, l + w, t + h);
            updateGridBottom();
            updateGridTop();
        }
    }

    // the app in the middle of the close-up: where the letters are, or the middle of the grid
    private int centreApp(HomePicture.Spot spot, int closeW, int closeH) {
        if (spot == HomePicture.Spot.LETTERS) {
            float across = closeAcross(spot);
            int i = mLensView.mostLettersNear(across * 0.4f, across * 0.4f * closeH / closeW);
            if (i >= 0) return i;
        }
        View root = pictureRoot();
        float top = mClock.getVisibility() == View.VISIBLE ? mClock.getBottom() : 0;
        float bottom = mFocusRow.getVisibility() == View.VISIBLE ? mFocusRow.getTop()
                : mJoystick.getVisibility() == View.VISIBLE ? mJoystick.getTop() : root.getHeight();
        return mLensView.nearestApp(root.getWidth() / 2f, (top + bottom) / 2f);
    }

    // how much of home's width the close-up shows
    private float closeAcross(HomePicture.Spot spot) {
        float w = pictureRoot().getWidth();
        switch (spot) {
            case MARKS:
            case LETTERS:
            case ICONS:
                return Math.min(w, mLensView.cellWidth() * 4.6f);
            case LENS:
            case JOYSTICK_LENS:
            case COLOUR:
                return w * 0.72f;
            default:
                return w;
        }
    }

    private android.graphics.RectF closeUp(HomePicture.Spot spot, int centre, int closeW, int closeH) {
        View root = pictureRoot();
        int w = root.getWidth(), h = root.getHeight();
        float cx = w / 2f, cy = h / 2f, across = closeAcross(spot);
        android.graphics.RectF r = new android.graphics.RectF();
        switch (spot) {
            case WHOLE:
            case CLOCK:
                if (mClock.getVisibility() == View.VISIBLE) { // from just above the time down
                    cy = mClock.getTop() - 12 * getResources().getDisplayMetrics().density + across * closeH / closeW / 2f;
                } else {
                    cy = 0;
                }
                break;
            case BOTTOM:
                cy = h; // the bottom
                break;
            case FOCUS_ROW:
                cy = mFocusRow.getVisibility() == View.VISIBLE ? (mFocusRow.getTop() + mFocusRow.getBottom()) / 2f : h;
                break;
            case LAST_ROW:
                if (mLensView.lastRowBounds(r)) cy = r.centerY();
                break;
            default:
                if (mLensView.appBounds(centre, r)) {
                    cx = r.centerX();
                    cy = r.centerY();
                }
        }
        return HomePicture.window(cx, cy, across, closeW, closeH, w, h);
    }

    private Bitmap drawPart(View root, android.graphics.RectF part, int w, int h) {
        Bitmap out = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(out);
        canvas.drawColor(wallpaperTone()); // the wallpaper itself cannot be read by apps: its main colour stands in
        canvas.scale(w / part.width(), h / part.height());
        canvas.translate(-part.left, -part.top);
        root.draw(canvas);
        return out;
    }

    private int wallpaperTone() {
        int tone = android.graphics.Color.BLACK;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            try {
                android.app.WallpaperColors c = android.app.WallpaperManager.getInstance(this)
                        .getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM);
                if (c != null) tone = c.getPrimaryColor().toArgb();
            } catch (Exception ignored) {
                // no colours: black, as before
            }
        }
        return tone;
    }

    // Light mode on? In a picture of "Light or dark" the answer is the choice being tried, not the screen's own.
    private boolean lightPage() {
        if (mPicturing && Settings.isTried(Settings.KEY_NIGHT_MODE)) {
            switch (mSettings.getNightMode()) {
                case androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO:
                    return true;
                case androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES:
                    return false;
                default:
                    return (android.content.res.Resources.getSystem().getConfiguration().uiMode
                            & android.content.res.Configuration.UI_MODE_NIGHT_MASK) != android.content.res.Configuration.UI_MODE_NIGHT_YES;
            }
        }
        return getResources().getBoolean(R.bool.panelLightBars) && !previewing();
    }

    private int lightPageColor() {
        android.content.res.Configuration day = new android.content.res.Configuration(getResources().getConfiguration());
        day.uiMode = (day.uiMode & ~android.content.res.Configuration.UI_MODE_NIGHT_MASK) | android.content.res.Configuration.UI_MODE_NIGHT_NO;
        return androidx.core.content.ContextCompat.getColor(createConfigurationContext(day), R.color.panelBg);
    }

    private void applyInk() {
        // Light mode (Settings > Light or dark): the home page takes the panels' warm colour, so every screen matches
        boolean lightPage = lightPage();
        int page = lightPage ? lightPageColor() : 0;
        mLensView.setPageColor(page);
        // the whole window, not just the grid view, so no wallpaper shows at the top and bottom edges
        if (previewing()) {
            getWindow().getDecorView().setBackground(new PhotoDrawable(mPreviewWall, mPhotoPlace)); // the photo being tried
        } else {
            getWindow().getDecorView().setBackgroundColor(page);
        }
        if (mWallpaperIsLight == null && !lightPage && !previewing()) {
            mWallpaperIsLight = nickrout.lenslauncher.util.Ink.isLightWallpaper(this);
        }
        boolean light = lightPage || (previewing() ? mPreviewLight : Boolean.TRUE.equals(mWallpaperIsLight));
        if (mLightWallpaper != null && mLightWallpaper == light && mLightPageApplied == lightPage) {
            return;
        }
        mLightWallpaper = light;
        mLightPageApplied = lightPage;
        int ink = nickrout.lenslauncher.util.Ink.inkFor(light);
        int soft = (ink & 0x00FFFFFF) | 0xC8000000; // date and the line under it: a little quieter
        int shadow = light ? 0x55FFFFFF : 0x66000000;
        mClockTime.setTextColor(ink);
        mClockTime.setShadowLayer(8f, 0f, 0f, shadow);
        for (TextView t : new TextView[]{mClockDate, mClockExtra, mClockZone, mClockWeather, mClockWeatherLine}) {
            t.setTextColor(soft);
            t.setShadowLayer(6f, 0f, 0f, shadow);
        }
        mPad.setInk(ink);
        mJoystick.setInk(ink);
        mLensView.setLightWallpaper(light);
        int scrim = lightPage ? 0x00000000 : light ? 0x47FFFFFF : 0x47000000; // a solid page needs no scrims
        mScrimTop.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{scrim, 0x00000000}));
        mScrimBottom.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[]{scrim, 0x00000000}));
        applyBarIcons();
    }

    // dark icons on light, light on dark: under the bars is home's wallpaper, or a panel in the panels' own colour
    private void applyBarIcons() {
        boolean light = mPanels != null && mPanels.isOver() ? getResources().getBoolean(R.bool.panelLightBars) : Boolean.TRUE.equals(mLightWallpaper);
        androidx.core.view.WindowInsetsControllerCompat bars =
                androidx.core.view.WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.setAppearanceLightStatusBars(light);
        bars.setAppearanceLightNavigationBars(light);
    }

    private void listenForWallpaperChanges() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            android.app.WallpaperManager.OnColorsChangedListener l = new android.app.WallpaperManager.OnColorsChangedListener() {
                @Override
                public void onColorsChanged(android.app.WallpaperColors colors, int which) {
                    mLightWallpaper = null;
                    mWallpaperIsLight = null;
                    applyInk();
                }
            };
            android.app.WallpaperManager.getInstance(this).addOnColorsChangedListener(l, new android.os.Handler(android.os.Looper.getMainLooper()));
            mWallpaperListener = l;
        }
    }

    // the line under the date: next alarm, battery, or a second time zone (Settings > Home > Under the date)
    private final android.content.BroadcastReceiver mBatteryReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context context, Intent intent) {
            showBattery(intent);
        }
    };
    private boolean mBatteryRegistered = false;

    private void applyClockSubtitle() {
        int mode = mSettings.getInt(Settings.KEY_CLOCK_SUBTITLE, Settings.DEFAULT_CLOCK_SUBTITLE);
        mClockExtra.setVisibility(mode == 1 || mode == 2 || mode == 4 ? View.VISIBLE : View.GONE);
        mClockZone.setVisibility(mode == 3 ? View.VISIBLE : View.GONE);
        if (mBatteryRegistered && mode != 2 && !mPicturing) {
            unregisterReceiver(mBatteryReceiver);
            mBatteryRegistered = false;
        }
        if (mode == 1) {
            android.app.AlarmManager am = (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
            android.app.AlarmManager.AlarmClockInfo next = am == null ? null : am.getNextAlarmClock();
            if (next == null) {
                mClockExtra.setText(R.string.clock_no_alarm);
            } else {
                String when = android.text.format.DateFormat.format(
                        android.text.format.DateFormat.is24HourFormat(this) ? "EEE H:mm" : "EEE h:mm a",
                        next.getTriggerTime()).toString();
                mClockExtra.setText(getString(R.string.clock_next_alarm, when));
            }
        } else if (mode == 2) {
            if (mPicturing) {
                Intent now = registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)); // asks once, listens to nothing
                if (now != null) {
                    showBattery(now);
                }
            } else if (!mBatteryRegistered) {
                Intent sticky = registerReceiver(mBatteryReceiver,
                        new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                mBatteryRegistered = true;
                if (sticky != null) {
                    showBattery(sticky);
                }
            }
        } else if (mode == 4 && mPicturing) {
            // never the calendar itself here: it is slow, and this is the main thread
            if (mEventLine != null) {
                mClockExtra.setText(mEventLine);
            } else if (Settings.isTried(Settings.KEY_CLOCK_SUBTITLE)) {
                mClockExtra.setText(R.string.preview_example_event);
                mPictureNote = R.string.preview_note_event;
            }
        } else if (mode == 4) {
            // calendar read off the main thread; the line keeps its old text until the new one is ready
            final android.content.Context app = getApplicationContext();
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final String line = nickrout.lenslauncher.util.NextEvent.line(app);
                    mClockExtra.post(new Runnable() {
                        @Override
                        public void run() {
                            if (mSettings.getInt(Settings.KEY_CLOCK_SUBTITLE, Settings.DEFAULT_CLOCK_SUBTITLE) == 4) {
                                mEventLine = line;
                                mClockExtra.setText(line);
                            }
                        }
                    });
                }
            }, "next-event").start();
        } else if (mode == 3) {
            String[] ids = getResources().getStringArray(R.array.second_zone_ids);
            String[] names = getResources().getStringArray(R.array.second_zones);
            int i = Math.max(0, Math.min(ids.length - 1, mSettings.getInt(Settings.KEY_SECOND_ZONE, Settings.DEFAULT_SECOND_ZONE)));
            mClockZone.setTimeZone(ids[i]);
            String quoted = "'" + names[i].replace("'", "''") + "'  ";
            mClockZone.setFormat12Hour(quoted + "h:mm a");
            mClockZone.setFormat24Hour(quoted + "H:mm");
        }
    }

    // Weather (Settings > Home > Weather): the last answer at once, then a refresh in the background if it is old
    private void applyWeather() {
        final int mode = mSettings.getInt(Settings.KEY_WEATHER, Settings.DEFAULT_WEATHER);
        if (mode == 0 || (!Settings.isTried(Settings.KEY_WEATHER) && !nickrout.lenslauncher.util.Weather.hasLocation(this))) {
            mClockWeather.setVisibility(View.GONE);
            mClockWeatherLine.setVisibility(View.GONE);
            return;
        }
        showWeather(mode);
        if (mPicturing) {
            return; // the last answer is enough for a picture
        }
        final android.content.Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                if (nickrout.lenslauncher.util.Weather.refresh(app)) {
                    mClockWeather.post(new Runnable() {
                        @Override
                        public void run() {
                            showWeather(mSettings.getInt(Settings.KEY_WEATHER, Settings.DEFAULT_WEATHER));
                        }
                    });
                }
            }
        }, "weather").start();
    }

    private void showWeather(int mode) {
        nickrout.lenslauncher.util.Weather.Now now = nickrout.lenslauncher.util.Weather.cached(this);
        if (now == null && Settings.isTried(Settings.KEY_WEATHER)) {
            now = new nickrout.lenslauncher.util.Weather.Now(24, 1, 28, 19, null);
            mPictureNote = R.string.preview_note_weather;
        }
        boolean has = now != null && mode != 0;
        mClockWeather.setVisibility(has && mode == 1 ? View.VISIBLE : View.GONE);
        mClockWeatherLine.setVisibility(has && mode == 2 ? View.VISIBLE : View.GONE);
        if (!has) {
            return;
        }
        mClockWeather.setText("  ·  " + nickrout.lenslauncher.util.Weather.shortText(now));
        mClockWeatherLine.setText(nickrout.lenslauncher.util.Weather.longText(now));
    }

    private void showBattery(Intent intent) {
        int level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
        int status = intent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1);
        if (level < 0 || scale <= 0) {
            return;
        }
        int pct = Math.round(100f * level / scale);
        boolean charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING
                || status == android.os.BatteryManager.BATTERY_STATUS_FULL;
        mClockExtra.setText(getString(charging ? R.string.clock_battery_charging : R.string.clock_battery, pct));
    }

    // Home style: classic / tray / editorial / focus row (Settings > Home > Home style)
    private int mHomeStyle = -1;

    private void applyHomeStyle() {
        int style = mSettings.homeStyle();
        mLensView.setTray(style == 1);
        boolean editorial = style == 2;
        android.widget.LinearLayout clock = (android.widget.LinearLayout) mClock;
        clock.setOrientation(editorial ? android.widget.LinearLayout.HORIZONTAL : android.widget.LinearLayout.VERTICAL);
        clock.setGravity(editorial ? android.view.Gravity.CENTER_VERTICAL : android.view.Gravity.CENTER_HORIZONTAL);
        android.widget.FrameLayout.LayoutParams cp = (android.widget.FrameLayout.LayoutParams) mClock.getLayoutParams();
        cp.gravity = android.view.Gravity.TOP | (editorial ? android.view.Gravity.START : android.view.Gravity.CENTER_HORIZONTAL);
        mClock.setLayoutParams(cp);
        mClockTime.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(
                editorial ? R.dimen.home_clock_time_size_editorial : R.dimen.home_clock_time_size));
        mClockTime.setLetterSpacing(editorial ? -0.04f : -0.02f);
        mClockMeta.setGravity(editorial ? android.view.Gravity.START : android.view.Gravity.CENTER_HORIZONTAL);
        android.widget.LinearLayout.LayoutParams mp = (android.widget.LinearLayout.LayoutParams) mClockMeta.getLayoutParams();
        mp.setMarginStart(editorial ? (int) (18 * getResources().getDisplayMetrics().density) : 0);
        mClockMeta.setLayoutParams(mp);
        mClockDivider.setVisibility(editorial && mClock.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
        // editorial puts the details beside a big time, so there is less room: a short date ("Sun 6 Dec"), every line on
        // one line, and long lines (an event name) end in "..." instead of wrapping under the weather
        String dateFormat = editorial ? "EEE d MMM" : "EEEE, d MMMM";
        ((android.widget.TextClock) mClockDate).setFormat12Hour(dateFormat);
        ((android.widget.TextClock) mClockDate).setFormat24Hour(dateFormat);
        int room = editorial ? (int) (getResources().getDisplayMetrics().widthPixels * 0.52f) : Integer.MAX_VALUE;
        for (android.widget.TextView line : new android.widget.TextView[]{mClockDate, mClockWeather, mClockExtra, mClockWeatherLine}) {
            line.setSingleLine(true);
            line.setEllipsize(android.text.TextUtils.TruncateAt.END);
            line.setMaxWidth(room);
        }
        mFocusRow.setVisibility(style == 3 ? View.VISIBLE : View.GONE);
        if (style == 3) {
            // sits just above the bottom controls (set here so it is right even before the apps have loaded)
            android.widget.FrameLayout.LayoutParams fp = (android.widget.FrameLayout.LayoutParams) mFocusRow.getLayoutParams();
            fp.bottomMargin = (int) (getResources().getDimension(R.dimen.home_joystick_margin_bottom)
                    + getResources().getDimension(R.dimen.home_joystick_size) + 10 * getResources().getDisplayMetrics().density);
            mFocusRow.setLayoutParams(fp);
            fillFocusRow();
        }
        if (style != mHomeStyle) {
            mHomeStyle = style;
            mClock.requestLayout();
        }
    }

    // the focus row: favourites first, then the most recent apps, up to the count chosen in Settings (3 to 6)
    private void fillFocusRow() {
        stopTouch(); // its icons are about to be replaced
        mFocusRow.removeAllViews();
        if (mApps == null || mAppIcons == null) {
            return;
        }
        java.util.Set<String> here = new java.util.HashSet<>(); // an app that is gone or hidden must not keep the row empty
        for (App app : mApps) here.add(AppPersistent.generateIdentifier(app.getPackageName().toString(), app.getName().toString()));
        java.util.LinkedHashSet<String> wanted = new java.util.LinkedHashSet<>();
        if (mSettings.focusRowPicks()) wanted.addAll(mSettings.focusRowPicked()); // Settings > Focus row > Apps I pick
        wanted.retainAll(here);
        if (wanted.isEmpty()) {
            wanted.addAll(PinStore.pinned(this)); // or (also until something is picked) favourites first, then recent apps
            wanted.addAll(nickrout.lenslauncher.util.UsageTracker.recentIdentifiers(8));
            wanted.retainAll(here);
        }
        if (wanted.isEmpty()) {
            wanted.addAll(starters()); // a new phone: nothing opened, nothing marked yet
        }
        float d = getResources().getDisplayMetrics().density;
        int[] sizes = {36, 44, 52, 60}; // Settings > Home > Focus row icon size
        int size = sizes[Math.max(0, Math.min(3, mSettings.getInt(Settings.KEY_FOCUS_ROW_SIZE, Settings.DEFAULT_FOCUS_ROW_SIZE)))];
        int count = mSettings.focusRowSize();
        // fit the row to the screen: shrink the gap first, then the icons, so six large icons still fit a narrow phone
        float avail = getResources().getDisplayMetrics().widthPixels / d - 32;
        float gapF = Math.min(14f, (avail - count * size) / (count * 2f));
        if (gapF < 4f) {
            gapF = 4f;
            size = (int) Math.min(size, avail / count - 2 * gapF);
        }
        int gap = (int) gapF;
        android.view.ViewGroup.LayoutParams rowLp = mFocusRow.getLayoutParams();
        rowLp.height = (int) ((size + 12) * d);
        mFocusRow.setLayoutParams(rowLp);
        int added = 0;
        for (String id : wanted) {
            if (added == count || id.startsWith(getPackageName() + "-")) {
                continue;
            }
            for (int i = 0; i < mApps.size() && i < mAppIcons.size(); i++) {
                final App app = mApps.get(i);
                if (!id.equals(AppPersistent.generateIdentifier(app.getPackageName().toString(), app.getName().toString()))) {
                    continue;
                }
                android.widget.ImageView icon = new android.widget.ImageView(this);
                icon.setImageBitmap(mAppIcons.get(i));
                icon.setContentDescription(app.getLabel());
                android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams((int) (size * d), (int) (size * d));
                lp.setMargins((int) (gap * d), 0, (int) (gap * d), 0);
                icon.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(70).withEndAction(new Runnable() {
                            @Override
                            public void run() {
                                v.setScaleX(1f);
                                v.setScaleY(1f);
                            }
                        }).start();
                        android.graphics.Rect r = new android.graphics.Rect();
                        v.getGlobalVisibleRect(r);
                        nickrout.lenslauncher.util.AppUtil.launchComponent(HomeActivity.this, app.getPackageName().toString(),
                                app.getName().toString(), v, r);
                    }
                });
                mFocusRow.addView(icon, lp);
                added++;
                break;
            }
        }
    }

    // phone, messages, browser, camera: whichever apps this phone uses for them
    private java.util.List<String> starters() {
        java.util.List<String> out = new java.util.ArrayList<>();
        Intent[] asks = {new Intent(Intent.ACTION_DIAL), new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")),
                new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com")),
                new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)};
        for (Intent ask : asks) {
            android.content.pm.ResolveInfo r = getPackageManager().resolveActivity(ask, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
            if (r == null || r.activityInfo == null) continue;
            for (App a : mApps) {
                if (!r.activityInfo.packageName.contentEquals(a.getPackageName())) continue;
                out.add(AppPersistent.generateIdentifier(a.getPackageName().toString(), a.getName().toString()));
                break;
            }
        }
        return out;
    }

    private void applyClockSetting() {
        boolean show = mSettings.getBoolean(Settings.KEY_SHOW_CLOCK);
        mClock.setVisibility(show ? View.VISIBLE : View.GONE); // before applyHomeStyle: the divider follows it
        applyHomeStyle();
        mLensView.setFreeMode(mSettings.getBoolean(Settings.KEY_FREE_MODE));
        applyClockSubtitle();
        applyWeather();
        mJoystick.setVisibility(mSettings.getBoolean(Settings.KEY_JOYSTICK) ? View.VISIBLE : View.GONE);
        applyBottomControls();
        updateGridBottom();
        updateGridTop();
    }

    private void updateGridTop() {
        // the flip zone fills the empty space left of the time, from the top of the screen to the time's bottom. It is
        // measured against the time itself, not the whole clock block: a long line under the date makes that block
        // wide, and the zone used to end up underneath it, so a double tap opened alarms instead of flipping.
        android.view.ViewGroup.LayoutParams fz = mHandFlipZone.getLayoutParams();
        float dp = getResources().getDisplayMetrics().density;
        int minW = (int) (64 * dp);
        int w = minW * 2;
        int h = minW * 2;
        if (mClock.getVisibility() == View.VISIBLE) {
            w = Math.max((int) (40 * dp), mClock.getLeft() + mClockTime.getLeft());
            h = Math.max(minW, mClock.getTop() + mClockTime.getBottom());
        }
        if (fz.width != w || fz.height != h) {
            fz.width = w;
            fz.height = h;
            mHandFlipZone.setLayoutParams(fz);
        }
        if (mClock.getVisibility() == View.VISIBLE) {
            float gap = getResources().getDimension(R.dimen.home_clock_grid_gap);
            if (mClockDivider.getVisibility() == View.VISIBLE) {
                mClockDivider.setTranslationY(mClock.getBottom() + gap / 2f);
                mClockDivider.setBackgroundColor((mClockTime.getCurrentTextColor() & 0x00FFFFFF) | 0x2E000000);
                gap *= 1.6f;
            }
            mLensView.setGridTop(mClock.getBottom() + gap);
        } else {
            mLensView.setGridTop(0f);
        }
    }

    private final Runnable mDotsChanged = new Runnable() {
        @Override
        public void run() {
            mLensView.postInvalidate();
        }
    };

    private final Runnable mShowTour = new Runnable() {
        @Override
        public void run() {
            if (!isFinishing() && hasWindowFocus() && !WalkthroughActivity.isShowing()
                    && !mSettings.getBoolean(Settings.KEY_WALKTHROUGH_DONE)) {
                startActivity(new Intent(HomeActivity.this, WalkthroughActivity.class));
            }
        }
    };

    // ---- Idle moments (docs/mockups/letters-and-idle-animations.html): when home sits untouched, one small animation
    // now and then, picked from what is on screen, never two at once. A light along the line, a ripple from the joystick,
    // the clock breathing, and on the grid a glint round a ring, a sparkle on a favourite, a light round the tray, a ping
    // from a new app, a wave through the letters. Any touch stops them; none with Battery saver or animations off.
    private static final int IDLE_LINE = 100, IDLE_JOY = 101, IDLE_CLOCK = 102, IDLE_ROW_WAVE = 103,
            IDLE_ROW_BREATH = 104, IDLE_HEADER_LINE = 105, IDLE_DATE = 106;
    private android.animation.Animator mTouch; // the one running on home's own views (HomeTouches)
    private boolean mWasAway = false;

    private void stopTouch() {
        if (mTouch != null) mTouch.cancel();
        mTouch = null;
    }

    // the moments that belong to this layout, so each one has its own life: these come up about half the time
    private java.util.List<Integer> layoutMoments() {
        if (mSettings.getBoolean(Settings.KEY_FREE_MODE)) return java.util.Collections.singletonList(LensView.IDLE_BOXES);
        switch (mHomeStyle) {
            case 1: return java.util.Arrays.asList(LensView.IDLE_TRAY, LensView.IDLE_RIPPLE);
            case 2: return java.util.Arrays.asList(IDLE_HEADER_LINE, IDLE_DATE);
            case 3: return java.util.Arrays.asList(IDLE_ROW_WAVE, IDLE_ROW_BREATH);
            default: return java.util.Arrays.asList(LensView.IDLE_WAVE, LensView.IDLE_RIPPLE);
        }
    }

    // back from an app: the layout's own piece settles into place. Short, and never in the way of a touch
    private void playArrival() {
        if (nickrout.lenslauncher.util.Motion.reduced(this)) return;
        stopTouch();
        if (mHomeStyle == 3) {
            mTouch = HomeTouches.rowArrive(mFocusRow);
        } else if (mHomeStyle == 2) {
            mTouch = HomeTouches.lineArrive(mClockDivider);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        mWasAway = true;
        mPanels.stopped();
        stopTouch();
    }
    private final android.os.Handler mIdleHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private int mLastIdle = -1;
    private final java.util.Random mIdleRandom = new java.util.Random();
    private final Runnable mIdleTick = new Runnable() {
        @Override
        public void run() {
            if (mIdleMoments++ >= IDLE_MOMENTS) return; // nobody is looking: quiet until the next touch, it saves battery
            playIdleMoment();
            mIdleHandler.postDelayed(this, 20_000L + mIdleRandom.nextInt(20_000)); // the next one in 20 to 40 seconds
        }
    };

    // ---- Suggestions (util/Suggestions.kt): which app glows green right now
    private final android.os.Handler mSuggestHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable mSuggestTick = new Runnable() {
        @Override
        public void run() {
            refreshSuggestion();
            mSuggestHandler.postDelayed(this, 5 * 60_000L);
        }
    };

    // Your routine > Show me the glow: this app glows for a few seconds, whatever the time
    public static final String EXTRA_SHOW_GLOW = "show_glow";
    private long mGlowDemoUntil = 0L;
    private boolean mResumed = false;
    private final Runnable mNewVersion = new Runnable() { // the dot on Melancholy's own icon
        @Override
        public void run() {
            if (mLensView != null) mLensView.invalidate();
        }
    };

    private void showAskedGlow(Intent intent) {
        String pkg = intent == null ? null : intent.getStringExtra(EXTRA_SHOW_GLOW);
        if (pkg == null) return;
        intent.removeExtra(EXTRA_SHOW_GLOW);
        mGlowDemoUntil = android.os.SystemClock.uptimeMillis() + 10000L;
        mLensView.endSuggestion();
        mLensView.showSuggestion(pkg, getString(R.string.why_time), null);
        Toast.makeText(this, R.string.routine_show_note, Toast.LENGTH_LONG).show();
        mSuggestHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                refreshSuggestion(); // back to what it really suggests, if anything
            }
        }, 10050L);
    }

    private void refreshSuggestion() {
        if (mApps == null || mLensView == null || mPanels.isOpen() || android.os.SystemClock.uptimeMillis() < mGlowDemoUntil) return;
        java.util.Set<String> onHome = new java.util.HashSet<>();
        for (App a : mApps) onHome.add(a.getPackageName().toString());
        nickrout.lenslauncher.util.Suggestions.refresh(this, onHome, new kotlin.jvm.functions.Function1<String, kotlin.Unit>() {
            @Override
            public kotlin.Unit invoke(String pkg) {
                if (mLensView != null && android.os.SystemClock.uptimeMillis() >= mGlowDemoUntil) {
                    // only while home is what you are looking at: a ring nobody saw would be wasted
                    final nickrout.lenslauncher.util.Habits.Pick shown = nickrout.lenslauncher.util.Suggestions.showing();
                    if (pkg != null && shown != null && pkg.equals(shown.getPkg()) && mResumed && !previewing() && !mLensView.isBusy()) {
                        Runnable seen = new Runnable() {
                            @Override
                            public void run() {
                                nickrout.lenslauncher.util.Suggestions.shown(HomeActivity.this, shown);
                            }
                        };
                        nickrout.lenslauncher.util.Suggestions.drawn(shown);
                        final android.content.pm.ShortcutInfo chat = chatOf(pkg);
                        String why = nickrout.lenslauncher.util.Suggestions.currentWhy(HomeActivity.this);
                        mLensView.showSuggestion(pkg, chat == null ? why : getString(R.string.why_chat, chat.getShortLabel()), seen,
                                shown.getWhy() == nickrout.lenslauncher.util.Habits.Why.MISSED, chat == null ? null : new Runnable() {
                            @Override
                            public void run() {
                                openChat(pkg, chat);
                            }
                        });
                    }
                    mLensView.setCooling(mSettings.getBoolean(Settings.KEY_COOL_DOWN)
                            ? nickrout.lenslauncher.util.Suggestions.coolingPackages() : null);
                }
                return kotlin.Unit.INSTANCE;
            }
        });
    }

    // the one chat you usually open in it around now, when the app tells Android about its chats (many do not)
    private android.content.pm.ShortcutInfo chatOf(String pkg) {
        String id = nickrout.lenslauncher.util.Suggestions.currentChat();
        if (id == null || !mSettings.getBoolean(Settings.KEY_SHOW_NAME_APP_HOVER) || Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return null;
        android.content.pm.ShortcutInfo s = AppShortcuts.byId(this, pkg, id);
        return s == null || s.getShortLabel() == null ? null : s;
    }

    private void openChat(String pkg, android.content.pm.ShortcutInfo chat) {
        if (!AppShortcuts.start(this, chat)) return;
        for (App a : mApps) {
            if (pkg.equals(a.getPackageName().toString())) {
                nickrout.lenslauncher.util.UsageTracker.recordLaunch(this, AppPersistent.generateIdentifier(pkg, a.getName().toString()));
                break;
            }
        }
        nickrout.lenslauncher.util.Suggestions.recordLaunch(this, pkg);
    }

    // the charger, the same way: the app you usually open once it is in (an alarm clock at night, say)
    private final android.content.BroadcastReceiver mCharger = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context context, Intent intent) {
            nickrout.lenslauncher.util.Suggestions.noteCharger(HomeActivity.this);
            mSuggestHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    refreshSuggestion();
                }
            }, 1500);
        }
    };

    private void listenForCharger() {
        androidx.core.content.ContextCompat.registerReceiver(this, mCharger, new android.content.IntentFilter(Intent.ACTION_POWER_CONNECTED),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED); // only the system sends it
    }

    // headphones on: note it, so the app you usually open next can glow (Suggestions)
    private Object mAudioCallback;
    private boolean mAudioPrimed = false;

    private void listenForHeadphones() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return;
        android.media.AudioDeviceCallback cb = new android.media.AudioDeviceCallback() {
            @Override
            public void onAudioDevicesAdded(android.media.AudioDeviceInfo[] added) {
                if (!mAudioPrimed) { // the first call lists what was already connected: not a new plug
                    mAudioPrimed = true;
                    return;
                }
                for (android.media.AudioDeviceInfo d : added) {
                    if (!d.isSink()) continue;
                    int t = d.getType();
                    boolean phones = t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                            || t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET
                            || t == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                            || (Build.VERSION.SDK_INT >= 26 && t == android.media.AudioDeviceInfo.TYPE_USB_HEADSET)
                            || (Build.VERSION.SDK_INT >= 31 && t == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET);
                    if (phones) {
                        nickrout.lenslauncher.util.Suggestions.notePlug(HomeActivity.this);
                        if (t == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || (Build.VERSION.SDK_INT >= 31 && t == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET)) {
                            nickrout.lenslauncher.util.Suggestions.noteDevice(HomeActivity.this, String.valueOf(d.getProductName())); // wired ones only have the phone's own name
                        }
                        mSuggestHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                refreshSuggestion();
                            }
                        }, 1500);
                        return;
                    }
                }
            }
        };
        am.registerAudioDeviceCallback(cb, new android.os.Handler(android.os.Looper.getMainLooper()));
        mAudioCallback = cb;
    }

    private void noteInteraction() {
        mIdleHandler.removeCallbacks(mIdleTick);
        stopTouch();
        if (mLensView != null) mLensView.stopIdle();
        startIdleClock();
    }

    private static final int IDLE_MOMENTS = 6; // about three minutes of them
    private int mIdleMoments = 0;

    private void startIdleClock() {
        mIdleHandler.removeCallbacks(mIdleTick);
        mIdleMoments = 0;
        if (hasWindowFocus()) mIdleHandler.postDelayed(mIdleTick, 8_000L); // the first one after 8 seconds untouched
    }

    private boolean idleAllowed() {
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && (pm.isPowerSaveMode() || !pm.isInteractive())) return false;
        if (nickrout.lenslauncher.util.Motion.reduced(this)) return false;
        float scale = android.provider.Settings.Global.getFloat(getContentResolver(), android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        return scale > 0f && hasWindowFocus() && !mPanels.isOpen();
    }

    // for testing over a cable only, so each moment can be looked at without waiting for chance:
    // adb shell setprop log.tag.MelancholyMoment VERBOSE, then start home with --ei moment <kind>
    private int mAskedMoment = 0;

    private void playAskedMoment(android.content.Intent intent) {
        if (intent == null || !intent.hasExtra("moment") || !android.util.Log.isLoggable("MelancholyMoment", android.util.Log.VERBOSE)) return;
        mAskedMoment = intent.getIntExtra("moment", 0);
        mIdleHandler.removeCallbacks(mIdleTick);
        mIdleHandler.postDelayed(mIdleTick, 1_500L);
    }

    private void playIdleMoment() {
        if (!idleAllowed() || mLensView == null) return;
        if (mLensView.isAdjusting() || mLensView.isFolderOpen()) return; // something else has the screen
        java.util.List<Integer> kinds = new java.util.ArrayList<>();
        if (mPad != null && mPad.canHint()) kinds.add(IDLE_LINE);
        if (mJoystick != null && mJoystick.canRipple()) kinds.add(IDLE_JOY);
        if (mClockTime != null && mClockTime.isShown()) kinds.add(IDLE_CLOCK);
        int grid = mLensView.idleKinds();
        for (int k = 1; k < 31; k++) if ((grid & (1 << k)) != 0) kinds.add(k);
        if (mFocusRow.isShown() && mFocusRow.getChildCount() > 0) {
            kinds.add(IDLE_ROW_WAVE);
            kinds.add(IDLE_ROW_BREATH);
        }
        if (mClockDivider.isShown()) kinds.add(IDLE_HEADER_LINE);
        if (mClockDate.isShown()) kinds.add(IDLE_DATE);
        if (kinds.size() > 1) kinds.remove((Integer) mLastIdle); // never the same one twice in a row
        if (kinds.isEmpty()) return;
        if (mIdleRandom.nextBoolean()) {
            java.util.List<Integer> own = new java.util.ArrayList<>(kinds);
            own.retainAll(layoutMoments());
            if (!own.isEmpty()) kinds = own;
        }
        int kind = mAskedMoment > 0 ? mAskedMoment : kinds.get(mIdleRandom.nextInt(kinds.size()));
        mAskedMoment = 0;
        mLastIdle = kind;
        if (kind == IDLE_LINE) {
            mPad.playHint(0);
        } else if (kind == IDLE_JOY) {
            mJoystick.playRipple();
        } else if (kind == IDLE_ROW_WAVE) {
            mTouch = HomeTouches.rowWave(mFocusRow);
        } else if (kind == IDLE_ROW_BREATH) {
            mTouch = HomeTouches.rowBreath(mFocusRow);
        } else if (kind == IDLE_HEADER_LINE) {
            mTouch = HomeTouches.lineLight(mClockDivider, (mClockTime.getCurrentTextColor() & 0x00FFFFFF) | 0x2E000000,
                    androidx.core.content.ContextCompat.getColor(this, R.color.brandAccent));
        } else if (kind == IDLE_DATE) {
            mTouch = HomeTouches.glint(mClockDate, androidx.core.content.ContextCompat.getColor(this, R.color.brandAccent));
        } else if (kind == IDLE_CLOCK) {
            // the clock breathes: a little brighter and a touch bigger, then back
            mClockTime.animate().cancel();
            mClockTime.setPivotX(mClockTime.getWidth() / 2f);
            mClockTime.setPivotY(mClockTime.getHeight() / 2f);
            mClockTime.animate().scaleX(1.04f).scaleY(1.04f).alpha(0.78f).setDuration(700)
                    .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            mClockTime.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(900).start();
                        }
                    }).start();
        } else {
            mLensView.playIdle(kind);
        }
    }

    // ---- Adjust on home: a pill at the top (what is changing, Reset, Done); the bottom controls step aside

    // an open box (free mode) takes every touch, so a tap outside it only closes it and never reaches the clock or the bar
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        noteInteraction();
        if (mLensView != null && mLensView.isFolderOpen()) {
            android.view.MotionEvent copy = android.view.MotionEvent.obtain(ev);
            int[] at = new int[2];
            mLensView.getLocationOnScreen(at);
            copy.offsetLocation(-at[0], -at[1]);
            copy.setLocation(ev.getRawX() - at[0], ev.getRawY() - at[1]);
            mLensView.onTouchEvent(copy);
            copy.recycle();
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    public static final String EXTRA_ADJUST = "adjust_magnifier";

    // ---- Try a photo as wallpaper (Settings): your home standing still, with the photo behind it. Like the magnifier's
    // adjust screen, only one thing moves: here the photo (drag, pinch, double tap to put it back). Nothing else reacts to
    // a touch. A bar above the clock: Cancel, Other photo, Set. Home screen only, the lock screen is never touched, and
    // nothing changes until Set.
    public static final String EXTRA_WALLPAPER_PREVIEW = "wallpaper_preview";
    private static final String STATE_PHOTO_PLACE = "photo_place";
    private android.graphics.Bitmap mPreviewWall; // the photo, upright, large enough to cover the screen
    private PhotoPlace mPhotoPlace;
    private PhotoTouch mPhotoTouch;
    private TextView mPhotoHint;
    private float[] mPhotoPlaceWas; // zoom, x, y from before home was rebuilt
    private android.net.Uri mPreviewUri;
    private boolean mPreviewLight = false;
    private android.widget.LinearLayout mPreviewBar;
    private TextView mPreviewOther;
    private TextView mPreviewSet;
    private final androidx.activity.result.ActivityResultLauncher<androidx.activity.result.PickVisualMediaRequest> mOtherPhoto =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
                    new androidx.activity.result.ActivityResultCallback<android.net.Uri>() {
                        @Override
                        public void onActivityResult(android.net.Uri uri) {
                            if (uri != null) startWallpaperPreview(uri); // none picked: the one already there stays
                        }
                    });

    private boolean previewing() {
        return mPreviewWall != null;
    }

    private void startWallpaperPreview(final android.net.Uri uri) {
        mPanels.closeNow(); // it would start underneath
        final android.net.Uri before = previewing() ? mPreviewUri : null;
        if (mLensView.isAdjusting()) exitAdjust(false); // one of the two at a time
        mPreviewUri = uri;
        showPreviewBar(R.string.wallpaper_preview_loading, false); // at once: a big photo takes a moment to open
        final android.graphics.Point screen = new android.graphics.Point();
        getWindowManager().getDefaultDisplay().getRealSize(screen);
        new Thread(new Runnable() {
            @Override
            public void run() {
                android.graphics.Bitmap bm;
                try {
                    bm = openPhoto(uri, screen.x, screen.y);
                } catch (Throwable e) { // includes running out of memory on a huge photo
                    e.printStackTrace();
                    bm = null;
                }
                final android.graphics.Bitmap photo = bm;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isDestroyed() || !uri.equals(mPreviewUri)) return; // cancelled, or another photo since
                        if (photo == null) {
                            Toast.makeText(HomeActivity.this, R.string.wallpaper_preview_failed, Toast.LENGTH_SHORT).show();
                            if (before != null && previewing()) { // the photo already there stays, where it was put
                                mPreviewUri = before;
                                showPreviewBar(R.string.wallpaper_preview_other, true);
                            } else {
                                endWallpaperPreview();
                            }
                            return;
                        }
                        showWallpaperPreview(photo);
                    }
                });
            }
        }).start();
    }

    private static final long MAX_PHOTO_PIXELS = 24_000_000L; // about 96 MB in memory

    // the photo upright, no larger than it takes to cover the screen. Null if it cannot be read.
    private android.graphics.Bitmap openPhoto(android.net.Uri uri, int w, int h) throws java.io.IOException {
        android.content.ContentResolver cr = getContentResolver();
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (java.io.InputStream in = cr.openInputStream(uri)) { android.graphics.BitmapFactory.decodeStream(in, null, o); }
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        // whichever way up it is stored: it must still cover the screen after shrinking
        int need = Math.max(w, h), sample = 1;
        while (Math.min(o.outWidth, o.outHeight) / (sample * 2) >= need
                || (long) (o.outWidth / sample) * (o.outHeight / sample) > MAX_PHOTO_PIXELS) sample *= 2;
        o = new android.graphics.BitmapFactory.Options();
        o.inSampleSize = sample;
        android.graphics.Bitmap bm;
        try (java.io.InputStream in = cr.openInputStream(uri)) { bm = android.graphics.BitmapFactory.decodeStream(in, null, o); }
        return bm == null ? null : rotateByExif(cr, uri, bm);
    }

    // photos from the camera are often stored sideways with a note saying so: turn them upright
    private android.graphics.Bitmap rotateByExif(android.content.ContentResolver cr, android.net.Uri uri, android.graphics.Bitmap bm) {
        try (java.io.InputStream in = cr.openInputStream(uri)) {
            if (in == null) return bm;
            int o = new androidx.exifinterface.media.ExifInterface(in).getAttributeInt(androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, 1);
            int deg = o == 6 ? 90 : o == 3 ? 180 : o == 8 ? 270 : 0;
            if (deg == 0) return bm;
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.postRotate(deg);
            return android.graphics.Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true);
        } catch (Exception e) {
            return bm;
        }
    }

    private void showWallpaperPreview(android.graphics.Bitmap photo) {
        mPreviewWall = photo;
        mPhotoPlace = new PhotoPlace(photo.getWidth(), photo.getHeight());
        if (mPhotoPlaceWas != null) {
            View root = getWindow().getDecorView();
            if (root.getWidth() > 0) mPhotoPlace.put(mPhotoPlaceWas[0], mPhotoPlaceWas[1], mPhotoPlaceWas[2], root.getWidth(), root.getHeight());
            mPhotoPlaceWas = null;
        }
        mPhotoTouch.setPlace(mPhotoPlace);
        mLensView.setPreviewingWallpaper(true);
        mLightWallpaper = null;
        inkFromPhoto();
        applyInk();
        showPreviewBar(R.string.wallpaper_preview_other, true);
        mPhotoHint.setVisibility(View.VISIBLE);
    }

    // light or dark letters, by the part of the photo that is on screen
    private void inkFromPhoto() {
        View root = getWindow().getDecorView();
        int w = Math.max(1, root.getWidth() / 12), h = Math.max(1, root.getHeight() / 12);
        android.graphics.Bitmap small = PhotoDrawable.cut(mPreviewWall, mPhotoPlace, w, h);
        mPreviewLight = nickrout.lenslauncher.util.Ink.isLightPhoto(small);
        small.recycle();
    }

    /** The bar in the free strip between the status bar and the clock, so nothing of home is covered. */
    private void showPreviewBar(int label, boolean ready) {
        float d = getResources().getDisplayMetrics().density;
        if (mPreviewBar == null) {
            android.view.ViewGroup home = (android.view.ViewGroup) mLensView.getParent();
            mPhotoTouch = new PhotoTouch(this, new Runnable() {
                @Override
                public void run() {
                    getWindow().getDecorView().invalidate();
                    if (mPhotoHint.getAlpha() == 1f) mPhotoHint.animate().alpha(0f).setDuration(250).start(); // understood
                }
            }, new Runnable() {
                @Override
                public void run() {
                    if (!previewing()) return;
                    inkFromPhoto();
                    applyInk();
                }
            });
            mPhotoTouch.setContentDescription(getString(R.string.wallpaper_preview_hint));
            mPhotoTouch.setElevation(30 * d); // over everything on home, under the bar
            home.addView(mPhotoTouch, new android.widget.FrameLayout.LayoutParams(-1, -1));

            mPhotoHint = new TextView(this);
            mPhotoHint.setText(R.string.wallpaper_preview_hint);
            mPhotoHint.setTextColor(0xFFF5F5F7);
            mPhotoHint.setTextSize(13);
            mPhotoHint.setGravity(android.view.Gravity.CENTER);
            mPhotoHint.setPadding((int) (16 * d), (int) (9 * d), (int) (16 * d), (int) (9 * d));
            mPhotoHint.setBackground(pill(0xE61E1E21, 19 * d));
            mPhotoHint.setElevation(31 * d);
            mPhotoHint.setVisibility(View.INVISIBLE);
            mPhotoHint.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); // the photo itself says it
            android.widget.FrameLayout.LayoutParams hp = new android.widget.FrameLayout.LayoutParams(-2, -2,
                    android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL);
            hp.setMargins((int) (20 * d), 0, (int) (20 * d), (int) (28 * d) + navigationBarHeight());
            home.addView(mPhotoHint, hp);

            mPreviewBar = new android.widget.LinearLayout(this);
            mPreviewBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
            mPreviewBar.setBackground(pill(0xE61E1E21, 19 * d));
            mPreviewBar.setElevation(31 * d);
            mPreviewBar.setPadding((int) (3 * d), (int) (3 * d), (int) (3 * d), (int) (3 * d));
            mPreviewBar.addView(previewButton(R.string.wallpaper_preview_cancel, false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    cancelWallpaperPreview();
                }
            }), new android.widget.LinearLayout.LayoutParams(-2, -1));
            mPreviewOther = previewButton(R.string.wallpaper_preview_other, false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mOtherPhoto.launch(new androidx.activity.result.PickVisualMediaRequest.Builder()
                            .setMediaType(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                            .build());
                }
            });
            mPreviewOther.setMaxLines(1);
            mPreviewOther.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mPreviewBar.addView(mPreviewOther, new android.widget.LinearLayout.LayoutParams(0, -1, 1f));
            mPreviewSet = previewButton(R.string.wallpaper_preview_set, true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    applyWallpaper();
                }
            });
            mPreviewBar.addView(mPreviewSet, new android.widget.LinearLayout.LayoutParams(-2, -1));
            android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(-1, (int) (38 * d), android.view.Gravity.TOP);
            int res = getResources().getIdentifier("status_bar_height", "dimen", "android");
            int top = res > 0 ? getResources().getDimensionPixelSize(res) : 0;
            lp.setMargins((int) (20 * d), top + (int) (2 * d), (int) (20 * d), 0);
            home.addView(mPreviewBar, lp);
        }
        mPreviewOther.setText(label);
        mPreviewOther.setEnabled(ready);
        mPreviewSet.setEnabled(ready);
        mPreviewSet.setAlpha(ready ? 1f : 0.4f);
        mPreviewBar.getChildAt(0).setAlpha(mApplyingWallpaper ? 0.4f : 1f); // Cancel
    }

    private int navigationBarHeight() {
        androidx.core.view.WindowInsetsCompat insets = androidx.core.view.ViewCompat.getRootWindowInsets(getWindow().getDecorView());
        return insets == null ? 0 : insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
    }

    private static android.graphics.drawable.GradientDrawable pill(int colour, float radius) {
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(radius);
        bg.setColor(colour);
        return bg;
    }

    private TextView previewButton(int text, boolean primary, View.OnClickListener click) {
        float d = getResources().getDisplayMetrics().density;
        TextView b = new TextView(this);
        b.setText(text);
        b.setGravity(android.view.Gravity.CENTER);
        b.setTextSize(13);
        b.setPadding((int) (16 * d), 0, (int) (16 * d), 0);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(16 * d);
        if (primary) {
            bg.setColor(0xFFF5F5F7);
            b.setTextColor(0xFF1E1E21);
        } else {
            bg.setColor(0x00000000);
            b.setTextColor(0xFFF5F5F7);
        }
        b.setBackground(bg);
        b.setOnClickListener(click);
        return b;
    }

    private boolean mApplyingWallpaper = false;

    private void applyWallpaper() {
        if (mPreviewWall == null || mApplyingWallpaper) return; // a second tap while it is being set does nothing
        View root = getWindow().getDecorView();
        final android.graphics.Bitmap photo;
        try {
            photo = PhotoDrawable.cut(mPreviewWall, mPhotoPlace, root.getWidth(), root.getHeight()); // exactly what is on screen
        } catch (OutOfMemoryError e) {
            Toast.makeText(this, R.string.wallpaper_preview_not_set, Toast.LENGTH_LONG).show();
            return;
        }
        mApplyingWallpaper = true;
        mPhotoTouch.setPlace(null); // and it stays as it was when Set was pressed
        showPreviewBar(R.string.wallpaper_preview_setting, false);
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean ok;
                try {
                    android.app.WallpaperManager wm = android.app.WallpaperManager.getInstance(HomeActivity.this);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        wm.setBitmap(photo, null, true, android.app.WallpaperManager.FLAG_SYSTEM); // home only
                    } else {
                        wm.setBitmap(photo);
                    }
                    ok = true;
                    // saved here, not after the wait below: a new wallpaper can make Android rebuild home at once
                    mSettings.save(Settings.KEY_BACKGROUND, "Wallpaper"); // home shows it
                } catch (Throwable e) {
                    e.printStackTrace();
                    ok = false;
                }
                final boolean done = ok;
                // the preview stays a moment longer, so the old wallpaper never flashes before the new one is in place
                mLensView.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        mApplyingWallpaper = false;
                        if (isDestroyed()) return;
                        boolean lightPage = getResources().getBoolean(R.bool.panelLightBars);
                        Toast.makeText(HomeActivity.this, !done ? R.string.wallpaper_preview_not_set
                                : lightPage ? R.string.wallpaper_preview_done_light : R.string.wallpaper_preview_done, Toast.LENGTH_LONG).show();
                        if (done) {
                            endWallpaperPreview();
                        } else if (previewing()) {
                            mPhotoTouch.setPlace(mPhotoPlace);
                            showPreviewBar(R.string.wallpaper_preview_other, true); // try again or cancel
                        }
                    }
                }, done ? 500 : 0);
            }
        }).start();
    }

    private void cancelWallpaperPreview() {
        if (mApplyingWallpaper) return; // already on its way to the system: too late to take back
        endWallpaperPreview();
        startActivity(new Intent(this, SettingsActivity.class)); // back to where it was started
    }

    private void endWallpaperPreview() {
        if (mPreviewBar != null) {
            android.view.ViewGroup home = (android.view.ViewGroup) mPreviewBar.getParent();
            home.removeView(mPreviewBar);
            home.removeView(mPhotoTouch);
            home.removeView(mPhotoHint);
            mPreviewBar = null;
        }
        mPreviewUri = null;
        mPreviewWall = null;
        mPhotoPlace = null;
        mLensView.setPreviewingWallpaper(false);
        mLightWallpaper = null;
        mWallpaperIsLight = null;
        applyInk();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_PENDING_WIDGET, mPanels.pendingWidget());
        mPanels.save(out);
        if (mPreviewUri != null && !mApplyingWallpaper) { // home rebuilt (turned, theme, language)
            out.putParcelable(EXTRA_WALLPAPER_PREVIEW, mPreviewUri);
            if (mPhotoPlace != null) out.putFloatArray(STATE_PHOTO_PLACE, new float[]{mPhotoPlace.getZoom(), mPhotoPlace.getCx(), mPhotoPlace.getCy()});
        }
    }

    private android.widget.LinearLayout mAdjustPill;
    private TextView mAdjustLabel;
    private float mAdjustStartSize;
    private float mAdjustStartStrength;
    private int[] mAdjustAsideVisibility;

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && intent.hasCategory(Intent.CATEGORY_HOME)) mPanels.close(); // the home button
        playAskedMoment(intent);
        showAskedGlow(intent);
        if (intent != null && intent.hasCategory(Intent.CATEGORY_HOME) && mPreviewBar != null && !mApplyingWallpaper) {
            endWallpaperPreview(); // the home button: back to normal home, nothing set
        }
        if (intent != null && intent.getParcelableExtra(EXTRA_WALLPAPER_PREVIEW) != null) {
            final android.net.Uri uri = intent.getParcelableExtra(EXTRA_WALLPAPER_PREVIEW);
            intent.removeExtra(EXTRA_WALLPAPER_PREVIEW);
            startWallpaperPreview(uri);
        }
        if (intent != null && intent.getBooleanExtra(EXTRA_ADJUST, false)) {
            intent.removeExtra(EXTRA_ADJUST);
            mLensView.post(new Runnable() {
                @Override
                public void run() {
                    enterAdjust();
                }
            });
        }
    }

    private void enterAdjust() {
        if (mLensView.isAdjusting()) {
            return;
        }
        mPanels.closeNow();
        mAdjustStartSize = mSettings.getFloat(Settings.KEY_ICON_SIZE);
        mAdjustStartStrength = mSettings.getFloat(Settings.KEY_DISTORTION_FACTOR);
        if (mAdjustPill == null) {
            buildAdjustPill();
        }
        mAdjustLabel.setText(R.string.adjust_hint);
        mAdjustPill.setVisibility(View.VISIBLE);
        mAdjustPill.setAlpha(0f);
        mAdjustPill.animate().alpha(1f).setDuration(180).start();
        // hidden, not just faded: an invisible view gets no touches, so no swipe or joystick runs while adjusting
        View[] aside = {mPad, mJoystick, mFocusRow, mPadLabel};
        mAdjustAsideVisibility = new int[aside.length];
        for (int i = 0; i < aside.length; i++) {
            mAdjustAsideVisibility[i] = aside[i].getVisibility();
            if (aside[i].getVisibility() == View.VISIBLE) {
                aside[i].setVisibility(View.INVISIBLE);
            }
        }
        mLensView.setAdjusting(true);
    }

    private void exitAdjust(boolean reset) {
        if (!mLensView.isAdjusting()) {
            return;
        }
        if (reset) {
            mSettings.save(Settings.KEY_ICON_SIZE, mAdjustStartSize);
            mSettings.save(Settings.KEY_DISTORTION_FACTOR, mAdjustStartStrength);
        }
        mLensView.setAdjusting(false);
        mAdjustPill.animate().alpha(0f).setDuration(160).withEndAction(new Runnable() {
            @Override
            public void run() {
                mAdjustPill.setVisibility(View.GONE);
            }
        }).start();
        View[] aside = {mPad, mJoystick, mFocusRow, mPadLabel};
        for (int i = 0; i < aside.length && mAdjustAsideVisibility != null; i++) {
            aside[i].setVisibility(mAdjustAsideVisibility[i]);
        }
        android.widget.Toast.makeText(this, reset ? R.string.adjust_reset : R.string.adjust_saved,
                android.widget.Toast.LENGTH_SHORT).show();
    }

    private void buildAdjustPill() {
        float d = getResources().getDisplayMetrics().density;
        mAdjustPill = new android.widget.LinearLayout(this);
        mAdjustPill.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        mAdjustPill.setGravity(android.view.Gravity.CENTER_VERTICAL);
        mAdjustPill.setBackgroundResource(R.drawable.pad_label_bg);
        mAdjustPill.setPadding((int) (16 * d), (int) (6 * d), (int) (6 * d), (int) (6 * d));
        mAdjustPill.setElevation(6 * d);
        mAdjustLabel = new TextView(this);
        mAdjustLabel.setTextColor(0xFF111111);
        mAdjustLabel.setTextSize(13.5f);
        mAdjustLabel.setMaxLines(3);
        mAdjustPill.addView(mAdjustLabel, new android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        // Default: back to how the magnifier looked at first, and keep adjusting from there
        TextView reset = pillButton(R.string.adjust_default, 0xFF6E6E73);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mSettings.save(Settings.KEY_ICON_SIZE, Settings.DEFAULT_ICON_SIZE);
                mSettings.save(Settings.KEY_DISTORTION_FACTOR, Settings.DEFAULT_DISTORTION_FACTOR);
                mAdjustLabel.setText(R.string.adjust_back_to_default);
                mLensView.invalidate();
            }
        });
        mAdjustPill.addView(reset);
        TextView done = pillButton(R.string.adjust_done, androidx.core.content.ContextCompat.getColor(this, R.color.brandAccent));
        done.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        done.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exitAdjust(false);
            }
        });
        mAdjustPill.addView(done);
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.TOP);
        int top = 0;
        int res = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (res > 0) {
            top = getResources().getDimensionPixelSize(res);
        }
        lp.setMargins((int) (16 * d), top + (int) (10 * d), (int) (16 * d), 0);
        ((android.view.ViewGroup) mLensView.getParent()).addView(mAdjustPill, lp);
    }

    private TextView pillButton(int text, int color) {
        float d = getResources().getDisplayMetrics().density;
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextColor(color);
        b.setTextSize(14f);
        b.setPadding((int) (12 * d), (int) (8 * d), (int) (12 * d), (int) (8 * d));
        b.setBackgroundResource(R.drawable.app_row_bg);
        return b;
    }

    @Override
    protected void onPause() {
        super.onPause();
        mResumed = false;
        mPanels.paused();
        nickrout.lenslauncher.util.Updates.unlisten(mNewVersion);
        mLensView.endSuggestion(); // seen or not, it does not wait on a home nobody looks at
        exitAdjust(false); // leaving home while adjusting keeps what was set
        mSuggestHandler.removeCallbacks(mSuggestTick);
        if (mBatteryRegistered) {
            unregisterReceiver(mBatteryReceiver);
            mBatteryRegistered = false;
        }
        mLensView.resetLens();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus && !mLensView.isAdjusting()) {
            mLensView.resetLens();
        }
        if (hasFocus) {
            startIdleClock(); // idle moments count from here
        } else {
            mIdleHandler.removeCallbacks(mIdleTick);
            stopTouch();
            mLensView.stopIdle();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        mResumed = true;
        nickrout.lenslauncher.util.Aim.backHome(System.currentTimeMillis());
        refreshLastApps();
        mPanels.resumed();
        mLensView.removeCallbacks(mWarmUp);
        mLensView.postDelayed(mWarmUp, 1200L); // the app list is made while home sits quiet, so the first pull has it at once
        setupTransparentSystemBarsForLollipop();
        applyInk();
        mLensView.setReducedMotion(nickrout.lenslauncher.util.Motion.reduced(this));
        mLensView.refreshFavourites(); // added or removed in the app list
        nickrout.lenslauncher.util.Changes.look(this); // each change a step of its own for "undo"
        nickrout.lenslauncher.util.Updates.refresh(this);
        nickrout.lenslauncher.util.Updates.listen(mNewVersion);
        nickrout.lenslauncher.util.Updates.check(this); // at most once a day
        showAskedGlow(getIntent()); // home was not running yet
        mSuggestHandler.removeCallbacks(mSuggestTick);
        mSuggestHandler.post(mSuggestTick); // suggestions: now, then every 5 minutes while home is open
        if (getIntent() != null && getIntent().getParcelableExtra(EXTRA_WALLPAPER_PREVIEW) != null) {
            android.net.Uri uri = getIntent().getParcelableExtra(EXTRA_WALLPAPER_PREVIEW); // home was not running yet
            getIntent().removeExtra(EXTRA_WALLPAPER_PREVIEW);
            startWallpaperPreview(uri);
        }
        if (mSettings.getInt(KEY_PAD_USES, 0) < 3 && mPad.getVisibility() == View.VISIBLE
                && !nickrout.lenslauncher.util.Motion.reduced(this)) {
            mPad.playHint(); // first-use hint: a soft light runs along the pad line
        }
        nickrout.lenslauncher.util.NotificationDots.INSTANCE.setEnabled(
                mSettings.getBoolean(Settings.KEY_NOTIFICATION_DOTS));
        if (mSettings.getInt(Settings.KEY_HALO_SOURCE, Settings.DEFAULT_HALO_SOURCE) == 1) {
            nickrout.lenslauncher.util.SystemUsage.refreshIfStale(this, false, new Runnable() {
                @Override
                public void run() {
                    mLensView.postInvalidate();
                }
            });
        }
        // First run: show the tour once home is actually on screen (a Home press closes anything stacked on
        // top of this singleTask activity, so it is re-shown until finished or skipped).
        if (!mSettings.getBoolean(Settings.KEY_WALKTHROUGH_DONE)) {
            mLensView.removeCallbacks(mShowTour);
            mLensView.postDelayed(mShowTour, 450); // after the Home transition has settled
        }
        applyClockSetting();
        if (mApps == null || mApps.isEmpty()) {
            ((LensLauncherApplication) getApplication()).reloadIfEmpty();
        }
        if (mWasAway) {
            mWasAway = false;
            playArrival();
        }
        nickrout.lenslauncher.util.FocusHours.clearPasses(); // back home: "open anyway" passes end
        applyFocus();
    }

    // ---- focus hours: the line under the clock, focus apps off home (Hide them from home), the app-switch watch
    private String mFocusHiddenApplied = "";
    private boolean mFocusWindowWas = false;
    private final Runnable mFocusTick = new Runnable() {
        @Override
        public void run() {
            applyFocus();
        }
    };

    /** The focus line rises in when focus starts and fades out when it ends, instead of popping. */
    private void showFocusLine(boolean show) {
        boolean shown = mClockFocus.getVisibility() == View.VISIBLE && mClockFocus.getTag() == null;
        if (show == shown) return;
        mClockFocus.animate().cancel();
        if (show) {
            mClockFocus.setTag(null);
            mClockFocus.setVisibility(View.VISIBLE);
            mClockFocus.setAlpha(0f);
            mClockFocus.setTranslationY(8 * getResources().getDisplayMetrics().density);
            mClockFocus.animate().alpha(1f).translationY(0f).setStartDelay(150).setDuration(420)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f)).start();
        } else {
            mClockFocus.setTag("going");
            mClockFocus.animate().alpha(0f).setStartDelay(0).setDuration(300).withEndAction(new Runnable() {
                @Override
                public void run() {
                    mClockFocus.setVisibility(View.GONE);
                    mClockFocus.setTag(null);
                }
            }).start();
        }
    }

    private void applyFocus() {
        boolean running = nickrout.lenslauncher.util.FocusHours.running(mSettings);
        boolean inWindow = nickrout.lenslauncher.util.FocusHours.inWindow(mSettings);
        if (inWindow != mFocusWindowWas) {
            mFocusWindowWas = inWindow;
            nickrout.lenslauncher.util.FocusHours.clearAllPasses(); // no "open anyway" carries into or out of a focus
        }
        boolean onBreak = nickrout.lenslauncher.util.FocusHours.inWindow(mSettings)
                && nickrout.lenslauncher.util.FocusHours.onBreak(mSettings);
        showFocusLine(running || onBreak);
        if (running) {
            mClockFocus.setText(getString(R.string.focus_line, nickrout.lenslauncher.util.FocusHours.endText(this)));
            nickrout.lenslauncher.util.PollexNotificationListener.holdNow();
        } else if (onBreak) {
            long left = nickrout.lenslauncher.util.FocusHours.breakMsLeft(mSettings);
            int mins = (int) Math.max(1, (left + 59_999L) / 60_000L);
            mClockFocus.setText(getResources().getQuantityString(R.plurals.focus_break_line, mins, mins));
        }
        // daily limits: work out which are used up (off the main thread), then redraw so they fade
        {
            final android.content.Context app = getApplicationContext();
            new Thread(new Runnable() {
                @Override
                public void run() {
                    nickrout.lenslauncher.util.FocusHours.refreshUsedUp(app);
                    mLensView.postInvalidate();
                }
            }).start();
        }
        nickrout.lenslauncher.background.PollexAccessibilityService.refreshWatch();
        java.util.Set<String> hidden = nickrout.lenslauncher.util.FocusHours.hiddenNow(mSettings);
        String key = hidden == null ? "" : hidden.toString();
        if (!key.equals(mFocusHiddenApplied) && AppsSingleton.getInstance().getApps() != null) {
            mFocusHiddenApplied = key;
            assignApps(AppsSingleton.getInstance().getApps(), AppsSingleton.getInstance().getAppIcons());
        }
        mClockFocus.removeCallbacks(mFocusTick);
        long wait = nickrout.lenslauncher.util.FocusHours.msToNextChange(mSettings);
        if (onBreak) {
            // the break line counts down by the minute, and the fade comes back when the break ends
            long left = nickrout.lenslauncher.util.FocusHours.breakMsLeft(mSettings);
            long tick = left % 60_000L == 0 ? 60_000L : left % 60_000L;
            wait = wait > 0 ? Math.min(wait, tick + 200L) : tick + 200L;
        }
        if (wait > 0) {
            mClockFocus.postDelayed(mFocusTick, wait);
        }
        if (onBreak || running) {
            mLensView.invalidate();
        }
    }

    /**
     * Sets up transparent navigation and status bars in Lollipop.
     * This method is a no-op for other platform versions.
     */
    @TargetApi(Build.VERSION_CODES.LOLLIPOP)
    private void setupTransparentSystemBarsForLollipop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window window = getWindow();
            window.getAttributes().systemUiVisibility |=
                    (View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                    | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
        }
    }

    private void setBackground() {
        mLensView.invalidate();
    }

    private void assignApps(ArrayList<App> apps, ArrayList<Bitmap> appIcons) {
        if (apps.size() == 0 || appIcons.size() == 0) {
            return;
        }
        mProgress.setVisibility(View.INVISIBLE);
        if (mLensView.getVisibility() != View.VISIBLE && !nickrout.lenslauncher.util.Motion.reduced(this)) {
            mLensView.setAlpha(0f);
            mLensView.setScaleX(0.97f);
            mLensView.setScaleY(0.97f);
            mLensView.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(380)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
        }
        mLensView.setVisibility(View.VISIBLE);
        // copies: hiding apps from home must not delete them from the shared list the app list and Settings read
        mApps = new ArrayList<>(apps);
        mAppIcons = new ArrayList<>(appIcons);
        removeHiddenApps();
        mLensView.setApps(mApps, mAppIcons);
        refreshLastApps(); // after a restart the apps load later than home shows
        refreshSuggestion();
        if (mHomeStyle == 3) {
            fillFocusRow();
        }
    }

    private void removeHiddenApps() {
        java.util.Set<String> focusHidden = nickrout.lenslauncher.util.FocusHours.hiddenNow(mSettings);
        mFocusHiddenApplied = focusHidden == null ? "" : focusHidden.toString();
        for (int i = 0; i < mApps.size(); i++) {
            if (!AppPersistent.getAppVisibility(
                    mApps.get(i).getPackageName().toString(), mApps.get(i).getName().toString())
                    || (focusHidden != null && focusHidden.contains(mApps.get(i).getPackageName().toString()))) {
                mApps.remove(i);
                mAppIcons.remove(i);
                i--;
            }
        }
    }

    @Override
    protected void onDestroy() {
        nickrout.lenslauncher.util.NotificationDots.removeListener(mDotsChanged);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && mAudioCallback != null) {
            ((android.media.AudioManager) getSystemService(AUDIO_SERVICE)).unregisterAudioDeviceCallback((android.media.AudioDeviceCallback) mAudioCallback);
        }
        mSuggestHandler.removeCallbacksAndMessages(null);
        mIdleHandler.removeCallbacksAndMessages(null);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && mWallpaperListener != null) {
            android.app.WallpaperManager.getInstance(this).removeOnColorsChangedListener(
                    (android.app.WallpaperManager.OnColorsChangedListener) mWallpaperListener);
        }
        LoadedObservable.getInstance().deleteObserver(this);
        VisibilityChangedObservable.getInstance().deleteObserver(this);
        BackgroundChangedObservable.getInstance().deleteObserver(this);
        NightModeObservable.getInstance().deleteObserver(this);
        unregisterReceiver(mCharger);
        super.onDestroy();
    }

    @Override
    public void update(Observable observable, Object data) {
        if (observable instanceof LoadedObservable || observable instanceof VisibilityChangedObservable) {
            assignApps(AppsSingleton.getInstance().getApps(), AppsSingleton.getInstance().getAppIcons());
            mPanels.appsChanged();
        } else if (observable instanceof BackgroundChangedObservable) {
            setBackground();
        } else if (observable instanceof NightModeObservable) {
            updateNightMode();
        }
    }
}
