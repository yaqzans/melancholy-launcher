package nickrout.lenslauncher.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.appcompat.widget.SwitchCompat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.TextView;

import butterknife.BindView;
import butterknife.ButterKnife;
import butterknife.OnClick;
import nickrout.lenslauncher.R;
import nickrout.lenslauncher.util.LauncherUtil;
import nickrout.lenslauncher.util.NightModeUtil;
import nickrout.lenslauncher.util.Settings;

/**
 * Created by nicholasrout on 2016/06/08.
 */
public class SettingsFragment extends Fragment implements SettingsActivity.SettingsInterface {

    private static final String TAG = "SettingsFragment";

    @OnClick(R.id.layout_home_launcher)
    public void onHomeLauncherClick() {
        showHomeLauncherChooser();
    }

    @BindView(R.id.text_view_selected_home_launcher)
    TextView mHomeLauncherTextView;

    @OnClick(R.id.layout_icon_pack)
    public void onIconPackClick() {
        showIconPackDialog();
    }

    @BindView(R.id.text_view_selected_icon_pack)
    TextView mIconPackTextView;

    @OnClick(R.id.layout_night_mode)
    public void onNightModeClick() {
        showNightModeChooser();
    }

    @BindView(R.id.text_view_selected_night_mode)
    TextView mNightModeTextView;

    @OnClick(R.id.text_view_try_wallpaper)
    public void onTryWallpaperClick() {
        ((SettingsActivity) requireActivity()).pickWallpaperPhoto();
    }

    @OnClick(R.id.layout_permissions)
    public void onPermissionsClick() {
        startActivity(new android.content.Intent(requireActivity(), PermissionsActivity.class));
    }

    @BindView(R.id.text_view_permissions)
    TextView mPermissionsTextView;

    // Suggestions > Your routine: what it knows, what it is still watching, how it did, and the glow on show
    @OnClick(R.id.text_view_suggestions_learned)
    public void onSuggestionsLearnedClick() {
        startActivity(new android.content.Intent(requireActivity(), RoutineActivity.class));
    }

