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
        mPackageManager = getPackageManager();
        mLensView.setPackageManager(mPackageManager);
        setupClock();
        nickrout.lenslauncher.util.NotificationDots.addListener(mDotsChanged);
        listenForWallpaperChanges();
        // Back on the home screen does nothing (predictive back skips onBackPressed on Android 16)
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (mLensView.closeFolder()) {
                    return; // Back closes an open box
                }
                if (mLensView.isAdjusting()) {
                    exitAdjust(false); // Back while adjusting = Done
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
                startActivity(new Intent(HomeActivity.this, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_PAGE, 0));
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
                mClockLetter.setAlpha(mClockLetter.length() > 0 ? progress : 0f);
                // the joystick stays visible while the thumb is on it; it fades for finger zooming
                mJoystick.setAlpha(mJoystick.isActive() ? 1f : 1f - progress);
                mPad.setAlpha(1f - progress);
                mClockDivider.setAlpha(1f - progress); // home styles: editorial line and focus row fade too
                mFocusRow.setAlpha(1f - progress);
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
                mClockLetter.setAlpha(mLensProgress); // the lens may already be fully open when the first letter arrives
            }
        });
        mJoystick.setLensView(mLensView);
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
                startActivity(new Intent(HomeActivity.this, AppListActivity.class).putExtra(AppListActivity.EXTRA_SEARCH, true));
                overridePendingTransition(R.anim.panel_enter_from_right, R.anim.home_recede);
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
                ? (action == GesturePadView.Action.APP_LIST ? R.string.pad_release_or_hold : R.string.pad_release)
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
            case APP_LIST: {
                startActivity(new Intent(this, AppListActivity.class));
                overridePendingTransition(R.anim.panel_enter_from_right, R.anim.home_recede);
                break;
            }
            case WIDGETS:
                startActivity(new Intent(this, WidgetsActivity.class));
                overridePendingTransition(R.anim.panel_enter_from_left, R.anim.home_recede);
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

    private void applyInk() {
        // Light mode (Settings > Light or dark): the home page takes the panels' warm colour, so every screen matches
        boolean lightPage = getResources().getBoolean(R.bool.panelLightBars);
        int page = lightPage ? androidx.core.content.ContextCompat.getColor(this, R.color.panelBg) : 0;
        mLensView.setPageColor(page);
        // the whole window, not just the grid view, so no wallpaper shows at the top and bottom edges
        getWindow().getDecorView().setBackgroundColor(page);
        if (mWallpaperIsLight == null && !lightPage) {
            mWallpaperIsLight = nickrout.lenslauncher.util.Ink.isLightWallpaper(this);
        }
        boolean light = lightPage || Boolean.TRUE.equals(mWallpaperIsLight);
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
        if (mBatteryRegistered && mode != 2) {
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
            if (!mBatteryRegistered) {
                Intent sticky = registerReceiver(mBatteryReceiver,
                        new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                mBatteryRegistered = true;
                if (sticky != null) {
                    showBattery(sticky);
                }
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
        if (mode == 0 || !nickrout.lenslauncher.util.Weather.hasLocation(this)) {
            mClockWeather.setVisibility(View.GONE);
            mClockWeatherLine.setVisibility(View.GONE);
            return;
        }
        showWeather(mode);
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
        int style = mSettings.getInt(Settings.KEY_HOME_STYLE, Settings.DEFAULT_HOME_STYLE);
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
        mFocusRow.removeAllViews();
        if (mApps == null || mAppIcons == null) {
            return;
        }
        java.util.LinkedHashSet<String> wanted = new java.util.LinkedHashSet<>(PinStore.pinned(this));
        wanted.addAll(nickrout.lenslauncher.util.UsageTracker.recentIdentifiers(8));
        float d = getResources().getDisplayMetrics().density;
        int[] sizes = {36, 44, 52, 60}; // Settings > Home > Focus row icon size
        int size = sizes[Math.max(0, Math.min(3, mSettings.getInt(Settings.KEY_FOCUS_ROW_SIZE, Settings.DEFAULT_FOCUS_ROW_SIZE)))];
        int count = 3 + Math.max(0, Math.min(3, mSettings.getInt(Settings.KEY_FOCUS_ROW_COUNT, Settings.DEFAULT_FOCUS_ROW_COUNT)));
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

    // ---- Adjust on home: a pill at the top (what is changing, Reset, Done); the bottom controls step aside

    // an open box (free mode) takes every touch, so a tap outside it only closes it and never reaches the clock or the bar
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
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
    private android.widget.LinearLayout mAdjustPill;
    private TextView mAdjustLabel;
    private float mAdjustStartSize;
    private float mAdjustStartStrength;
    private int[] mAdjustAsideVisibility;

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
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
        exitAdjust(false); // leaving home while adjusting keeps what was set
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
    }

    @Override
    protected void onResume() {
        super.onResume();
        setupTransparentSystemBarsForLollipop();
        applyInk();
        mLensView.setReducedMotion(nickrout.lenslauncher.util.Motion.reduced(this));
        mLensView.refreshFavourites(); // added or removed in the app list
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
    public void onBackPressed() {
        // Do Nothing
    }

    @Override
    protected void onDestroy() {
        nickrout.lenslauncher.util.NotificationDots.removeListener(mDotsChanged);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && mWallpaperListener != null) {
            android.app.WallpaperManager.getInstance(this).removeOnColorsChangedListener(
                    (android.app.WallpaperManager.OnColorsChangedListener) mWallpaperListener);
        }
        LoadedObservable.getInstance().deleteObserver(this);
        VisibilityChangedObservable.getInstance().deleteObserver(this);
        BackgroundChangedObservable.getInstance().deleteObserver(this);
        NightModeObservable.getInstance().deleteObserver(this);
        super.onDestroy();
    }

    @Override
    public void update(Observable observable, Object data) {
        if (observable instanceof LoadedObservable || observable instanceof VisibilityChangedObservable) {
            assignApps(AppsSingleton.getInstance().getApps(), AppsSingleton.getInstance().getAppIcons());
        } else if (observable instanceof BackgroundChangedObservable) {
            setBackground();
        } else if (observable instanceof NightModeObservable) {
            updateNightMode();
        }
    }
}