    // Suggestions and Cool-down run on Android's record of which apps are opened when: ask for it, in plain words
    private void askUsageAccess() {
        new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                .setTitle(R.string.usage_access_title)
                .setMessage(R.string.usage_access_why)
                .setNegativeButton(R.string.usage_access_not_now, null)
                .setPositiveButton(R.string.usage_access_open, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        startActivity(new android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS));
                    }
                })
                .show();
    }

    // on only when it can really work: switched on and allowed
    private boolean mShowingUsageSwitches = false;

    private void showUsageSwitches() {
        if (mSuggestions == null) return;
        boolean access = nickrout.lenslauncher.util.SystemUsage.hasAccess(requireContext());
        mShowingUsageSwitches = true;
        mSuggestions.setChecked(access && mSettings.getBoolean(Settings.KEY_SUGGESTIONS));
        mCoolDown.setChecked(access && mSettings.getBoolean(Settings.KEY_COOL_DOWN));
        mShowingUsageSwitches = false;
        nickrout.lenslauncher.util.Suggestions.learning(requireContext(), new kotlin.jvm.functions.Function1<nickrout.lenslauncher.util.Suggestions.Learning, kotlin.Unit>() {
            @Override
            public kotlin.Unit invoke(nickrout.lenslauncher.util.Suggestions.Learning l) {
                if (!isAdded() || mLearning == null) return kotlin.Unit.INSTANCE;
                mLearning.setVisibility(l == null ? View.GONE : View.VISIBLE);
                if (l != null) mLearning.setText(RoutineActivity.stillLearning(requireContext(), l));
                return kotlin.Unit.INSTANCE;
            }
        });
    }

    private void onUsageSwitch(String key, boolean on) {
        if (mShowingUsageSwitches) return;
        mSettings.save(key, on); // kept, so it is on as soon as access is given
        if (on && !nickrout.lenslauncher.util.SystemUsage.hasAccess(requireContext())) {
            showUsageSwitches();
            askUsageAccess();
        }
        showWhatApplies();
    }

    private static String labelOf(android.content.pm.PackageManager pm, String pkg) {
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    @OnClick(R.id.layout_background)
    public void onBackgroundClick() {
        showBackgroundDialog();
    }

    @BindView(R.id.text_view_selected_background)
    TextView mBackgroundTextView;

    @BindView(R.id.image_view_selected_background_color)
    ImageView mBackgroundColorImageView;

    @OnClick(R.id.layout_highlight_color)
    public void onHighlightColorClick() {
        showHighlightColorDialog();
    }

    @BindView(R.id.text_view_selected_highlight_color)
    TextView mHighlightColorTextView;

    @BindView(R.id.image_view_selected_highlight_color)
    ImageView mHighlightColorImageView;

    @BindView(R.id.switch_vibrate_app_hover)
    SwitchCompat mVibrateAppHover;

    @BindView(R.id.switch_vibrate_app_launch)
    SwitchCompat mVibrateAppLaunch;

    @BindView(R.id.switch_show_name_app_hover)
    SwitchCompat mShowNameAppHover;

    @BindView(R.id.switch_show_new_app_tag)
    SwitchCompat mShowNewAppTag;

    @BindView(R.id.switch_suggestions)
    SwitchCompat mSuggestions;

    @BindView(R.id.switch_cool_down)
    SwitchCompat mCoolDown;


    @BindView(R.id.switch_show_clock)
    SwitchCompat mShowClock;

    @BindView(R.id.switch_left_handed)
    SwitchCompat mLeftHanded;

    @BindView(R.id.switch_gesture_pad)
    SwitchCompat mGesturePad;

    @BindView(R.id.switch_pad_haptics)
    SwitchCompat mPadHaptics;

    @BindView(R.id.text_view_tour_again)
    TextView mTourAgain;

    @BindView(R.id.switch_notification_dots)
    SwitchCompat mNotificationDots;

    @BindView(R.id.switch_flick_cancel)
    SwitchCompat mFlickCancel;

    @BindView(R.id.switch_search_bottom)
    SwitchCompat mSearchBottom;

    @BindView(R.id.switch_auto_open)
    SwitchCompat mAutoOpen;

    @BindView(R.id.switch_today_card)
    SwitchCompat mTodayCard;
    @BindView(R.id.switch_calendar_card)
    SwitchCompat mCalendarCard;

    @BindView(R.id.switch_recents)
    SwitchCompat mRecents;

    @BindView(R.id.switch_new_apps)
    SwitchCompat mNewApps;

    @BindView(R.id.switch_updates)
    SwitchCompat mUpdates;
    private View mUpdateNote; // "Version 3.2.5 is out", first thing on the page

    private final Runnable mNewVersion = new Runnable() { // also after Not now or the switch on the other page
        @Override
        public void run() {
            showUpdateNote();
        }
    };

    private void showUpdateNote() {
        if (mUpdateNote == null || getContext() == null) return;
        String version = nickrout.lenslauncher.util.Updates.available(requireContext());
        mUpdateNote.setVisibility(version == null ? View.GONE : View.VISIBLE);
        if (version != null) {
            ((TextView) mUpdateNote.findViewById(R.id.update_note_open)).setText(getString(R.string.update_note, version));
        }
    }

    private void addUpdateNote(android.widget.LinearLayout page) {
        mUpdateNote = LayoutInflater.from(page.getContext()).inflate(R.layout.update_note, page, false);
        mUpdateNote.findViewById(R.id.update_note_open).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(nickrout.lenslauncher.util.Updates.PAGE)));
                } catch (android.content.ActivityNotFoundException e) {
                    android.widget.Toast.makeText(requireContext(), nickrout.lenslauncher.util.Updates.PAGE, android.widget.Toast.LENGTH_LONG).show(); // no browser
                }
            }
        });
        mUpdateNote.findViewById(R.id.update_note_later).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nickrout.lenslauncher.util.Updates.notNow(requireContext());
                showUpdateNote();
            }
        });
        page.addView(mUpdateNote, 0);
    }

    @BindView(R.id.text_view_clear_usage)
    TextView mClearUsage;

    @BindView(R.id.text_view_backup)
    TextView mBackup;

    @BindView(R.id.text_view_restore)
    TextView mRestore;

    private final androidx.activity.result.ActivityResultLauncher<String> mCreateBackup =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
                    new androidx.activity.result.ActivityResultCallback<android.net.Uri>() {
                        @Override
                        public void onActivityResult(android.net.Uri uri) {
                            if (uri == null) {
                                return;
                            }
                            try {
                                nickrout.lenslauncher.util.PollexBackup.export(requireContext(), uri);
                                toast(R.string.backup_done);
                            } catch (Exception e) {
                                e.printStackTrace();
                                toast(R.string.backup_failed);
                            }
                        }
                    });

    private final androidx.activity.result.ActivityResultLauncher<String[]> mOpenBackup =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
                    new androidx.activity.result.ActivityResultCallback<android.net.Uri>() {
                        @Override
                        public void onActivityResult(android.net.Uri uri) {
                            if (uri == null) {
                                return;
                            }
                            boolean ok;
                            try {
                                ok = nickrout.lenslauncher.util.PollexBackup.restore(requireContext(), uri);
                            } catch (Exception e) {
                                e.printStackTrace();
                                ok = false;
                            }
                            toast(ok ? R.string.restore_done : R.string.restore_failed);
                            if (ok) {
                                reloadEverything();
                                requireActivity().recreate();
                            }
                        }
                    });

    @BindView(R.id.layout_home_style)
    View mHomeStyleRow;

    @BindView(R.id.text_view_home_style)
    TextView mHomeStyleValue;

    @BindView(R.id.layout_icon_style)
    View mIconStyleRow;

    @BindView(R.id.text_view_icon_style)
    TextView mIconStyleValue;

    @BindView(R.id.layout_clock_subtitle)
    View mClockSubtitleRow;

    @BindView(R.id.text_view_clock_subtitle)
    TextView mClockSubtitleValue;

    @BindView(R.id.layout_second_zone)
    View mSecondZoneRow;

    @BindView(R.id.text_view_second_zone)
    TextView mSecondZoneValue;

    @BindView(R.id.layout_halo_source)
    View mHaloSourceRow;

    @BindView(R.id.text_view_halo_source)
    TextView mHaloSourceValue;

    @BindView(R.id.switch_split_line)
    SwitchCompat mSplitLine;
    @BindView(R.id.text_view_learning)
    TextView mLearning;
    @BindView(R.id.switch_peek)
    SwitchCompat mPeek;
    @BindView(R.id.switch_tap_last)
    SwitchCompat mTapLast;
    @BindView(R.id.text_view_flick)
    TextView mFlickValue;
    @BindView(R.id.text_view_flick_apps)
    TextView mFlickAppsValue;
    @BindView(R.id.switch_favour_used)
    SwitchCompat mFavourUsed;
    @BindView(R.id.text_view_looks)
    TextView mLooksValue;
    @BindView(R.id.text_view_speed)
    TextView mSpeedValue;
    @BindView(R.id.switch_magnet)
    SwitchCompat mMagnet;
    @BindView(R.id.layout_adjust_home)
    View mAdjustHomeRow;
    @BindView(R.id.layout_thumb_test)
    View mThumbTestRow;
    @BindView(R.id.layout_fine_tune)
    View mFineTuneRow;
    @BindView(R.id.text_view_fine_tune)
    TextView mFineTuneValue;
    @BindView(R.id.group_focus_row_size)
    View mGroupFocusRowSize;
    @BindView(R.id.layout_focus_row_size)
    View mFocusRowSizeRow;
    @BindView(R.id.text_view_focus_row_size)
    TextView mFocusRowSizeValue;
    @BindView(R.id.layout_focus_row_count)
    View mFocusRowCountRow;
    @BindView(R.id.layout_focus_row_pick)
    View mFocusRowPickRow;
    @BindView(R.id.text_view_focus_row_pick)
    TextView mFocusRowPickValue;
    @BindView(R.id.layout_focus_row_apps)
    View mFocusRowAppsRow;
    @BindView(R.id.text_view_focus_row_apps)
    TextView mFocusRowAppsValue;
    @BindView(R.id.text_view_focus_row_count)
    TextView mFocusRowCountValue;
    @BindView(R.id.switch_free_mode)
    SwitchCompat mFreeMode;
    @BindView(R.id.text_view_free_arrange)
    View mFreeArrange;
    @BindView(R.id.switch_tray_letters)
    SwitchCompat mTrayLetters;
    @BindView(R.id.group_tray_letters)
    View mGroupTrayLetters;
    @BindView(R.id.layout_letter_style)
    View mLetterStyleRow;
    @BindView(R.id.text_view_letter_style)
    TextView mLetterStyleValue;
    @BindView(R.id.layout_letter_color)
    View mLetterColorRow;
    @BindView(R.id.text_view_letter_color)
    TextView mLetterColorValue;
    @BindView(R.id.layout_letter_place)
    View mLetterPlaceRow;
    @BindView(R.id.text_view_letter_place)
    TextView mLetterPlaceValue;
    @BindView(R.id.text_view_letter_size)
    TextView mLetterSizeValue;
    @BindView(R.id.text_view_letter_size_default)
    TextView mLetterSizeDefault;
    @BindView(R.id.seek_bar_letter_size)
    android.widget.SeekBar mLetterSize;
    @BindView(R.id.group_magnet)
    View mGroupMagnet;
    @BindView(R.id.text_view_magnet_strength)
    TextView mMagnetStrengthValue;
    @BindView(R.id.seek_bar_magnet_strength)
    android.widget.SeekBar mMagnetStrength;
    @BindView(R.id.layout_weather)
    View mWeatherRow;
    @BindView(R.id.text_view_weather)
    TextView mWeatherValue;
    @BindView(R.id.layout_last_row)
    View mLastRowRow;
    @BindView(R.id.text_view_last_row)
    TextView mLastRowValue;
    @BindView(R.id.switch_focus)
    SwitchCompat mFocus;
    @BindView(R.id.group_focus)
    View mGroupFocus;
    @BindView(R.id.layout_focus_from)
    View mFocusFromRow;
    @BindView(R.id.text_view_focus_from)
    TextView mFocusFromValue;
    @BindView(R.id.layout_focus_until)
    View mFocusUntilRow;
    @BindView(R.id.text_view_focus_until)
    TextView mFocusUntilValue;
    @BindView(R.id.layout_focus_strength)
    View mFocusStrengthRow;
    @BindView(R.id.text_view_focus_strength)
    TextView mFocusStrengthValue;
    @BindView(R.id.layout_focus_break_len)
    View mFocusBreakLenRow;
    @BindView(R.id.text_view_focus_break_len)
    TextView mFocusBreakLenValue;
    @BindView(R.id.layout_focus_breaks)
    View mFocusBreaksRow;
    @BindView(R.id.text_view_focus_breaks)
    TextView mFocusBreaksValue;
    @BindView(R.id.group_limits)
    ViewGroup mGroupLimits;
    @BindView(R.id.switch_focus_hide)
    SwitchCompat mFocusHide;
    @BindView(R.id.group_focus_code)
    View mGroupFocusCode;
    @BindView(R.id.layout_focus_code)
    View mFocusCodeRow;
    @BindView(R.id.text_view_focus_code)
    TextView mFocusCodeValue;
    @BindView(R.id.text_view_focus_locked)
    TextView mFocusLocked;
    @BindView(R.id.layout_focus_apps)
    View mFocusAppsRow;
    @BindView(R.id.text_view_focus_apps)
    TextView mFocusAppsValue;
    @BindView(R.id.bottom_bar_preview)
    BottomBarPreview mBottomBarPreview;
    @BindView(R.id.group_joystick)
    View mGroupJoystick;
    @BindView(R.id.group_pad)
    View mGroupPad;
    @BindView(R.id.group_split_line)
    View mGroupSplitLine;

    @BindView(R.id.layout_halo_style)
    View mHaloStyleRow;

    @BindView(R.id.text_view_halo_style)
    TextView mHaloStyleValue;
    @BindView(R.id.layout_fav_mark)
    View mFavMarkRow;
    @BindView(R.id.text_view_fav_mark)
    TextView mFavMarkValue;

    @BindView(R.id.layout_bottom_layout)
    View mBottomLayoutRow;

    @BindView(R.id.text_view_bottom_layout)
    TextView mBottomLayoutValue;

    @BindView(R.id.layout_joystick_style)
    View mJoystickStyleRow;

    @BindView(R.id.text_view_joystick_style)
    TextView mJoystickStyleValue;

    @BindView(R.id.layout_joystick_speed)
    View mJoystickSpeedRow;

    @BindView(R.id.layout_crosshair)
    View mCrosshairRow;

    @BindView(R.id.text_view_crosshair)
    TextView mCrosshairValue;

    @BindView(R.id.text_view_joystick_speed)
    TextView mJoystickSpeedValue;

    @BindView(R.id.layout_pad_style)
    View mPadStyleRow;

    @BindView(R.id.text_view_pad_style)
    TextView mPadStyleValue;

    @BindView(R.id.switch_joystick)
    SwitchCompat mJoystick;

    @BindView(R.id.switch_usage_rings)
    SwitchCompat mUsageRings;

    @BindView(R.id.switch_show_touch_selection)
    SwitchCompat mShowTouchSelection;

    private Settings mSettings;

    public SettingsFragment() {
    }

    // Settings has three tabs: Home (what you see) and Controls (how you reach apps) are both this page with only their
    // own sections shown; Apps is AppsFragment
    public static final int PAGE_HOME = 0;
    public static final int PAGE_CONTROLS = 1;
    private int mPage = PAGE_HOME;

    public static SettingsFragment newInstance(int page) {
        SettingsFragment settingsFragment = new SettingsFragment();
        Bundle args = new Bundle();
        args.putInt("page", page);
        settingsFragment.setArguments(args);
        return settingsFragment;
    }

    public int getPage() {
        return mPage;
    }

    /** True for the sections that belong on the Controls tab. */
    public static boolean isControlsSection(int titleRes) {
        return titleRes == R.string.settings_group_lens || titleRes == R.string.settings_group_one_hand;
    }

    // hide the sections that belong to the other tab: a section is its title (or the row that wraps it) and its card
    private void showOnlyThisPage(View root) {
        ViewGroup column = (ViewGroup) ((ViewGroup) root).getChildAt(0);
        String lens = getString(R.string.settings_group_lens);
        String oneHand = getString(R.string.settings_group_one_hand);
        boolean controls = false;
        for (int i = 0; i < column.getChildCount(); i++) {
            View child = column.getChildAt(i);
            String title = sectionTitle(child);
            if (title != null) {
                controls = title.equalsIgnoreCase(lens) || title.equalsIgnoreCase(oneHand);
            }
            boolean mine = (mPage == PAGE_CONTROLS) == controls;
            child.setVisibility(mine ? child.getVisibility() : View.GONE);
        }
    }

    // the text of a section title, whether it is a plain TextView or already wrapped with its "Reset"
    private static String sectionTitle(View v) {
        if (v instanceof TextView && !(v instanceof CompoundButton) && ((TextView) v).getLetterSpacing() > 0.05f) {
            return ((TextView) v).getText().toString();
        }
        if (v instanceof android.widget.LinearLayout && ((ViewGroup) v).getChildCount() == 2
                && ((ViewGroup) v).getChildAt(0) instanceof TextView
                && ((TextView) ((ViewGroup) v).getChildAt(0)).getLetterSpacing() > 0.05f) {
            return ((TextView) ((ViewGroup) v).getChildAt(0)).getText().toString();
        }
        return null;
    }

    @Nullable
    @Override
    public View onCreateView(LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_settings, container, false);
        mPlaceRestored = false;
        keepAnimationsInside(view);
        ButterKnife.bind(this, view);
        if (getArguments() != null) {
            mPage = getArguments().getInt("page", PAGE_HOME);
        }
        addSectionResets(view);
        showOnlyThisPage(view);
        android.widget.LinearLayout page = (android.widget.LinearLayout) ((ViewGroup) view).getChildAt(0);
        page.addView(LayoutInflater.from(page.getContext()).inflate(R.layout.home_picture_card, page, false), 0);
        ((SettingsActivity) requireActivity()).addHomePicture(mPage, page.getChildAt(0));
        addUpdateNote(page);
        mSettings = new Settings(getActivity());
        setupViews();
        assignValues();
        return view;
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        if (getActivity() != null && getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).setSettingsInterface(this);
        }
    }

    @Override
    public void onDetach() {
        if (getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).removeSettingsInterface(this); // the pager may drop and remake this page
        }
        super.onDetach();
    }

    private void setupViews() {
        mVibrateAppHover.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_VIBRATE_APP_HOVER, isChecked);
            }
        });
        mVibrateAppLaunch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_VIBRATE_APP_LAUNCH, isChecked);
            }
        });
        mShowNameAppHover.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_SHOW_NAME_APP_HOVER, isChecked);
            }
        });
        mCoolDown.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                onUsageSwitch(Settings.KEY_COOL_DOWN, isChecked);
            }
        });
        mSuggestions.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                onUsageSwitch(Settings.KEY_SUGGESTIONS, isChecked);
            }
        });
        mShowNewAppTag.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_SHOW_NEW_APP_TAG, isChecked);
            }
        });
        mShowTouchSelection.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_SHOW_TOUCH_SELECTION, isChecked);
            }
        });
        mLeftHanded.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_LEFT_HANDED, isChecked);
                updateBottomBar();
            }
        });
        mGesturePad.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_GESTURE_PAD, isChecked);
                updateBottomBar();
            }
        });
        mTourAgain.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new android.content.Intent(getActivity(), WalkthroughActivity.class));
            }
        });
        mNotificationDots.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_NOTIFICATION_DOTS, isChecked);
                nickrout.lenslauncher.util.NotificationDots.INSTANCE.setEnabled(isChecked);
                showWhatApplies();
                nickrout.lenslauncher.util.PollexNotificationListener.peekChanged(); // no dots: nothing to read either
                if (buttonView.isPressed()) {
                    onNotificationDotsChanged(isChecked); // only for a real tap, not when the screen fills in values
                }
            }
        });
        mFlickCancel.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_FLICK_CANCEL, isChecked);
            }
        });
        mSearchBottom.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_SEARCH_BOTTOM, isChecked);
            }
        });
        mAutoOpen.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_AUTO_OPEN, isChecked);
            }
        });
        mCalendarCard.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_CALENDAR_CARD, isChecked);
            }
        });
        mTodayCard.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_TODAY_CARD, isChecked);
            }
        });
        mUpdates.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_UPDATE_CHECK, isChecked);
                nickrout.lenslauncher.util.Updates.refresh(requireContext());
                showUpdateNote();
            }
        });
        mNewApps.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_NEW_APPS, isChecked);
            }
        });
        mRecents.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_RECENTS, isChecked);
            }
        });
        mClearUsage.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                        .setTitle(R.string.clear_usage_title)
                        .setMessage(R.string.clear_usage_body)
                        .setPositiveButton(android.R.string.ok, new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface dialog, int which) {
                                nickrout.lenslauncher.util.UsageTracker.clear(requireContext());
                                nickrout.lenslauncher.util.Aim.clear(requireContext());
                                nickrout.lenslauncher.model.AppPersistent.clearOpenCounts();
                                nickrout.lenslauncher.util.ThumbReach.reset(requireContext());
                                requireActivity().sendBroadcast(new android.content.Intent(getActivity(),
                                        nickrout.lenslauncher.background.BroadcastReceivers.AppsEditedReceiver.class));
                                android.widget.Toast.makeText(requireContext(), R.string.clear_usage_done,
                                        android.widget.Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            }
        });
        mBackup.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mCreateBackup.launch("melancholy-backup.json");
            }
        });
        mRestore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mOpenBackup.launch(new String[]{"application/json", "text/plain", "application/octet-stream"});
            }
        });
        bindPicker(mHomeStyleRow, mHomeStyleValue, R.string.setting_home_style, R.array.home_styles,
                Settings.KEY_HOME_STYLE, Settings.DEFAULT_HOME_STYLE);
        bindPicker(mIconStyleRow, mIconStyleValue, R.string.setting_icon_style, R.array.icon_styles,
                Settings.KEY_ICON_STYLE, Settings.DEFAULT_ICON_STYLE);
        bindPicker(mClockSubtitleRow, mClockSubtitleValue, R.string.setting_clock_subtitle, R.array.clock_subtitles,
                Settings.KEY_CLOCK_SUBTITLE, Settings.DEFAULT_CLOCK_SUBTITLE);
        bindPicker(mSecondZoneRow, mSecondZoneValue, R.string.setting_second_zone, R.array.second_zones,
                Settings.KEY_SECOND_ZONE, Settings.DEFAULT_SECOND_ZONE);
        bindPicker(mHaloSourceRow, mHaloSourceValue, R.string.setting_halo_source, R.array.halo_sources,
                Settings.KEY_HALO_SOURCE, Settings.DEFAULT_HALO_SOURCE);
        mFocus.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(final CompoundButton buttonView, final boolean isChecked) {
                if (mIgnoreFocusSwitch) {
                    return;
                }
                if (!isChecked && focusLocked()) {
                    // Strict during focus: switching off needs the code
                    setFocusSwitchQuietly(true);
                    askFocusCode(new Runnable() {
                        @Override
                        public void run() {
                            setFocusSwitchQuietly(false);
                            mSettings.save(Settings.KEY_FOCUS, false);
                            updateFocus();
                        }
                    });
                    return;
                }
                mSettings.save(Settings.KEY_FOCUS, isChecked);
                if (isChecked) {
                    nickrout.lenslauncher.util.FocusHours.clearEmergency(mSettings);
                }
                updateFocus();
            }
        });
        bindFocusTime(mFocusFromRow, Settings.KEY_FOCUS_START, Settings.DEFAULT_FOCUS_START);
        bindFocusTime(mFocusUntilRow, Settings.KEY_FOCUS_END, Settings.DEFAULT_FOCUS_END);
        mFocusAppsRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                guardFocus(new Runnable() {
                    @Override
                    public void run() {
                        pickFocusApps();
                    }
                });
            }
        });
        mFocusStrengthRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                guardFocus(new Runnable() {
                    @Override
                    public void run() {
                        pickFocusStrength();
                    }
                });
            }
        });
        mFocusHide.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, final boolean isChecked) {
                if (mIgnoreFocusSwitch) {
                    return;
                }
                if (focusLocked()) {
                    mIgnoreFocusSwitch = true;
                    mFocusHide.setChecked(!isChecked);
                    mIgnoreFocusSwitch = false;
                    askFocusCode(new Runnable() {
                        @Override
                        public void run() {
                            mSettings.save(Settings.KEY_FOCUS_HIDE, isChecked ? 1 : 0);
                            updateFocus();
                        }
                    });
                    return;
                }
                mSettings.save(Settings.KEY_FOCUS_HIDE, isChecked ? 1 : 0);
            }
        });
        mFocusCodeRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                guardFocus(new Runnable() {
                    @Override
                    public void run() {
                        chooseFocusCode(null);
                    }
                });
            }
        });
        bindFocusPicker(mFocusBreakLenRow, mFocusBreakLenValue, R.string.setting_focus_break_len, R.array.focus_break_lens,
                Settings.KEY_FOCUS_BREAK_LEN, Settings.DEFAULT_FOCUS_BREAK_LEN);
        bindFocusPicker(mFocusBreaksRow, mFocusBreaksValue, R.string.setting_focus_breaks, R.array.focus_breaks_counts,
                Settings.KEY_FOCUS_BREAKS, Settings.DEFAULT_FOCUS_BREAKS);
        mFocusLocked.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askFocusCode(new Runnable() {
                    @Override
                    public void run() {
                        updateFocus();
                    }
                });
            }
        });
        mAdjustHomeRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // go home and adjust there, on the real apps
                startActivity(new android.content.Intent(requireContext(), HomeActivity.class)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(HomeActivity.EXTRA_ADJUST, true));
                requireActivity().finish();
            }
        });
        mThumbTestRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new android.content.Intent(requireContext(), ThumbTestActivity.class));
            }
        });
        mFineTuneRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showFineTune();
            }
        });
        mMagnet.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_MAGNET, isChecked);
                updateBottomBar();
            }
        });
        mMagnetStrength.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    mSettings.save(Settings.KEY_MAGNET_STRENGTH, progress + 1);
                }
                mMagnetStrengthValue.setText(getString(R.string.setting_magnet_strength_value, progress + 1));
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
            }
        });
        mSplitLine.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_SPLIT_LINE, isChecked);
                updateBottomBar();
            }
        });
        mPeek.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (isChecked == mSettings.getBoolean(Settings.KEY_PEEK)) return; // filled in, not a tap
                mSettings.save(Settings.KEY_PEEK, isChecked);
                nickrout.lenslauncher.util.PollexNotificationListener.peekChanged();
            }
        });
        mTapLast.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_TAP_LAST, isChecked);
            }
        });
        mFavourUsed.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_FAVOUR_USED, isChecked);
            }
        });
        bindPicker(mFavMarkRow, mFavMarkValue, R.string.setting_fav_mark, R.array.fav_marks,
                Settings.KEY_FAV_MARK, Settings.DEFAULT_FAV_MARK);
        bindPicker(mHaloStyleRow, mHaloStyleValue, R.string.setting_halo_style, R.array.halo_styles,
                Settings.KEY_HALO_STYLE, Settings.DEFAULT_HALO_STYLE);
        bindPicker(mBottomLayoutRow, mBottomLayoutValue, R.string.setting_bottom_layout, R.array.bottom_layouts,
                Settings.KEY_BOTTOM_LAYOUT, Settings.DEFAULT_BOTTOM_LAYOUT);
        // Joystick look: one list for both bottom bars (docs/mockups/joystick-looks-unified.png)
        bindPicker(mJoystickStyleRow, mJoystickStyleValue, R.string.setting_joystick_style, R.array.joystick_styles,
                Settings.KEY_JOYSTICK_STYLE, Settings.DEFAULT_JOYSTICK_STYLE);
        bindPicker(mJoystickSpeedRow, mJoystickSpeedValue, R.string.setting_joystick_speed, R.array.joystick_speeds,
                Settings.KEY_JOYSTICK_SPEED, Settings.DEFAULT_JOYSTICK_SPEED);
        bindPicker(mPadStyleRow, mPadStyleValue, R.string.setting_pad_style, R.array.pad_styles,
                Settings.KEY_PAD_STYLE, Settings.DEFAULT_PAD_STYLE);
        bindPicker(mWeatherRow, mWeatherValue, R.string.setting_weather, R.array.weather_modes,
                Settings.KEY_WEATHER, Settings.DEFAULT_WEATHER);
        mFocusRowAppsRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                chooseFocusRowApps();
            }
        });
        mFocusRowPickRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new android.content.Intent(requireActivity(), FocusRowPickActivity.class));
            }
        });
        bindPicker(mFocusRowCountRow, mFocusRowCountValue, R.string.setting_focus_row_count, R.array.focus_row_counts,
                Settings.KEY_FOCUS_ROW_COUNT, Settings.DEFAULT_FOCUS_ROW_COUNT);
        bindPicker(mFocusRowSizeRow, mFocusRowSizeValue, R.string.setting_focus_row_size, R.array.focus_row_sizes,
                Settings.KEY_FOCUS_ROW_SIZE, Settings.DEFAULT_FOCUS_ROW_SIZE);
        bindPicker(mLetterStyleRow, mLetterStyleValue, R.string.setting_letter_style, R.array.letter_styles,
                Settings.KEY_LETTER_STYLE, Settings.DEFAULT_LETTER_STYLE);
        bindPicker(mLetterColorRow, mLetterColorValue, R.string.setting_letter_color, R.array.letter_colors,
                Settings.KEY_LETTER_COLOR, Settings.DEFAULT_LETTER_COLOR);
        bindPicker(mLetterPlaceRow, mLetterPlaceValue, R.string.setting_letter_place, R.array.letter_places,
                Settings.KEY_LETTER_PLACE, Settings.DEFAULT_LETTER_PLACE);
        bindPicker(mLastRowRow, mLastRowValue, R.string.setting_last_row, R.array.last_rows,
                Settings.KEY_LAST_ROW, Settings.DEFAULT_LAST_ROW);
        bindPicker(mCrosshairRow, mCrosshairValue, R.string.setting_crosshair, R.array.crosshair_styles,
                Settings.KEY_CROSSHAIR, Settings.DEFAULT_CROSSHAIR);
        mPadHaptics.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_PAD_HAPTICS, isChecked);
            }
        });
        mJoystick.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_JOYSTICK, isChecked);
                updateBottomBar();
            }
        });
        mFreeMode.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (isChecked == mSettings.getBoolean(Settings.KEY_FREE_MODE)) {
                    return; // set from saved state, not a tap
                }
                mSettings.save(Settings.KEY_FREE_MODE, isChecked);
                showWhatApplies();
                if (isChecked) {
                    openArrange(); // straight to arranging
                }
            }
        });
        mFreeArrange.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openArrange();
            }
        });
        mTrayLetters.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_TRAY_LETTERS, isChecked);
                showWhatApplies();
            }
        });
        mLetterSize.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    mSettings.save(Settings.KEY_LETTER_SIZE, progress + 1);
                }
                showLetterSize(progress + 1);
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
            }
        });
        mLetterSizeDefault.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mSettings.save(Settings.KEY_LETTER_SIZE, Settings.DEFAULT_LETTER_SIZE);
                mLetterSize.setProgress(Settings.DEFAULT_LETTER_SIZE - 1);
            }
        });
        mShowClock.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_SHOW_CLOCK, isChecked);
                showWhatApplies();
            }
        });
        mUsageRings.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mSettings.save(Settings.KEY_USAGE_RINGS, isChecked);
                showWhatApplies();
            }
        });
    }

    // ---- Fine-tune: the four exact values, for anyone who wants numbers (adjust on home covers most people)

    private void showFineTuneValue() {
        if (mFineTuneValue != null) {
            mFineTuneValue.setText(getString(R.string.setting_fine_tune_value,
                    String.valueOf(Math.round(mSettings.getFloat(Settings.KEY_ICON_SIZE))),
                    String.valueOf(mSettings.getFloat(Settings.KEY_DISTORTION_FACTOR))));
        }
    }

    private interface Fine {
        String show(int progress);

        void save(int progress);
    }

    private void showFineTune() {
        float d = getResources().getDisplayMetrics().density;
        android.widget.LinearLayout box = new android.widget.LinearLayout(requireContext());
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding((int) (24 * d), (int) (8 * d), (int) (24 * d), 0);
        final HomePictureView picture = new HomePictureView(requireContext()); // follows the sliders
        picture.setPictureHeight((int) (Math.min(200f, getResources().getConfiguration().screenHeightDp * 0.26f) * d));
        box.addView(picture);
        final android.widget.ScrollView scroll = new android.widget.ScrollView(requireContext()); // short screens
        scroll.addView(box);
        addFine(box, picture, R.string.setting_min_icon_size, Settings.MAX_ICON_SIZE,
                Math.round(mSettings.getFloat(Settings.KEY_ICON_SIZE) - Settings.MIN_ICON_SIZE), new Fine() {
                    public String show(int p) {
                        return Math.round(p + Settings.MIN_ICON_SIZE) + " dp";
                    }

                    public void save(int p) {
                        mSettings.save(Settings.KEY_ICON_SIZE, p + Settings.MIN_ICON_SIZE);
                    }
                });
        addFine(box, picture, R.string.setting_distortion_factor, Settings.MAX_DISTORTION_FACTOR,
                Math.round((mSettings.getFloat(Settings.KEY_DISTORTION_FACTOR) - Settings.MIN_DISTORTION_FACTOR) * 2), new Fine() {
                    public String show(int p) {
                        return String.valueOf(p / 2f + Settings.MIN_DISTORTION_FACTOR);
                    }

                    public void save(int p) {
                        mSettings.save(Settings.KEY_DISTORTION_FACTOR, p / 2f + Settings.MIN_DISTORTION_FACTOR);
                    }
                });
        addFine(box, picture, R.string.fine_tune_extra, Settings.MAX_SCALE_FACTOR,
                Math.round((mSettings.getFloat(Settings.KEY_SCALE_FACTOR) - Settings.MIN_SCALE_FACTOR) * 5), new Fine() {
                    public String show(int p) {
                        return String.valueOf(p / 5f + Settings.MIN_SCALE_FACTOR);
                    }

                    public void save(int p) {
                        mSettings.save(Settings.KEY_SCALE_FACTOR, p / 5f + Settings.MIN_SCALE_FACTOR);
                    }
                });
        addFine(box, picture, R.string.setting_animation_time, Settings.MAX_ANIMATION_TIME,
                (int) ((mSettings.getLong(Settings.KEY_ANIMATION_TIME) - Settings.MIN_ANIMATION_TIME) * 2), new Fine() {
                    public String show(int p) {
                        return (p / 2 + Settings.MIN_ANIMATION_TIME) + " ms";
                    }

                    public void save(int p) {
                        mSettings.save(Settings.KEY_ANIMATION_TIME, (long) (p / 2 + Settings.MIN_ANIMATION_TIME));
                    }
                });
        mOpenDialog = new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                .setTitle(R.string.setting_fine_tune_title)
                .setView(scroll)
                .setPositiveButton(R.string.adjust_done, null)
                .setNeutralButton(R.string.adjust_default, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        mSettings.save(Settings.KEY_ICON_SIZE, Settings.DEFAULT_ICON_SIZE);
                        mSettings.save(Settings.KEY_DISTORTION_FACTOR, Settings.DEFAULT_DISTORTION_FACTOR);
                        mSettings.save(Settings.KEY_SCALE_FACTOR, Settings.DEFAULT_SCALE_FACTOR);
                        mSettings.save(Settings.KEY_ANIMATION_TIME, Settings.DEFAULT_ANIMATION_TIME);
                    }
                })
                .setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(android.content.DialogInterface dialog) {
                        showFineTuneValue();
                    }
                })
                .show();
        picture.show(java.util.Collections.<String, Object>emptyMap(), Settings.KEY_DISTORTION_FACTOR);
    }

    private void addFine(android.widget.LinearLayout box, final HomePictureView picture, int title, int max, int progress, final Fine fine) {
        float d = getResources().getDisplayMetrics().density;
        android.widget.LinearLayout head = new android.widget.LinearLayout(requireContext());
        head.setPadding(0, (int) (14 * d), 0, 0);
        TextView name = new TextView(requireContext());
        name.setText(title);
        name.setTextSize(15f);
        head.addView(name, new android.widget.LinearLayout.LayoutParams(0, -2, 1f));
        final TextView value = new TextView(requireContext());
        value.setTextSize(15f);
        value.setText(fine.show(progress));
        head.addView(value);
        box.addView(head);
        android.widget.SeekBar bar = new android.widget.SeekBar(requireContext());
        bar.setMax(max);
        bar.setProgress(Math.max(0, Math.min(max, progress)));
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int p, boolean fromUser) {
                value.setText(fine.show(p));
                if (fromUser) {
                    fine.save(p);
                    picture.show(java.util.Collections.<String, Object>emptyMap(), Settings.KEY_DISTORTION_FACTOR);
                }
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
            }
        });
        box.addView(bar);
    }

    @Override
    public void onResume() {
        super.onResume();
        showFocusRowApps(); // back from choosing apps
        nickrout.lenslauncher.util.Updates.refresh(requireContext());
        showUpdateNote();
        nickrout.lenslauncher.util.Updates.listen(mNewVersion);
        nickrout.lenslauncher.util.Updates.check(requireContext());
        mPermissionsTextView.setText(PermissionsActivity.summary(requireContext()));
        assignValues(); // back from the tour (a look picked there), your speed, or anywhere else that changes settings
        showUsageSwitches(); // back from Android's Usage access screen
        showWhatApplies();
        final View page = getView();
        if (!mPlaceRestored && page != null) {
            mPlaceRestored = true;
            final int down = nickrout.lenslauncher.util.SettingsPlace.down(requireContext(), mPage);
            page.post(new Runnable() { // once it has been laid out with the rows that apply
                @Override
                public void run() {
                    page.scrollTo(0, down);
                }
            });
        }
    }

    // where you were on this tab: read once when the page is made, kept whenever you leave it
    private boolean mPlaceRestored = false;

    private android.app.Dialog mOpenDialog; // closed with the page, so turning the phone does not leave its window behind

    @Override
    public void onDestroyView() {
        nickrout.lenslauncher.util.Updates.unlisten(mNewVersion);
        mUpdateNote = null;
        if (getActivity() instanceof SettingsActivity) ((SettingsActivity) getActivity()).removeHomePicture(mPage);
        if (mOpenDialog != null) {
            mOpenDialog.dismiss();
            mOpenDialog = null;
        }
        super.onDestroyView();
    }

    // A card that animates its rows (animateLayoutChanges) also animates every parent above it by default, the tabs' pager
    // included: that threw the pager back to the page it came from, and the tab came up empty.
    private static void keepAnimationsInside(View v) {
        if (!(v instanceof ViewGroup)) {
            return;
        }
        ViewGroup g = (ViewGroup) v;
        if (g.getLayoutTransition() != null) {
            g.getLayoutTransition().setAnimateParentHierarchy(false);
        }
        for (int i = 0; i < g.getChildCount(); i++) {
            keepAnimationsInside(g.getChildAt(i));
        }
    }

    @Override
    public void onPause() {
        if (getView() != null && mPlaceRestored) {
            nickrout.lenslauncher.util.SettingsPlace.saveDown(requireContext(), mPage, getView().getScrollY());
        }
        mFocusUnlocked = false; // the next visit asks again
        super.onPause();
    }

    private void assignValues() {
        showFineTuneValue();
        String pack = mSettings.getString(Settings.KEY_ICON_PACK_LABEL_NAME);
        mIconPackTextView.setText(Settings.DEFAULT_ICON_PACK_LABEL_NAME.equals(pack) ? getString(R.string.setting_default_icon_pack) : pack);
        String highlightColor = "#" + mSettings.getString(Settings.KEY_HIGHLIGHT_COLOR).substring(3);
        String homeLauncher = "";
        if (getActivity() != null) {
            homeLauncher = LauncherUtil.getHomeLauncherName(getActivity().getApplication());
        }
        mHomeLauncherTextView.setText(homeLauncher);
        mNightModeTextView.setText(NightModeUtil.getNightModeDisplayName(mSettings.getNightMode()));
        if (mSettings.getString(Settings.KEY_BACKGROUND).equals("Color")) {
            String backgroundColor = "#" + mSettings.getString(Settings.KEY_BACKGROUND_COLOR).substring(3);
            mBackgroundTextView.setText(backgroundColor);
            mBackgroundColorImageView.setVisibility(View.VISIBLE);
            GradientDrawable backgroundColorDrawable = new GradientDrawable();
            backgroundColorDrawable.setColor(Color.parseColor(mSettings.getString(Settings.KEY_BACKGROUND_COLOR)));
            backgroundColorDrawable.setCornerRadius(getResources().getDimension(R.dimen.radius_highlight_color_switch));
            mBackgroundColorImageView.setImageDrawable(backgroundColorDrawable);
        } else {
            mBackgroundTextView.setText(mSettings.getString(Settings.KEY_BACKGROUND));
            mBackgroundColorImageView.setVisibility(View.GONE);
        }
        mHighlightColorTextView.setText(highlightColor);
        GradientDrawable highlightColorDrawable = new GradientDrawable();
        highlightColorDrawable.setColor(Color.parseColor(mSettings.getString(Settings.KEY_HIGHLIGHT_COLOR)));
        highlightColorDrawable.setCornerRadius(getResources().getDimension(R.dimen.radius_highlight_color_switch));
        mHighlightColorImageView.setImageDrawable(highlightColorDrawable);
        mVibrateAppHover.setChecked(mSettings.getBoolean(Settings.KEY_VIBRATE_APP_HOVER));
        mVibrateAppLaunch.setChecked(mSettings.getBoolean(Settings.KEY_VIBRATE_APP_LAUNCH));
        mShowNameAppHover.setChecked(mSettings.getBoolean(Settings.KEY_SHOW_NAME_APP_HOVER));
        mShowNewAppTag.setChecked(mSettings.getBoolean(Settings.KEY_SHOW_NEW_APP_TAG));
        showUsageSwitches();
        mShowTouchSelection.setChecked(mSettings.getBoolean(Settings.KEY_SHOW_TOUCH_SELECTION));
        mUsageRings.setChecked(mSettings.getBoolean(Settings.KEY_USAGE_RINGS));
        mShowClock.setChecked(mSettings.getBoolean(Settings.KEY_SHOW_CLOCK));
        mJoystick.setChecked(mSettings.getBoolean(Settings.KEY_JOYSTICK));
        mNotificationDots.setChecked(mSettings.getBoolean(Settings.KEY_NOTIFICATION_DOTS));
        mFlickCancel.setChecked(mSettings.getBoolean(Settings.KEY_FLICK_CANCEL));
        mSearchBottom.setChecked(mSettings.getBoolean(Settings.KEY_SEARCH_BOTTOM));
        mAutoOpen.setChecked(mSettings.getBoolean(Settings.KEY_AUTO_OPEN));
        mRecents.setChecked(mSettings.getBoolean(Settings.KEY_RECENTS));
        mNewApps.setChecked(mSettings.getBoolean(Settings.KEY_NEW_APPS));
        mUpdates.setChecked(mSettings.getBoolean(Settings.KEY_UPDATE_CHECK));
        mTodayCard.setChecked(mSettings.getBoolean(Settings.KEY_TODAY_CARD));
        mCalendarCard.setChecked(mSettings.getBoolean(Settings.KEY_CALENDAR_CARD));
        showPickerValue(mHomeStyleValue, R.array.home_styles, Settings.KEY_HOME_STYLE, Settings.DEFAULT_HOME_STYLE);
        showPickerValue(mIconStyleValue, R.array.icon_styles, Settings.KEY_ICON_STYLE, Settings.DEFAULT_ICON_STYLE);
        showPickerValue(mClockSubtitleValue, R.array.clock_subtitles, Settings.KEY_CLOCK_SUBTITLE, Settings.DEFAULT_CLOCK_SUBTITLE);
        showPickerValue(mSecondZoneValue, R.array.second_zones, Settings.KEY_SECOND_ZONE, Settings.DEFAULT_SECOND_ZONE);
        showPickerValue(mHaloSourceValue, R.array.halo_sources, Settings.KEY_HALO_SOURCE, Settings.DEFAULT_HALO_SOURCE);
        showPickerValue(mHaloStyleValue, R.array.halo_styles, Settings.KEY_HALO_STYLE, Settings.DEFAULT_HALO_STYLE);
        showPickerValue(mFavMarkValue, R.array.fav_marks, Settings.KEY_FAV_MARK, Settings.DEFAULT_FAV_MARK);
        showPickerValue(mBottomLayoutValue, R.array.bottom_layouts, Settings.KEY_BOTTOM_LAYOUT, Settings.DEFAULT_BOTTOM_LAYOUT);
        showPickerValue(mJoystickSpeedValue, R.array.joystick_speeds, Settings.KEY_JOYSTICK_SPEED, Settings.DEFAULT_JOYSTICK_SPEED);
        showPickerValue(mPadStyleValue, R.array.pad_styles, Settings.KEY_PAD_STYLE, Settings.DEFAULT_PAD_STYLE);
        showPickerValue(mWeatherValue, R.array.weather_modes, Settings.KEY_WEATHER, Settings.DEFAULT_WEATHER);
        showPickerValue(mFocusRowSizeValue, R.array.focus_row_sizes, Settings.KEY_FOCUS_ROW_SIZE, Settings.DEFAULT_FOCUS_ROW_SIZE);
        showPickerValue(mFocusRowCountValue, R.array.focus_row_counts, Settings.KEY_FOCUS_ROW_COUNT, Settings.DEFAULT_FOCUS_ROW_COUNT);
        showFocusRowApps();
        showPickerValue(mLetterPlaceValue, R.array.letter_places, Settings.KEY_LETTER_PLACE, Settings.DEFAULT_LETTER_PLACE);
        showPickerValue(mLetterStyleValue, R.array.letter_styles, Settings.KEY_LETTER_STYLE, Settings.DEFAULT_LETTER_STYLE);
        showPickerValue(mLetterColorValue, R.array.letter_colors, Settings.KEY_LETTER_COLOR, Settings.DEFAULT_LETTER_COLOR);
        showPickerValue(mLastRowValue, R.array.last_rows, Settings.KEY_LAST_ROW, Settings.DEFAULT_LAST_ROW);
        showPickerValue(mCrosshairValue, R.array.crosshair_styles, Settings.KEY_CROSSHAIR, Settings.DEFAULT_CROSSHAIR);
        mLeftHanded.setChecked(mSettings.getBoolean(Settings.KEY_LEFT_HANDED));
        mGesturePad.setChecked(mSettings.getBoolean(Settings.KEY_GESTURE_PAD));
        mPadHaptics.setChecked(mSettings.getBoolean(Settings.KEY_PAD_HAPTICS));
        mSplitLine.setChecked(mSettings.getBoolean(Settings.KEY_SPLIT_LINE));
        mMagnet.setChecked(mSettings.getBoolean(Settings.KEY_MAGNET));
        mPeek.setChecked(mSettings.getBoolean(Settings.KEY_PEEK));
        mTapLast.setChecked(mSettings.getBoolean(Settings.KEY_TAP_LAST));
        mFlickValue.setText(mSettings.getBoolean(Settings.KEY_FLICK) ? R.string.search_on : R.string.flick_short_off);
        mFlickAppsValue.setText(FlickActivity.appsInShort(requireContext()));
        mFavourUsed.setChecked(mSettings.getBoolean(Settings.KEY_FAVOUR_USED));
        showSpeed();
        boolean free = mSettings.getBoolean(Settings.KEY_FREE_MODE);
        mFreeMode.setChecked(free);
        boolean letters = mSettings.getBoolean(Settings.KEY_TRAY_LETTERS);
        mTrayLetters.setChecked(letters);
        int letterSize = mSettings.getInt(Settings.KEY_LETTER_SIZE, Settings.DEFAULT_LETTER_SIZE);
        mLetterSize.setProgress(letterSize - 1);
        showLetterSize(letterSize);
        int strength = mSettings.getInt(Settings.KEY_MAGNET_STRENGTH, Settings.DEFAULT_MAGNET_STRENGTH);
        mMagnetStrength.setProgress(strength - 1);
        mMagnetStrengthValue.setText(getString(R.string.setting_magnet_strength_value, strength));
        setFocusSwitchQuietly(mSettings.getBoolean(Settings.KEY_FOCUS)); // loading the screen is not switching it on
        updateFocus();
        updateBottomBar();
    }

    // ---- Focus hours: on/off, from, until, which apps fade
    void updateFocus() {
        if (mGroupFocus == null) {
            return;
        }
        mGroupFocus.setVisibility(mSettings.getBoolean(Settings.KEY_FOCUS) ? View.VISIBLE : View.GONE);
        nickrout.lenslauncher.background.PollexAccessibilityService.refreshWatch();
        int strength = nickrout.lenslauncher.util.FocusHours.strength(mSettings);
        showPickerValue(mFocusStrengthValue, R.array.focus_strengths, Settings.KEY_FOCUS_STRENGTH, Settings.DEFAULT_FOCUS_STRENGTH);
        mIgnoreFocusSwitch = true;
        mFocusHide.setChecked(mSettings.getInt(Settings.KEY_FOCUS_HIDE, Settings.DEFAULT_FOCUS_HIDE) == 1);
        mIgnoreFocusSwitch = false;
        mGroupFocusCode.setVisibility(strength == nickrout.lenslauncher.util.FocusHours.STRICT ? View.VISIBLE : View.GONE);
        mFocusCodeValue.setText(nickrout.lenslauncher.util.FocusHours.hasCode(mSettings)
                ? R.string.setting_focus_code_set : R.string.setting_focus_code_none);
        boolean locked = focusLocked();
        mFocusLocked.setVisibility(locked ? View.VISIBLE : View.GONE);
        if (locked) {
            mFocusLocked.setText(getString(R.string.focus_locked, nickrout.lenslauncher.util.FocusHours.endText(requireContext())));
        }
        mGroupFocus.setAlpha(locked ? 0.4f : 1f);
        showPickerValue(mFocusBreakLenValue, R.array.focus_break_lens, Settings.KEY_FOCUS_BREAK_LEN, Settings.DEFAULT_FOCUS_BREAK_LEN);
        showPickerValue(mFocusBreaksValue, R.array.focus_breaks_counts, Settings.KEY_FOCUS_BREAKS, Settings.DEFAULT_FOCUS_BREAKS);
        fillLimits();
        mFocusFromValue.setText(timeText(nickrout.lenslauncher.util.FocusHours.start(mSettings)));
        mFocusUntilValue.setText(timeText(nickrout.lenslauncher.util.FocusHours.end(mSettings)));
        java.util.Set<String> chosen = nickrout.lenslauncher.util.FocusHours.apps(mSettings);
        if (chosen.isEmpty()) {
            mFocusAppsValue.setText(R.string.setting_focus_apps_none);
            return;
        }
        java.util.List<String> names = new java.util.ArrayList<>();
        java.util.ArrayList<nickrout.lenslauncher.model.App> apps = nickrout.lenslauncher.AppsSingleton.getInstance().getApps();
        for (String pkg : chosen) {
            String name = pkg;
            if (apps != null) {
                for (nickrout.lenslauncher.model.App a : apps) {
                    if (pkg.equals(a.getPackageName().toString())) {
                        name = a.getLabel().toString();
                        break;
                    }
                }
            }
            names.add(name);
        }
        java.util.Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        mFocusAppsValue.setText(android.text.TextUtils.join(", ", names));
    }

    private String timeText(int minutes) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.HOUR_OF_DAY, minutes / 60);
        c.set(java.util.Calendar.MINUTE, minutes % 60);
        return android.text.format.DateFormat.getTimeFormat(requireContext()).format(c.getTime())
                .replace("AM", "am").replace("PM", "pm");
    }

    private void bindFocusTime(View row, final String key, final int defaultMinutes) {
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (focusLocked()) {
                    askFocusCode(new Runnable() {
                        @Override
                        public void run() {
                            updateFocus();
                        }
                    });
                    return;
                }
                int m = mSettings.getInt(key, defaultMinutes);
                new android.app.TimePickerDialog(requireContext(), new android.app.TimePickerDialog.OnTimeSetListener() {
                    @Override
                    public void onTimeSet(android.widget.TimePicker view, int hour, int minute) {
                        mSettings.save(key, hour * 60 + minute);
                        updateFocus();
                    }
                }, m / 60, m % 60, android.text.format.DateFormat.is24HourFormat(requireContext())).show();
            }
        });
    }

    // ---- Focus hours, take two: how strict, the focus code, the Strict lock
    private boolean mIgnoreFocusSwitch = false;
    private boolean mFocusUnlocked = false; // the code was typed in this visit to Settings

    private boolean focusLocked() {
        return !mFocusUnlocked && nickrout.lenslauncher.util.FocusHours.locked(mSettings);
    }

    private void setFocusSwitchQuietly(boolean on) {
        mIgnoreFocusSwitch = true;
        mFocus.setChecked(on);
        mIgnoreFocusSwitch = false;
    }

    /** Removing or raising a daily limit: Strict with a code asks for it, any time of day. */
    private void guardLimits(Runnable action) {
        if (!mFocusUnlocked && nickrout.lenslauncher.util.FocusHours.limitsLocked(mSettings)) {
            askFocusCode(action);
        } else {
            guardFocus(action);
        }
    }

    private void guardFocus(Runnable action) {
        if (focusLocked()) {
            askFocusCode(action);
        } else {
            action.run();
        }
    }

    private android.widget.EditText codeField() {
        android.widget.EditText e = new android.widget.EditText(requireContext());
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        e.setGravity(android.view.Gravity.CENTER);
        e.setTextSize(24f);
        e.setLetterSpacing(0.5f);
        return e;
    }

    private View padded(View v) {
        android.widget.FrameLayout f = new android.widget.FrameLayout(requireContext());
        int p = (int) (24 * getResources().getDisplayMetrics().density);
        f.setPadding(p, p / 2, p, 0);
        f.addView(v);
        return f;
    }

    private void askFocusCode(final Runnable then) {
        final android.widget.EditText e = codeField();
        final androidx.appcompat.app.AlertDialog d = new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                .setTitle(R.string.focus_code_enter)
                .setView(padded(e))
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        d.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            @Override
            public void onShow(android.content.DialogInterface di) {
                d.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (nickrout.lenslauncher.util.FocusHours.codeAttempt(mSettings, e.getText().toString())) {
                            mFocusUnlocked = true;
                            d.dismiss();
                            updateFocus();
                            then.run();
                        } else {
                            e.setText("");
                            long wait = nickrout.lenslauncher.util.FocusHours.codeWaitMs();
                            e.setError(wait > 0 ? getString(R.string.focus_code_wait, (int) ((wait + 999) / 1000))
                                    : getString(R.string.focus_code_wrong));
                        }
                    }
                });
            }
        });
        d.show();
    }

    /** Two steps: type a code, type it again. [onCancel] runs if no code was saved. */
    private void chooseFocusCode(final Runnable onCancel) {
        final android.widget.EditText e = codeField();
        final android.widget.TextView hint = new android.widget.TextView(requireContext());
        hint.setText(R.string.focus_code_hint);
        hint.setGravity(android.view.Gravity.CENTER);
        android.widget.LinearLayout box = new android.widget.LinearLayout(requireContext());
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.addView(e);
        box.addView(hint);
        final String[] first = {null};
        final androidx.appcompat.app.AlertDialog d = new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                .setTitle(R.string.focus_code_title)
                .setView(padded(box))
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int which) {
                        if (onCancel != null) onCancel.run();
                    }
                })
                .setCancelable(false)
                .create();
        d.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            @Override
            public void onShow(android.content.DialogInterface di) {
                d.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        String code = e.getText().toString();
                        if (code.length() != 4) {
                            return;
                        }
                        if (first[0] == null) {
                            first[0] = code;
                            e.setText("");
                            d.setTitle(R.string.focus_code_again);
                        } else if (first[0].equals(code)) {
                            nickrout.lenslauncher.util.FocusHours.setCode(mSettings, code);
                            mFocusUnlocked = true; // you just chose it: no need to type it again this visit
                            d.dismiss();
                            updateFocus();
                        } else {
                            first[0] = null;
                            e.setText("");
                            d.setTitle(R.string.focus_code_title);
                            e.setError(getString(R.string.focus_code_mismatch));
                        }
                    }
                });
            }
        });
        d.show();
    }

    private void pickFocusStrength() {
        final String[] items = getResources().getStringArray(R.array.focus_strengths);
        int current = nickrout.lenslauncher.util.FocusHours.strength(mSettings);
        new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                .setTitle(R.string.setting_focus_strength)
                .setSingleChoiceItems(items, current, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        dialog.dismiss();
                        mSettings.save(Settings.KEY_FOCUS_STRENGTH, which);
                        updateFocus();
                        if (which == nickrout.lenslauncher.util.FocusHours.STRICT
                                && !nickrout.lenslauncher.util.FocusHours.hasCode(mSettings)) {
                            chooseFocusCode(new Runnable() {
                                @Override
                                public void run() {
                                    // no code, no Strict: step back to Firm
                                    mSettings.save(Settings.KEY_FOCUS_STRENGTH, nickrout.lenslauncher.util.FocusHours.FIRM);
                                    updateFocus();
                                }
                            });
                        }
                        if (which >= nickrout.lenslauncher.util.FocusHours.FIRM) {
                            explainFocusAccess();
                        }
                    }
                })
                .show();
    }

    /** Firm and Strict work best with notification access (to hold notifications) and the accessibility service
     *  (to catch focus apps opened from outside home). Say why before Android asks, one at a time. */
    private void explainFocusAccess() {
        if (!nickrout.lenslauncher.util.NotificationDots.hasAccess(requireContext())) {
            String names = mFocusAppsValue.getText().toString();
            new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                    .setTitle(R.string.focus_notif_title)
                    .setMessage(getString(R.string.focus_notif_body, names))
                    .setPositiveButton(R.string.focus_notif_open, new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface d, int w) {
                            startActivity(new android.content.Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
                        }
                    })
                    .setNegativeButton(R.string.focus_not_now, new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface d, int w) {
                            explainFocusWatch();
                        }
                    })
                    .show();
        } else {
            explainFocusWatch();
        }
    }

    private void explainFocusWatch() {
        if (nickrout.lenslauncher.background.PollexAccessibilityService.isEnabled(requireContext())) {
            return;
        }
        new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                .setTitle(R.string.focus_watch_title)
                .setMessage(R.string.focus_watch_body)
                .setPositiveButton(R.string.focus_watch_open, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        startActivity(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    }
                })
                .setNegativeButton(R.string.focus_not_now, null)
                .show();
    }

    /** A picker row inside Focus hours: needs the code while Strict focus is on. */
    private void bindFocusPicker(View row, final TextView value, final int titleRes, final int arrayRes,
                                 final String key, final int defaultIndex) {
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                guardFocus(new Runnable() {
                    @Override
                    public void run() {
                        final String[] items = getResources().getStringArray(arrayRes);
                        int current = mSettings.getInt(key, defaultIndex);
                        new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                                .setTitle(titleRes)
                                .setSingleChoiceItems(items, current, new android.content.DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(android.content.DialogInterface dialog, int which) {
                                        mSettings.save(key, which);
                                        showPickerValue(value, arrayRes, key, defaultIndex);
                                        dialog.dismiss();
                                    }
                                })
                                .show();
                    }
                });
            }
        });
    }

    // ---- Daily limits: one row per app, then "Add a limit"
    private static final int[] LIMIT_MINUTES = {15, 30, 45, 60, 90, 120, 180, 120, 180, 300, 420, 600, 840, 0};
    private static final int LIMIT_FIRST_WEEKLY = 7; // LIMIT_MINUTES from here on are a week's time

    private String limitText(int minutes) {
        if (minutes % 60 == 0) return getString(R.string.limit_hours, minutes / 60);
        if (minutes > 60) return getString(R.string.limit_hours_minutes, minutes / 60, minutes % 60);
        return getString(R.string.limit_minutes, minutes);
    }

    private String appLabel(String pkg) {
        try {
            android.content.pm.PackageManager pm = requireContext().getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }

    private View limitRow(String title, String value, View.OnClickListener click) {
        android.widget.LinearLayout row = new android.widget.LinearLayout(requireContext());
        row.setOrientation(android.widget.LinearLayout.VERTICAL);
        int h = getResources().getDimensionPixelSize(R.dimen.activity_horizontal_margin);
        int v = getResources().getDimensionPixelSize(R.dimen.activity_vertical_margin);
        row.setPadding(h, v, h, v);
        android.util.TypedValue tv = new android.util.TypedValue();
        requireContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        row.setBackgroundResource(tv.resourceId);
        TextView t = new TextView(requireContext());
        t.setText(title);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        TextView s = new TextView(requireContext());
        s.setText(value);
        row.addView(t);
        row.addView(s);
        row.setOnClickListener(click);
        return row;
    }

    private View divider() {
        View d = new View(requireContext());
        d.setBackgroundResource(R.color.colorDivider);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) getResources().getDisplayMetrics().density);
        lp.setMarginStart((int) (16 * getResources().getDisplayMetrics().density));
        d.setLayoutParams(lp);
        return d;
    }

    void fillLimits() {
        if (mGroupLimits == null) {
            return;
        }
        mGroupLimits.removeAllViews();
        final java.util.Map<String, Integer> limits = nickrout.lenslauncher.util.FocusHours.limits(mSettings);
        final java.util.Set<String> weekly = nickrout.lenslauncher.util.FocusHours.weekly(mSettings);
        final java.util.Map<String, TextView> values = new java.util.HashMap<>();
        for (final java.util.Map.Entry<String, Integer> e : limits.entrySet()) {
            mGroupLimits.addView(divider());
            View row = limitRow(appLabel(e.getKey()), getString(weekly.contains(e.getKey()) ? R.string.limit_row_plain_week
                    : R.string.limit_row_plain, limitText(e.getValue())),
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            guardLimits(new Runnable() {
                                @Override
                                public void run() {
                                    pickLimitTime(e.getKey());
                                }
                            });
                        }
                    });
            values.put(e.getKey(), (TextView) ((ViewGroup) row).getChildAt(1));
            mGroupLimits.addView(row);
        }
        mGroupLimits.addView(divider());
        mGroupLimits.addView(limitRow(getString(R.string.limit_add), getString(R.string.limit_add_sub), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                guardFocus(new Runnable() {
                    @Override
                    public void run() {
                        addLimit();
                    }
                });
            }
        }));
        if (limits.isEmpty() || !nickrout.lenslauncher.util.SystemUsage.hasAccess(requireContext())) {
            return;
        }
        // how much is used today, worked out off the main thread
        final android.content.Context app = requireContext().getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final java.util.Map<String, Long> today = nickrout.lenslauncher.util.SystemUsage.today(app);
                final java.util.Map<String, Long> week = weekly.isEmpty() ? new java.util.HashMap<String, Long>()
                        : nickrout.lenslauncher.util.SystemUsage.thisWeek(app);
                android.app.Activity activity = getActivity();
                if (activity == null) return;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!isAdded()) return;
                        for (java.util.Map.Entry<String, Integer> e : limits.entrySet()) {
                            TextView t = values.get(e.getKey());
                            if (t == null) continue;
                            boolean w = weekly.contains(e.getKey());
                            Long used = (w ? week : today).get(e.getKey());
                            long ms = used == null ? 0L : used;
                            int usedMin = (int) (ms / 60_000L);
                            t.setText(ms >= e.getValue() * 60_000L
                                    ? getString(w ? R.string.limit_row_up_week : R.string.limit_row_up, limitText(e.getValue()))
                                    : getString(w ? R.string.limit_row_week : R.string.limit_row, limitText(e.getValue()),
                                    usedMin < 1 ? getString(R.string.limit_minutes, 0) : limitText(usedMin)));
                        }
                    }
                });
            }
        }).start();
    }

    private void addLimit() {
        if (!nickrout.lenslauncher.util.SystemUsage.hasAccess(requireContext())) {
            android.widget.Toast.makeText(requireContext(), R.string.limit_needs_access, android.widget.Toast.LENGTH_LONG).show();
            startActivity(new android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS));
            return;
        }
        java.util.ArrayList<nickrout.lenslauncher.model.App> all = nickrout.lenslauncher.AppsSingleton.getInstance().getApps();
        if (all == null || all.isEmpty()) {
            return;
        }
        final java.util.List<nickrout.lenslauncher.model.App> apps = new java.util.ArrayList<>(all);
        java.util.Collections.sort(apps, new java.util.Comparator<nickrout.lenslauncher.model.App>() {
            @Override
            public int compare(nickrout.lenslauncher.model.App a, nickrout.lenslauncher.model.App b) {
                return a.getLabel().toString().compareToIgnoreCase(b.getLabel().toString());
            }
        });
        String[] labels = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            labels[i] = apps.get(i).getLabel().toString();
        }
        new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                .setTitle(R.string.limit_pick_app)
                .setItems(labels, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        pickLimitTime(apps.get(which).getPackageName().toString());
                    }
                })
                .show();
    }

    private void pickLimitTime(final String pkg) {
        Integer current = nickrout.lenslauncher.util.FocusHours.limits(mSettings).get(pkg);
        boolean currentWeekly = nickrout.lenslauncher.util.FocusHours.weekly(mSettings).contains(pkg);
        int checked = LIMIT_MINUTES.length - 1;
        for (int i = 0; i < LIMIT_MINUTES.length - 1; i++) {
            if (current != null && LIMIT_MINUTES[i] == current && (i >= LIMIT_FIRST_WEEKLY) == currentWeekly) checked = i;
        }
        new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                .setTitle(getString(R.string.limit_pick_time, appLabel(pkg)))
                .setSingleChoiceItems(R.array.limit_choices, checked, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        dialog.dismiss();
                        boolean first = nickrout.lenslauncher.util.FocusHours.limits(mSettings).isEmpty();
                        nickrout.lenslauncher.util.FocusHours.setLimit(mSettings, pkg, LIMIT_MINUTES[which],
                                which >= LIMIT_FIRST_WEEKLY && which < LIMIT_MINUTES.length - 1);
                        nickrout.lenslauncher.util.FocusHours.forgetUsage();
                        nickrout.lenslauncher.background.PollexAccessibilityService.refreshWatch();
                        fillLimits();
                        if (first && LIMIT_MINUTES[which] > 0) {
                            explainFocusWatch();
                        }
                    }
                })
                .show();
    }

    // ---- Focus row: favourites then recent apps, or exactly the apps you pick (in the order you tick them)
    private String labelOfIdentifier(String id) {
        java.util.ArrayList<nickrout.lenslauncher.model.App> all = nickrout.lenslauncher.AppsSingleton.getInstance().getApps();
        if (all != null) {
            for (nickrout.lenslauncher.model.App a : all) {
                if (id.equals(nickrout.lenslauncher.model.AppPersistent.generateIdentifier(a.getPackageName().toString(), a.getName().toString()))) {
                    return a.getLabel().toString();
                }
            }
        }
        return null;
    }

    /** Something was changed outside this page's own switches (a search, an undo): show everything as it is now. */
    void refresh() {
        if (!isAdded() || getView() == null) return;
        showFocusRowApps();
        assignValues();
        showUsageSwitches();
        showWhatApplies();
    }

    /** The apps chosen for the focus row and the flicks, by name: the names are only there once the apps have loaded. */
    void showChosenApps() {
        if (!isAdded() || getView() == null) return;
        showFocusRowApps();
        mFlickAppsValue.setText(FlickActivity.appsInShort(requireContext()));
    }

    private void showFocusRowApps() {
        if (mFocusRowAppsValue == null) return;
        boolean picks = mSettings.focusRowPicks();
        mFocusRowAppsValue.setText(picks ? R.string.focus_row_apps_picked : R.string.focus_row_apps_auto);
        showWhatApplies();
        java.util.List<String> names = new java.util.ArrayList<>();
        for (String id : mSettings.focusRowPicked()) {
            String n = labelOfIdentifier(id);
            if (n != null && names.size() < mSettings.focusRowSize()) names.add(n);
        }
        mFocusRowPickValue.setText(names.isEmpty() ? getString(R.string.focus_row_pick_none)
                : android.text.TextUtils.join(", ", names));
    }

    private void chooseFocusRowApps() {
        final String[] modes = {getString(R.string.focus_row_apps_auto), getString(R.string.focus_row_apps_picked)};
        new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                .setTitle(R.string.setting_focus_row_apps)
                .setSingleChoiceItems(modes, mSettings.focusRowPicks() ? 1 : 0, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        dialog.dismiss();
                        mSettings.save(Settings.KEY_FOCUS_ROW_MODE, which);
                        showFocusRowApps(); // "Apps I pick" brings up the row under it that opens the drawer
                    }
                })
                .show();
    }

    private void pickFocusApps() {
        java.util.ArrayList<nickrout.lenslauncher.model.App> all = nickrout.lenslauncher.AppsSingleton.getInstance().getApps();
        if (all == null || all.isEmpty()) {
            return;
        }
        final java.util.List<nickrout.lenslauncher.model.App> apps = new java.util.ArrayList<>(all);
        java.util.Collections.sort(apps, new java.util.Comparator<nickrout.lenslauncher.model.App>() {
            @Override
            public int compare(nickrout.lenslauncher.model.App a, nickrout.lenslauncher.model.App b) {
                return a.getLabel().toString().compareToIgnoreCase(b.getLabel().toString());
            }
        });
        final java.util.Set<String> chosen = new java.util.LinkedHashSet<>(nickrout.lenslauncher.util.FocusHours.apps(mSettings));
        String[] labels = new String[apps.size()];
        boolean[] checked = new boolean[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            labels[i] = apps.get(i).getLabel().toString();
            checked[i] = chosen.contains(apps.get(i).getPackageName().toString());
        }
        new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                .setTitle(R.string.setting_focus_apps)
                .setMultiChoiceItems(labels, checked, new android.content.DialogInterface.OnMultiChoiceClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which, boolean isChecked) {
                        String pkg = apps.get(which).getPackageName().toString();
                        if (isChecked) {
                            chosen.add(pkg);
                        } else {
                            chosen.remove(pkg);
                        }
                    }
                })
                .setPositiveButton(android.R.string.ok, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        nickrout.lenslauncher.util.FocusHours.saveApps(mSettings, chosen);
                        updateFocus();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // split joystick look: 0 empty, 1 resting dot, 2 dot at the magnifier while dragging
    private boolean isSplit() {
        return mSettings.getInt(Settings.KEY_BOTTOM_LAYOUT, Settings.DEFAULT_BOTTOM_LAYOUT) == 1;
    }

    /** Every row that would do nothing right now is hidden, with the thin line above it (util/SettingsRules.kt). */
    void showWhatApplies() {
        View root = getView();
        if (root == null || mGroupJoystick == null) return;
        boolean suggestions = mSettings.getBoolean(Settings.KEY_SUGGESTIONS)
                && nickrout.lenslauncher.util.SystemUsage.hasAccess(requireContext());
        nickrout.lenslauncher.util.SettingsRules.State s = mSettings.rulesState(getResources().getBoolean(R.bool.panelLightBars), suggestions);
        for (java.util.Map.Entry<Integer, nickrout.lenslauncher.util.SettingsRules.Row> e : RULED.entrySet()) {
            View v = root.findViewById(e.getKey());
            if (v == null) continue;
            int show = nickrout.lenslauncher.util.SettingsRules.applies(e.getValue(), s) ? View.VISIBLE : View.GONE;
            v.setVisibility(show);
            android.view.ViewGroup parent = (android.view.ViewGroup) v.getParent();
            View above = parent.getChildAt(parent.indexOfChild(v) - 1);
            if (above != null && above.getClass() == View.class) above.setVisibility(show);
        }
        showMore(root, "home", R.id.more_home_open, R.id.more_home, R.string.more_home);
        showMore(root, "lens", R.id.more_lens_open, R.id.more_lens, R.string.more_lens);
        showMore(root, "bar", R.id.more_bar_open, R.id.more_bar, R.string.more_bar);
        mLooksValue.setText(LooksView.nameOf(requireContext()));
        showPickerValue(mHomeStyleValue, R.array.home_styles, Settings.KEY_HOME_STYLE, Settings.DEFAULT_HOME_STYLE);
    }

    // the settings few people touch sit folded under "More" at the end of their section; search opens it by itself
    private void showMore(View root, final String section, int openerId, int boxId, int words) {
        TextView opener = root.findViewById(openerId);
        View box = root.findViewById(boxId);
        boolean open = nickrout.lenslauncher.util.SettingsPlace.moreOpen(requireContext(), section);
        box.setVisibility(open && opener.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
        String text = getString(open ? R.string.more_close : words);
        android.text.SpannableString s = new android.text.SpannableString(text);
        int end = text.indexOf('\n') < 0 ? text.length() : text.indexOf('\n');
        s.setSpan(new android.text.style.ForegroundColorSpan(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.brandAccent)),
                0, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        opener.setText(s);
        opener.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nickrout.lenslauncher.util.SettingsPlace.saveMoreOpen(requireContext(), section,
                        !nickrout.lenslauncher.util.SettingsPlace.moreOpen(requireContext(), section));
                showWhatApplies();
            }
        });
    }

    @OnClick(R.id.layout_looks)
    public void onLooksClick() {
        LooksView.choose(requireActivity(), new Runnable() {
            @Override
            public void run() {
                if (isAdded()) assignValues();
            }
        });
    }

    @OnClick(R.id.layout_flick)
    public void onFlickClick() {
        startActivity(new android.content.Intent(requireActivity(), FlickActivity.class));
    }

    @OnClick(R.id.layout_flick_apps)
    public void onFlickAppsClick() {
        startActivity(new android.content.Intent(requireActivity(), FocusRowPickActivity.class).putExtra(FocusRowPickActivity.EXTRA_FLICK, 0));
    }

    @OnClick(R.id.layout_speed)
    public void onSpeedClick() {
        startActivity(new android.content.Intent(requireActivity(), SpeedActivity.class));
    }

    private void showSpeed() {
        SpeedActivity.shortly(requireContext(), new SpeedActivity.Words() {
            @Override
            public void say(String words) {
                if (isAdded() && mSpeedValue != null) mSpeedValue.setText(words);
            }
        });
    }

    private static final java.util.Map<Integer, nickrout.lenslauncher.util.SettingsRules.Row> RULED = new java.util.LinkedHashMap<>();
    static {
        RULED.put(R.id.layout_clock_subtitle, nickrout.lenslauncher.util.SettingsRules.Row.CLOCK_SUBTITLE);
        RULED.put(R.id.layout_weather, nickrout.lenslauncher.util.SettingsRules.Row.WEATHER);
        RULED.put(R.id.layout_second_zone, nickrout.lenslauncher.util.SettingsRules.Row.SECOND_ZONE);
        RULED.put(R.id.group_focus_row_size, nickrout.lenslauncher.util.SettingsRules.Row.FOCUS_ROW);
        RULED.put(R.id.layout_focus_row_pick, nickrout.lenslauncher.util.SettingsRules.Row.FOCUS_ROW_PICK);
        RULED.put(R.id.layout_last_row, nickrout.lenslauncher.util.SettingsRules.Row.LAST_ROW);
        RULED.put(R.id.text_view_free_arrange, nickrout.lenslauncher.util.SettingsRules.Row.FREE_ARRANGE);
        RULED.put(R.id.switch_tray_letters, nickrout.lenslauncher.util.SettingsRules.Row.LETTERS);
        RULED.put(R.id.group_tray_letters, nickrout.lenslauncher.util.SettingsRules.Row.LETTER_LOOK);
        RULED.put(R.id.layout_halo_source, nickrout.lenslauncher.util.SettingsRules.Row.RING_SOURCE);
        RULED.put(R.id.layout_halo_style, nickrout.lenslauncher.util.SettingsRules.Row.RING_STYLE);
        RULED.put(R.id.text_view_suggestions_learned, nickrout.lenslauncher.util.SettingsRules.Row.SUGGESTIONS_LEARNED);
        RULED.put(R.id.group_joystick, nickrout.lenslauncher.util.SettingsRules.Row.JOYSTICK_LOOK);
        RULED.put(R.id.group_magnet, nickrout.lenslauncher.util.SettingsRules.Row.MAGNET_STRENGTH);
        RULED.put(R.id.group_pad, nickrout.lenslauncher.util.SettingsRules.Row.PAD_LOOK);
        RULED.put(R.id.switch_pad_haptics, nickrout.lenslauncher.util.SettingsRules.Row.PAD_HAPTICS);
        RULED.put(R.id.group_split_line, nickrout.lenslauncher.util.SettingsRules.Row.SPLIT_LINE);
        RULED.put(R.id.switch_left_handed, nickrout.lenslauncher.util.SettingsRules.Row.LEFT_HANDED);
        RULED.put(R.id.layout_background, nickrout.lenslauncher.util.SettingsRules.Row.BACKGROUND);
        RULED.put(R.id.text_view_try_wallpaper, nickrout.lenslauncher.util.SettingsRules.Row.TRY_WALLPAPER);
        RULED.put(R.id.text_view_light_page_note, nickrout.lenslauncher.util.SettingsRules.Row.LIGHT_PAGE_NOTE);
        RULED.put(R.id.switch_peek, nickrout.lenslauncher.util.SettingsRules.Row.PEEK);
        RULED.put(R.id.layout_flick_apps, nickrout.lenslauncher.util.SettingsRules.Row.FLICK_APPS);
        RULED.put(R.id.layout_crosshair, nickrout.lenslauncher.util.SettingsRules.Row.JOYSTICK_AIM);
        RULED.put(R.id.switch_favour_used, nickrout.lenslauncher.util.SettingsRules.Row.JOYSTICK_AIM);
        RULED.put(R.id.switch_magnet, nickrout.lenslauncher.util.SettingsRules.Row.JOYSTICK_AIM);
        RULED.put(R.id.more_bar_open, nickrout.lenslauncher.util.SettingsRules.Row.MORE_BAR);
        RULED.put(R.id.layout_focus_break_len, nickrout.lenslauncher.util.SettingsRules.Row.BREAK_LENGTH);
    }

    @OnClick(R.id.text_view_light_page_note)
    public void onLightPageNoteClick() {
        showNightModeChooser();
    }

    // Bottom bar: rows that do not apply hide (progressive disclosure), and the preview redraws
    void updateBottomBar() {
        if (mGroupJoystick == null) {
            return; // views not bound yet
        }
        showWhatApplies();
        showPickerValue(mJoystickStyleValue, R.array.joystick_styles, Settings.KEY_JOYSTICK_STYLE, Settings.DEFAULT_JOYSTICK_STYLE);
        mBottomBarPreview.refresh();
    }

    private void showIconPackDialog() {
        if (getActivity() != null && getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).showIconPackDialog();
        }
    }

    private void showHomeLauncherChooser() {
        if (getActivity() != null && getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).showHomeLauncherChooser();
        }
    }

    private void showNightModeChooser() {
        if (getActivity() != null && getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).showNightModeChooser();
        }
    }

    private void showBackgroundDialog() {
        if (getActivity() != null && getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).showBackgroundDialog();
        }
    }

    private void showHighlightColorDialog() {
        if (getActivity() != null && getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).showHighlightColorDialog();
        }
    }

    @Override
    public void onDefaultsReset() {
        resetToDefault();
        if (mPage == PAGE_CONTROLS) {
            mSettings.save(Settings.KEY_ICON_SIZE, Settings.DEFAULT_ICON_SIZE);
            mSettings.save(Settings.KEY_DISTORTION_FACTOR, Settings.DEFAULT_DISTORTION_FACTOR);
            mSettings.save(Settings.KEY_SCALE_FACTOR, Settings.DEFAULT_SCALE_FACTOR);
            mSettings.save(Settings.KEY_ANIMATION_TIME, Settings.DEFAULT_ANIMATION_TIME);
        }
        assignValues();
    }

    @Override
    public void onValuesUpdated() {
        assignValues();
    }

    private void openArrange() {
        startActivity(new android.content.Intent(requireContext(), ArrangeActivity.class));
    }

    // "5 of 10", and the Default button only when it would change something
    private void showLetterSize(int size) {
        mLetterSizeValue.setText(getString(R.string.setting_letter_size_value, size));
        mLetterSizeDefault.setVisibility(size == Settings.DEFAULT_LETTER_SIZE ? View.INVISIBLE : View.VISIBLE);
    }

    private void resetToDefault() {
        mSettings.save(Settings.KEY_TRAY_LETTERS, Settings.DEFAULT_TRAY_LETTERS);
        mSettings.save(Settings.KEY_FREE_MODE, Settings.DEFAULT_FREE_MODE);
        mSettings.save(Settings.KEY_LETTER_PLACE, Settings.DEFAULT_LETTER_PLACE);
        mSettings.save(Settings.KEY_LETTER_STYLE, Settings.DEFAULT_LETTER_STYLE);
        mSettings.save(Settings.KEY_LETTER_COLOR, Settings.DEFAULT_LETTER_COLOR);
        mSettings.save(Settings.KEY_LETTER_SIZE, Settings.DEFAULT_LETTER_SIZE);
        mSettings.save(Settings.KEY_VIBRATE_APP_HOVER, Settings.DEFAULT_VIBRATE_APP_HOVER);
        mSettings.save(Settings.KEY_VIBRATE_APP_LAUNCH, Settings.DEFAULT_VIBRATE_APP_LAUNCH);
        mSettings.save(Settings.KEY_SHOW_NAME_APP_HOVER, Settings.DEFAULT_SHOW_NAME_APP_HOVER);
        mSettings.save(Settings.KEY_SHOW_TOUCH_SELECTION, Settings.DEFAULT_SHOW_TOUCH_SELECTION);
        mSettings.save(Settings.KEY_SHOW_NEW_APP_TAG, Settings.DEFAULT_SHOW_NEW_APP_TAG);
        mSettings.save(Settings.KEY_SUGGESTIONS, Settings.DEFAULT_SUGGESTIONS);
        mSettings.save(Settings.KEY_FOCUS_ROW_APPS, "");
        mSettings.remove(Settings.KEY_FOCUS_ROW_MODE);
        mSettings.save(Settings.KEY_COOL_DOWN, Settings.DEFAULT_COOL_DOWN);
        mSettings.save(Settings.KEY_USAGE_RINGS, Settings.DEFAULT_USAGE_RINGS);
        mSettings.save(Settings.KEY_SHOW_CLOCK, Settings.DEFAULT_SHOW_CLOCK);
        mSettings.save(Settings.KEY_JOYSTICK, Settings.DEFAULT_JOYSTICK);
        mSettings.save(Settings.KEY_JOYSTICK_STYLE, Settings.DEFAULT_JOYSTICK_STYLE);
        mSettings.save(Settings.KEY_HALO_STYLE, Settings.DEFAULT_HALO_STYLE);
        mSettings.save(Settings.KEY_FAV_MARK, Settings.DEFAULT_FAV_MARK);
        mSettings.save(Settings.KEY_HALO_SOURCE, Settings.DEFAULT_HALO_SOURCE);
        mSettings.save(Settings.KEY_ICON_STYLE, Settings.DEFAULT_ICON_STYLE);
        mSettings.save(Settings.KEY_HOME_STYLE, Settings.DEFAULT_HOME_STYLE);
        mSettings.save(Settings.KEY_CLOCK_SUBTITLE, Settings.DEFAULT_CLOCK_SUBTITLE);
        mSettings.save(Settings.KEY_SECOND_ZONE, Settings.DEFAULT_SECOND_ZONE);
        mSettings.save(Settings.KEY_NOTIFICATION_DOTS, Settings.DEFAULT_NOTIFICATION_DOTS);
        mSettings.save(Settings.KEY_FLICK_CANCEL, Settings.DEFAULT_FLICK_CANCEL);
        mSettings.save(Settings.KEY_SEARCH_BOTTOM, Settings.DEFAULT_SEARCH_BOTTOM);
        mSettings.save(Settings.KEY_AUTO_OPEN, Settings.DEFAULT_AUTO_OPEN);
        mSettings.save(Settings.KEY_RECENTS, Settings.DEFAULT_RECENTS);
        mSettings.save(Settings.KEY_NEW_APPS, Settings.DEFAULT_NEW_APPS);
        mSettings.save(Settings.KEY_UPDATE_CHECK, Settings.DEFAULT_UPDATE_CHECK);
        mSettings.save(Settings.KEY_TODAY_CARD, Settings.DEFAULT_TODAY_CARD);
        mSettings.save(Settings.KEY_BOTTOM_LAYOUT, Settings.DEFAULT_BOTTOM_LAYOUT);
        mSettings.save(Settings.KEY_JOYSTICK_SPEED, Settings.DEFAULT_JOYSTICK_SPEED);
        mSettings.save(Settings.KEY_PAD_STYLE, Settings.DEFAULT_PAD_STYLE);
        mSettings.save(Settings.KEY_CROSSHAIR, Settings.DEFAULT_CROSSHAIR);
        mSettings.save(Settings.KEY_LAST_ROW, Settings.DEFAULT_LAST_ROW);
        mSettings.save(Settings.KEY_FOCUS_ROW_SIZE, Settings.DEFAULT_FOCUS_ROW_SIZE);
        mSettings.save(Settings.KEY_FOCUS_ROW_COUNT, Settings.DEFAULT_FOCUS_ROW_COUNT);
        mSettings.save(Settings.KEY_WEATHER, Settings.DEFAULT_WEATHER);
        mSettings.save(Settings.KEY_MAGNET, Settings.DEFAULT_MAGNET);
        mSettings.save(Settings.KEY_FAVOUR_USED, Settings.DEFAULT_FAVOUR_USED);
        mSettings.save(Settings.KEY_PEEK, Settings.DEFAULT_PEEK);
        nickrout.lenslauncher.util.PollexNotificationListener.peekChanged();
        mSettings.save(Settings.KEY_FLICK, Settings.DEFAULT_FLICK);
        mSettings.save(Settings.KEY_TAP_LAST, Settings.DEFAULT_TAP_LAST);
        mSettings.save(Settings.KEY_MAGNET_STRENGTH, Settings.DEFAULT_MAGNET_STRENGTH);
        mSettings.save(Settings.KEY_LEFT_HANDED, Settings.DEFAULT_LEFT_HANDED);
        mSettings.save(Settings.KEY_GESTURE_PAD, Settings.DEFAULT_GESTURE_PAD);
        mSettings.save(Settings.KEY_PAD_HAPTICS, Settings.DEFAULT_PAD_HAPTICS);
        mSettings.save(Settings.KEY_BACKGROUND, Settings.DEFAULT_BACKGROUND);
        mSettings.save(Settings.KEY_BACKGROUND_COLOR, Settings.DEFAULT_BACKGROUND_COLOR);
        mSettings.save(Settings.KEY_HIGHLIGHT_COLOR, Settings.DEFAULT_HIGHLIGHT_COLOR);
        mSettings.save(Settings.KEY_ICON_PACK_LABEL_NAME, Settings.DEFAULT_ICON_PACK_LABEL_NAME);
        if (getActivity() != null) {
            getActivity().sendBroadcast(new android.content.Intent(getActivity(),
                    nickrout.lenslauncher.background.BroadcastReceivers.AppsUpdatedReceiver.class));
        }
        mSettings.save(Settings.KEY_NIGHT_MODE, Settings.DEFAULT_NIGHT_MODE);
        if (getActivity() != null && getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).sendNightModeBroadcast();
        }
    }

    // A row that opens a single-choice list; the choice is saved as its index. Mix and match freely.
    private void bindPicker(View row, final TextView value, final int titleRes, final int arrayRes,
                            final String key, final int defaultIndex) {
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String[] every = getResources().getStringArray(arrayRes);
                // only choices that do something: some letter styles do not exist in some places
                final int[] choices = Settings.KEY_LETTER_STYLE.equals(key)
                        ? nickrout.lenslauncher.util.SettingsRules.letterStyles(mSettings.getInt(Settings.KEY_LETTER_PLACE, Settings.DEFAULT_LETTER_PLACE))
                        : Settings.KEY_HOME_STYLE.equals(key)
                        ? nickrout.lenslauncher.util.SettingsRules.homeStyles(mSettings.getBoolean(Settings.KEY_SHOW_CLOCK)) : null;
                int saved = inUse(key, defaultIndex);
                String[] items = every;
                int current = saved;
                if (choices != null) {
                    items = new String[choices.length];
                    for (int i = 0; i < choices.length; i++) {
                        items[i] = every[choices[i]];
                        if (choices[i] == saved) current = i;
                    }
                }
                if (HomePicture.spotOf(key) == null) {
                    // nothing to see (a speed): a tap picks it, as in any list
                    mOpenDialog = new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                            .setTitle(titleRes)
                            .setSingleChoiceItems(PickerPreview.adapter(requireContext(), items, current,
                                    PickerPreview.kindFor(arrayRes), choices), current, new android.content.DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(android.content.DialogInterface dialog, int row) {
                                    dialog.dismiss();
                                    usePicked(value, arrayRes, key, defaultIndex, choices != null ? choices[row] : row);
                                }
                            })
                            .show();
                    return;
                }
                mOpenDialog = HomePicture.choose(requireActivity(), getString(titleRes), items, current, PickerPreview.kindFor(arrayRes), choices, key,
                        new HomePicture.Values() {
                            @Override
                            public java.util.Map<String, Object> of(int row) {
                                return java.util.Collections.<String, Object>singletonMap(key, choices != null ? choices[row] : row);
                            }
                        }, new HomePicture.Use() {
                            @Override
                            public void use(int row) {
                                usePicked(value, arrayRes, key, defaultIndex, choices != null ? choices[row] : row);
                            }
                        });
            }
        });
    }

    // keep a choice from a picker, and what comes with it (a permission it needs, icons to draw again)
    private void usePicked(TextView value, int arrayRes, String key, int defaultIndex, int which) {
        if (!isAdded()) {
            return;
        }
        mSettings.save(key, which);
        if (Settings.KEY_LETTER_PLACE.equals(key)) {
            // a style that does not exist in the new place shows as the nearest one that does
            showPickerValue(mLetterStyleValue, R.array.letter_styles, Settings.KEY_LETTER_STYLE, Settings.DEFAULT_LETTER_STYLE);
        }
        showPickerValue(value, arrayRes, key, defaultIndex);
        updateBottomBar();
        if (Settings.KEY_WEATHER.equals(key) && which != 0
                && !nickrout.lenslauncher.util.Weather.hasLocation(requireContext())) {
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION}, 43);
        }
        if (Settings.KEY_CLOCK_SUBTITLE.equals(key) && which == 4
                && !nickrout.lenslauncher.util.NextEvent.hasAccess(requireContext())) {
            requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR}, 41);
        }
        if (Settings.KEY_HALO_SOURCE.equals(key) && which == 1
                && !nickrout.lenslauncher.util.SystemUsage.hasAccess(requireContext())) {
            android.widget.Toast.makeText(requireContext(), R.string.halo_source_needs_access,
                    android.widget.Toast.LENGTH_LONG).show();
            startActivity(new android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS));
        }
        if (Settings.KEY_ICON_STYLE.equals(key)) {
            // icons are drawn once at load: reload them in the new style
            requireActivity().sendBroadcast(new android.content.Intent(getActivity(),
                    nickrout.lenslauncher.background.BroadcastReceivers.AppsUpdatedReceiver.class));
        }
        if (Settings.KEY_HALO_SOURCE.equals(key)) {
            nickrout.lenslauncher.util.ThumbReach.reset(requireContext());
            nickrout.lenslauncher.util.SystemUsage.refreshIfStale(requireContext(), true, null);
        }
    }

    // what home really shows, which can differ from the saved choice while another setting rules it out
    private int inUse(String key, int defaultIndex) {
        return Settings.KEY_LETTER_STYLE.equals(key) ? mSettings.letterStyle()
                : Settings.KEY_HOME_STYLE.equals(key) ? mSettings.homeStyle() : mSettings.getInt(key, defaultIndex);
    }

    private void showPickerValue(TextView value, int arrayRes, String key, int defaultIndex) {
        String[] items = getResources().getStringArray(arrayRes);
        int i = inUse(key, defaultIndex);
        value.setText(items[Math.max(0, Math.min(items.length - 1, i))]);
    }

    // Notification dots need Notification access, which only the user can grant: open that screen if missing.
    private void onNotificationDotsChanged(boolean on) {
        nickrout.lenslauncher.util.NotificationDots.INSTANCE.setEnabled(on);
        if (on && !nickrout.lenslauncher.util.NotificationDots.hasAccess(requireContext())) {
            android.widget.Toast.makeText(requireContext(), R.string.notification_dots_needs_access,
                    android.widget.Toast.LENGTH_LONG).show();
            startActivity(new android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        }
    }

    private void toast(int res) {
        android.widget.Toast.makeText(requireContext(), res, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void reloadEverything() {
        requireActivity().sendBroadcast(new android.content.Intent(getActivity(),
                nickrout.lenslauncher.background.BroadcastReceivers.AppsUpdatedReceiver.class));
    }

    // "Reset" next to each section title: that section's settings go back to their defaults
    private static final java.util.Map<Integer, String[]> SECTION_KEYS = new java.util.HashMap<>();
    static {
        SECTION_KEYS.put(R.string.settings_group_home, new String[]{Settings.KEY_HOME_STYLE, Settings.KEY_SHOW_CLOCK, Settings.KEY_CLOCK_SUBTITLE,
                Settings.KEY_SECOND_ZONE, Settings.KEY_APP_NAMES, Settings.KEY_FREE_MODE, Settings.KEY_TRAY_LETTERS, Settings.KEY_LETTER_SIZE, Settings.KEY_LETTER_PLACE, Settings.KEY_LETTER_STYLE, Settings.KEY_LETTER_COLOR, Settings.KEY_ICON_STYLE, Settings.KEY_USAGE_RINGS,
                Settings.KEY_HALO_SOURCE, Settings.KEY_HALO_STYLE, Settings.KEY_FAV_MARK, Settings.KEY_SHOW_NEW_APP_TAG, Settings.KEY_SUGGESTIONS, Settings.KEY_COOL_DOWN, Settings.KEY_NOTIFICATION_DOTS, Settings.KEY_PEEK,
                Settings.KEY_LAST_ROW, Settings.KEY_WEATHER, Settings.KEY_FOCUS_ROW_SIZE, Settings.KEY_FOCUS_ROW_COUNT, Settings.KEY_FOCUS_ROW_APPS, Settings.KEY_FOCUS_ROW_MODE});
        SECTION_KEYS.put(R.string.settings_group_lens, new String[]{Settings.KEY_SHOW_NAME_APP_HOVER,
                Settings.KEY_SHOW_TOUCH_SELECTION, Settings.KEY_VIBRATE_APP_HOVER, Settings.KEY_VIBRATE_APP_LAUNCH,
                Settings.KEY_HIGHLIGHT_COLOR, Settings.KEY_FLICK_CANCEL,
                // and the magnifier itself, so Reset here always brings back how it looked at first
                Settings.KEY_ICON_SIZE, Settings.KEY_DISTORTION_FACTOR, Settings.KEY_SCALE_FACTOR, Settings.KEY_ANIMATION_TIME});
        SECTION_KEYS.put(R.string.settings_group_one_hand, new String[]{Settings.KEY_BOTTOM_LAYOUT, Settings.KEY_MAGNIFIER_DOT,
                Settings.KEY_JOYSTICK, Settings.KEY_JOYSTICK_STYLE, Settings.KEY_JOYSTICK_SPEED, Settings.KEY_LEFT_HANDED,
                Settings.KEY_GESTURE_PAD, Settings.KEY_PAD_STYLE, Settings.KEY_PAD_HAPTICS, Settings.KEY_SPLIT_LINE, Settings.KEY_ZONE_DOT, Settings.KEY_CROSSHAIR, Settings.KEY_FLICK, Settings.KEY_FLICK_APPS, Settings.KEY_FLICK_THUMB, Settings.KEY_FLICK_USES, Settings.KEY_TAP_LAST, Settings.KEY_FAVOUR_USED, Settings.KEY_MAGNET, Settings.KEY_MAGNET_STRENGTH});
        SECTION_KEYS.put(R.string.settings_group_pad, new String[]{Settings.KEY_TODAY_CARD, Settings.KEY_CALENDAR_CARD});
        SECTION_KEYS.put(R.string.settings_group_focus, new String[]{Settings.KEY_FOCUS, Settings.KEY_FOCUS_START,
                Settings.KEY_FOCUS_END, Settings.KEY_FOCUS_APPS, Settings.KEY_FOCUS_STRENGTH, Settings.KEY_FOCUS_HIDE,
                Settings.KEY_FOCUS_BREAK_LEN, Settings.KEY_FOCUS_BREAKS});
        SECTION_KEYS.put(R.string.settings_group_limits, new String[]{Settings.KEY_DAILY_LIMITS});
        SECTION_KEYS.put(R.string.settings_group_app_list, new String[]{Settings.KEY_SEARCH_BOTTOM, Settings.KEY_AUTO_OPEN,
                Settings.KEY_RECENTS, Settings.KEY_NEW_APPS});
    }

    private void addSectionResets(View root) {
        if (!(root instanceof ViewGroup) || ((ViewGroup) root).getChildCount() == 0
                || !(((ViewGroup) root).getChildAt(0) instanceof ViewGroup)) {
            return;
        }
        ViewGroup column = (ViewGroup) ((ViewGroup) root).getChildAt(0);
        for (final java.util.Map.Entry<Integer, String[]> e : SECTION_KEYS.entrySet()) {
            final String title = getString(e.getKey());
            for (int i = 0; i < column.getChildCount(); i++) {
                View child = column.getChildAt(i);
                if (!(child instanceof TextView) || !title.contentEquals(((TextView) child).getText())) {
                    continue;
                }
                // wrap the section title in a row with a small "Reset" on the right
                TextView header = (TextView) child;
                android.widget.LinearLayout.LayoutParams lp = (android.widget.LinearLayout.LayoutParams) header.getLayoutParams();
                column.removeViewAt(i);
                android.widget.LinearLayout row = new android.widget.LinearLayout(requireContext());
                row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                android.widget.LinearLayout.LayoutParams rowLp = new android.widget.LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rowLp.setMargins(0, lp.topMargin, 0, lp.bottomMargin);
                android.widget.LinearLayout.LayoutParams hLp = new android.widget.LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                hLp.setMarginStart(lp.getMarginStart());
                row.addView(header, hLp);
                TextView reset = new TextView(requireContext());
                reset.setText(R.string.settings_reset_section);
                reset.setTextSize(12f);
                reset.setTextColor(header.getCurrentTextColor());
                int pad = (int) (12 * getResources().getDisplayMetrics().density);
                reset.setPadding(pad, pad / 2, pad + pad, pad / 2);
                reset.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(final View v) {
                        if ((e.getKey() == R.string.settings_group_focus && focusLocked()) || (e.getKey() == R.string.settings_group_limits
                                && !mFocusUnlocked && nickrout.lenslauncher.util.FocusHours.limitsLocked(mSettings))) {
                            askFocusCode(new Runnable() {
                                @Override
                                public void run() {
                                    v.performClick(); // unlocked now: ask about the reset as usual
                                }
                            });
                            return;
                        }
                        new androidx.appcompat.app.AlertDialog.Builder(requireActivity())
                                .setTitle(getString(R.string.settings_reset_section_title, title))
                                .setMessage(R.string.settings_reset_section_body)
                                .setPositiveButton(android.R.string.ok, new android.content.DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(android.content.DialogInterface dialog, int which) {
                                        for (String key : e.getValue()) {
                                            mSettings.remove(key);
                                        }
                                        assignValues();
                                        nickrout.lenslauncher.util.NotificationDots.INSTANCE.setEnabled(
                                                mSettings.getBoolean(Settings.KEY_NOTIFICATION_DOTS));
                                        nickrout.lenslauncher.util.PollexNotificationListener.peekChanged();
                                        if (e.getKey() == R.string.settings_group_home) {
                                            reloadEverything(); // icon style may have changed
                                        }
                                    }
                                })
                                .setNegativeButton(android.R.string.cancel, null)
                                .show();
                    }
                });
                row.addView(reset);
                column.addView(row, i, rowLp);
                break;
            }
        }
    }
}
