package nickrout.lenslauncher.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentStatePagerAdapter;
import androidx.viewpager.widget.ViewPager;
import androidx.appcompat.widget.Toolbar;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;

import com.afollestad.materialdialogs.MaterialDialog;
import com.afollestad.materialdialogs.color.ColorChooserDialog;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Observable;
import java.util.Observer;

import butterknife.BindView;
import butterknife.ButterKnife;
import butterknife.OnClick;
import nickrout.lenslauncher.R;
import nickrout.lenslauncher.background.NightModeObservable;
import nickrout.lenslauncher.model.App;
import nickrout.lenslauncher.util.AppSorter;
import nickrout.lenslauncher.AppsSingleton;
import nickrout.lenslauncher.background.BroadcastReceivers;
import nickrout.lenslauncher.util.IconPackManager;
import nickrout.lenslauncher.util.LauncherUtil;
import nickrout.lenslauncher.background.LoadedObservable;
import nickrout.lenslauncher.util.NightModeUtil;
import nickrout.lenslauncher.util.Settings;

/**
 * Created by nicholasrout on 2016/06/07.
 */
public class SettingsActivity extends BaseActivity
        implements Observer, ColorChooserDialog.ColorCallback {

    public static final String EXTRA_PAGE = "page";


    private static final String TAG = "SettingsActivity";

    private static final String COLOR_TAG_BACKGROUND = "BackgroundColor";
    private static final String COLOR_TAG_HIGHLIGHT = "HighlightColor";


    @BindView(R.id.toolbar)
    Toolbar mToolbar;

    @BindView(R.id.tabs)
    TabLayout mTabLayout;

    @BindView(R.id.viewpager)
    ViewPager mViewPager;

    @BindView(R.id.fab_sort)
    FloatingActionButton mSortFab;

    @OnClick(R.id.fab_sort)
    public void onSortClicked() {
        showSortTypeDialog();
    }

    private FragmentPagerAdapter mPagerAdapter;

    private ArrayList<App> mApps;
    private MaterialDialog mSortTypeDialog;
    private MaterialDialog mIconPackDialog;
    private MaterialDialog mNightModeDialog;
    private MaterialDialog mBackgroundDialog;
    private ColorChooserDialog mBackgroundColorDialog;
    private ColorChooserDialog mHighlightColorDialog;

    public interface AppsInterface {
        void onDefaultsReset();
        void onAppsUpdated(ArrayList<App> apps);
    }
    private AppsInterface mAppsInterface;
    public void setAppsInterface(AppsInterface appsInterface) {
        mAppsInterface = appsInterface;
    }

    public interface SettingsInterface {
        void onDefaultsReset();
        void onValuesUpdated();
    }
    // the Home and Controls tabs are two SettingsFragments: both hear about changes
    private final java.util.List<SettingsInterface> mSettingsListeners = new java.util.ArrayList<>();
    private final SettingsInterface mSettingsInterface = new SettingsInterface() {
        @Override
        public void onDefaultsReset() {
            for (SettingsInterface s : new java.util.ArrayList<>(mSettingsListeners)) {
                s.onDefaultsReset();
            }
        }

        @Override
        public void onValuesUpdated() {
            for (SettingsInterface s : new java.util.ArrayList<>(mSettingsListeners)) {
                s.onValuesUpdated();
            }
        }
    };
    public void setSettingsInterface(SettingsInterface settingsInterface) {
        if (!mSettingsListeners.contains(settingsInterface)) {
            mSettingsListeners.add(settingsInterface);
        }
    }

    public void removeSettingsInterface(SettingsInterface settingsInterface) {
        mSettingsListeners.remove(settingsInterface);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        ButterKnife.bind(this);
        mSortFab.hide();
        setSupportActionBar(mToolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayShowTitleEnabled(false); // the large title below says it
        }
        mPagerAdapter = new FragmentPagerAdapter(getSupportFragmentManager(), SettingsActivity.this);
        mViewPager.setAdapter(mPagerAdapter);
        mTabLayout.setupWithViewPager(mViewPager);
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finish(); // keeps the fade-out; predictive back skips onBackPressed on Android 16
            }
        });
        setupSearch();
        mViewPager.setCurrentItem(getIntent().getIntExtra(EXTRA_PAGE, 0), false);
        mViewPager.addOnPageChangeListener(new ViewPager.OnPageChangeListener() {
            @Override
            public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
            }

            @Override
            public void onPageSelected(int position) {
                switch (position) {
                    default: // the Apps tab has its own order control now; the floating button stays hidden
                        mSortFab.hide();
                        break;
                }
            }

            @Override
            public void onPageScrollStateChanged(int state) {
            }
        });
        mApps = AppsSingleton.getInstance().getApps();
        LoadedObservable.getInstance().addObserver(this);
        NightModeObservable.getInstance().addObserver(this);
    }

    // ---- search: type, tap a result, land on the setting (it flashes once)
    private java.util.List<SettingsSearch.Hit> mHits = new java.util.ArrayList<>();
    private String mQuery = "";

    private void setupSearch() {
        final android.widget.EditText field = findViewById(R.id.settings_search);
        final android.widget.ListView results = findViewById(R.id.settings_search_results);
        final android.widget.BaseAdapter adapter = new android.widget.BaseAdapter() {
            @Override
            public int getCount() {
                return mHits.size();
            }

            @Override
            public Object getItem(int position) {
                return mHits.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public android.view.View getView(int position, android.view.View convert, android.view.ViewGroup parent) {
                return SettingsSearch.INSTANCE.row(SettingsActivity.this, mHits.get(position), mQuery, convert);
            }
        };
        results.setAdapter(adapter);
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                mQuery = s.toString();
                mHits = SettingsSearch.INSTANCE.search(SettingsActivity.this, mQuery);
                adapter.notifyDataSetChanged();
                boolean searching = mQuery.trim().length() > 0;
                results.setVisibility(searching ? android.view.View.VISIBLE : android.view.View.GONE);
                mViewPager.setVisibility(searching ? android.view.View.INVISIBLE : android.view.View.VISIBLE);
            }
        });
        results.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, android.view.View view, int position, long id) {
                final SettingsSearch.Hit hit = mHits.get(position);
                field.setText("");
                field.clearFocus();
                android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                        getSystemService(INPUT_METHOD_SERVICE);
                imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
                mViewPager.setCurrentItem(hit.getPage(), true);
                mViewPager.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        revealHit(hit);
                    }
                }, 380); // after the page has slid in
            }
        });
    }

    private void revealHit(SettingsSearch.Hit hit) {
        for (androidx.fragment.app.Fragment f : getSupportFragmentManager().getFragments()) {
            boolean match = f instanceof SettingsFragment && ((SettingsFragment) f).getPage() == hit.getPage();
            if (match && f.getView() != null) {
                if (!SettingsSearch.reveal(f.getView(), hit)) {
                    android.widget.Toast.makeText(this, R.string.settings_search_hidden, android.widget.Toast.LENGTH_SHORT).show();
                }
                return;
            }
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        MenuInflater inflater = getMenuInflater();
        inflater.inflate(R.menu.menu_settings, menu);
        // the icon is a white png: tint it with the page ink so it shows on the light page too
        MenuItem apps = menu.findItem(R.id.menu_item_show_apps);
        if (apps != null && apps.getIcon() != null) {
            android.graphics.drawable.Drawable icon = apps.getIcon().mutate();
            icon.setColorFilter(androidx.core.content.ContextCompat.getColor(this, R.color.toolbarInk),
                    android.graphics.PorterDuff.Mode.SRC_IN);
            apps.setIcon(icon);
        }
        if (mToolbar.getOverflowIcon() != null) {
            mToolbar.getOverflowIcon().mutate().setColorFilter(androidx.core.content.ContextCompat.getColor(this, R.color.toolbarInk),
                    android.graphics.PorterDuff.Mode.SRC_IN);
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case R.id.menu_item_show_apps:
                if (LauncherUtil.isLauncherDefault(getApplication())) {
                    Intent homeIntent = new Intent(Intent.ACTION_MAIN);
                    homeIntent.addCategory(Intent.CATEGORY_HOME);
                    startActivity(homeIntent);
                } else {
                    Intent homeIntent = new Intent(SettingsActivity.this, HomeActivity.class);
                    startActivity(homeIntent);
                }
                overridePendingTransition(R.anim.fade_in, R.anim.fade_out);
                return true;
            case R.id.menu_item_about:
                Intent aboutIntent = new Intent(SettingsActivity.this, AboutActivity.class);
                startActivity(aboutIntent);
                overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right);
                return true;
            case R.id.menu_item_reset_default_settings:
                if (mViewPager.getCurrentItem() == 2) {
                    if (mAppsInterface != null) {
                        mAppsInterface.onDefaultsReset();
                    }
                } else {
                    mSettingsInterface.onDefaultsReset();
                }
                Snackbar.make(mToolbar, getString(R.string.snackbar_reset_successful), Snackbar.LENGTH_LONG).show();
                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    @Override
    public void update(Observable observable, Object data) {
        if (observable instanceof LoadedObservable) {
            mApps = AppsSingleton.getInstance().getApps();
            if (mAppsInterface != null) {
                mAppsInterface.onAppsUpdated(mApps);
            }
        } else if (observable instanceof NightModeObservable) {
            updateNightMode();
        }
    }

    private void sendUpdateAppsBroadcast() {
        Intent refreshAppsIntent = new Intent(SettingsActivity.this, BroadcastReceivers.AppsUpdatedReceiver.class);
        sendBroadcast(refreshAppsIntent);
    }

    private void sendEditAppsBroadcast() {
        Intent editAppsIntent = new Intent(SettingsActivity.this, BroadcastReceivers.AppsEditedReceiver.class);
        sendBroadcast(editAppsIntent);
    }

    private void sendBackgroundChangedBroadcast() {
        Intent changeBackgroundIntent = new Intent(SettingsActivity.this, BroadcastReceivers.BackgroundChangedReceiver.class);
        sendBroadcast(changeBackgroundIntent);
    }

    public void sendNightModeBroadcast() {
        Intent nightModeIntent = new Intent(SettingsActivity.this, BroadcastReceivers.NightModeReceiver.class);
        sendBroadcast(nightModeIntent);
    }

    public void showSortTypeDialog() {
        final List<AppSorter.SortType> sortTypes = new ArrayList<>(EnumSet.allOf(AppSorter.SortType.class));
        final List<String> sortTypeStrings = new ArrayList<>();
        for (int i = 0; i < sortTypes.size(); i++) {
            sortTypeStrings.add(getApplicationContext().getString(sortTypes.get(i).getDisplayNameResId()));
        }
        AppSorter.SortType selectedSortType = mSettings.getSortType();
        int selectedIndex = sortTypes.indexOf(selectedSortType);
        mSortTypeDialog = new MaterialDialog.Builder(SettingsActivity.this)
                .title(R.string.setting_sort_apps)
                .items(sortTypeStrings)
                .alwaysCallSingleChoiceCallback()
                .itemsCallbackSingleChoice(selectedIndex, new MaterialDialog.ListCallbackSingleChoice() {
                    @Override
                    public boolean onSelection(MaterialDialog dialog, View view, int which, CharSequence text) {
                        mSettings.save(sortTypes.get(which));
                        sendEditAppsBroadcast();
                        return true;
                    }
                })
                .show();
    }

    public void showIconPackDialog() {
        final ArrayList<IconPackManager.IconPack> availableIconPacks =
                new IconPackManager().getAvailableIconPacksWithIcons(true, getApplication());
        final ArrayList<String> iconPackNames = new ArrayList<>();
        iconPackNames.add(getString(R.string.setting_default_icon_pack));
        for (int i = 0; i < availableIconPacks.size(); i++) {
            if (iconPackNames.size() > 0 && !iconPackNames.contains(availableIconPacks.get(i).mName)) {
                iconPackNames.add(availableIconPacks.get(i).mName);
            }
        }
        String selectedPackageName = mSettings.getString(Settings.KEY_ICON_PACK_LABEL_NAME);
        int selectedIndex = iconPackNames.indexOf(selectedPackageName);
        mIconPackDialog = new MaterialDialog.Builder(SettingsActivity.this)
                .title(R.string.setting_icon_pack)
                .items(iconPackNames)
                .alwaysCallSingleChoiceCallback()
                .itemsCallbackSingleChoice(selectedIndex, new MaterialDialog.ListCallbackSingleChoice() {
                    @Override
                    public boolean onSelection(MaterialDialog dialog, View view, int which, CharSequence text) {
                        mSettings.save(Settings.KEY_ICON_PACK_LABEL_NAME, iconPackNames.get(which));
                        if (mSettingsInterface != null) {
                            mSettingsInterface.onValuesUpdated();
                        }
                        sendUpdateAppsBroadcast();
                        return true;
                    }
                })
                .show();
    }

    public void showHomeLauncherChooser() {
        LauncherUtil.resetPreferredLauncherAndOpenChooser(getApplicationContext());
    }

    public void showNightModeChooser() {
        String[] availableNightModes = getResources().getStringArray(R.array.night_modes);
        final ArrayList<String> nightModes = new ArrayList<>();
        for (int i = 0; i < availableNightModes.length; i++) {
            nightModes.add(availableNightModes[i]);
        }
        String selectedNightMode = NightModeUtil.getNightModeDisplayName(mSettings.getNightMode());
        int selectedIndex = nightModes.indexOf(selectedNightMode);
        mNightModeDialog = new MaterialDialog.Builder(SettingsActivity.this)
                .title(R.string.setting_night_mode)
                .items(R.array.night_modes)
                .alwaysCallSingleChoiceCallback()
                .itemsCallbackSingleChoice(selectedIndex, new MaterialDialog.ListCallbackSingleChoice() {
                    @Override
                    public boolean onSelection(MaterialDialog dialog, View view, int which, CharSequence text) {
                        String selection = nightModes.get(which);
                        mSettings.save(Settings.KEY_NIGHT_MODE, NightModeUtil.getNightModeFromDisplayName(selection));
                        sendNightModeBroadcast();
                        if (mSettingsInterface != null) {
                            mSettingsInterface.onValuesUpdated();
                        }
                        dismissBackgroundDialog();
                        return true;
                    }
                })
                .show();
    }

    public void showBackgroundDialog() {
        String[] availableBackgrounds = getResources().getStringArray(R.array.backgrounds);
        final ArrayList<String> backgroundNames = new ArrayList<>();
        for (int i = 0; i < availableBackgrounds.length; i++) {
            backgroundNames.add(availableBackgrounds[i]);
        }
        String selectedBackground = mSettings.getString(Settings.KEY_BACKGROUND);
        int selectedIndex = backgroundNames.indexOf(selectedBackground);
        mBackgroundDialog = new MaterialDialog.Builder(SettingsActivity.this)
                .title(R.string.setting_background)
                .items(R.array.backgrounds)
                .alwaysCallSingleChoiceCallback()
                .itemsCallbackSingleChoice(selectedIndex, new MaterialDialog.ListCallbackSingleChoice() {
                    @Override
                    public boolean onSelection(MaterialDialog dialog, View view, int which, CharSequence text) {
                        String selection = backgroundNames.get(which);
                        if (selection.equals("Wallpaper")) {
                            mSettings.save(Settings.KEY_BACKGROUND, selection);
                            sendBackgroundChangedBroadcast();
                            if (mSettingsInterface != null) {
                                mSettingsInterface.onValuesUpdated();
                            }
                            dismissBackgroundDialog();
                            showWallpaperPicker();
                        } else if (selection.equals("Color")) {
                            dismissBackgroundDialog();
                            showBackgroundColorDialog();
                        }
                        return true;
                    }
                })
                .show();
    }

    public void showWallpaperPicker() {
        Intent intent = new Intent(Intent.ACTION_SET_WALLPAPER);
        startActivity(Intent.createChooser(intent, "Select Wallpaper"));
    }

    public void showBackgroundColorDialog() {
        mBackgroundColorDialog = new ColorChooserDialog.Builder(this, R.string.setting_background_color)
                .titleSub(R.string.setting_background_color)
                .accentMode(false)
                .doneButton(com.afollestad.materialdialogs.commons.R.string.md_done_label)
                .cancelButton(com.afollestad.materialdialogs.commons.R.string.md_cancel_label)
                .backButton(com.afollestad.materialdialogs.commons.R.string.md_back_label)
                .preselect(Color.parseColor(mSettings.getString(Settings.KEY_BACKGROUND_COLOR)))
                .dynamicButtonColor(false)
                .allowUserColorInputAlpha(false)
                .tag(COLOR_TAG_BACKGROUND)
                .show(this);
    }

    public void showHighlightColorDialog() {
        // a few calm tones that fit the graphite look, never a full colour wheel
        final String[] names = getResources().getStringArray(R.array.accent_names);
        final String[] colors = getResources().getStringArray(R.array.accent_colors);
        String current = mSettings.getString(Settings.KEY_HIGHLIGHT_COLOR);
        int selected = 0;
        for (int i = 0; i < colors.length; i++) {
            if (colors[i].equalsIgnoreCase(current)) {
                selected = i;
            }
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.setting_highlight_color)
                .setSingleChoiceItems(names, selected, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        mSettings.save(Settings.KEY_HIGHLIGHT_COLOR, colors[which]);
                        if (mSettingsInterface != null) {
                            mSettingsInterface.onValuesUpdated();
                        }
                        dialog.dismiss();
                    }
                })
                .show();
    }

    @SuppressWarnings("unused")
    private void showHighlightColorWheel() {
        mHighlightColorDialog = new ColorChooserDialog.Builder(this, R.string.setting_highlight_color)
                .titleSub(R.string.setting_highlight_color)
                .accentMode(true)
                .doneButton(com.afollestad.materialdialogs.commons.R.string.md_done_label)
                .cancelButton(com.afollestad.materialdialogs.commons.R.string.md_cancel_label)
                .backButton(com.afollestad.materialdialogs.commons.R.string.md_back_label)
                .preselect(Color.parseColor(mSettings.getString(Settings.KEY_HIGHLIGHT_COLOR)))
                .dynamicButtonColor(false)
                .allowUserColorInputAlpha(false)
                .tag(COLOR_TAG_HIGHLIGHT)
                .show(this);
    }

    @Override
    public void onColorSelection(@NonNull ColorChooserDialog dialog, @ColorInt int selectedColor) {
        String hexColor = String.format("#%06X", selectedColor);
        if (dialog.tag().equals(COLOR_TAG_BACKGROUND)) {
            mSettings.save(Settings.KEY_BACKGROUND, "Color");
            mSettings.save(Settings.KEY_BACKGROUND_COLOR, hexColor);
            sendBackgroundChangedBroadcast();
        } else if (dialog.tag().equals(COLOR_TAG_HIGHLIGHT)) {
            mSettings.save(Settings.KEY_HIGHLIGHT_COLOR, hexColor);
        }
        if (mSettingsInterface != null) {
            mSettingsInterface.onValuesUpdated();
        }
    }

    @Override
    public void onColorChooserDismissed(@NonNull ColorChooserDialog dialog) {
    }

    private void dismissSortTypeDialog() {
        if (mSortTypeDialog != null && mSortTypeDialog.isShowing()) {
            mSortTypeDialog.dismiss();
        }
    }

    private void dismissIconPackDialog() {
        if (mIconPackDialog != null && mIconPackDialog.isShowing()) {
            mIconPackDialog.dismiss();
        }
    }

    private void dismissNightModeDialog() {
        if (mNightModeDialog != null && mNightModeDialog.isShowing()) {
            mNightModeDialog.dismiss();
        }
    }

    private void dismissBackgroundDialog() {
        if (mBackgroundDialog != null && mBackgroundDialog.isShowing()) {
            mBackgroundDialog.dismiss();
        }
    }

    private void dismissAllDialogs() {
        dismissSortTypeDialog();
        dismissIconPackDialog();
        dismissNightModeDialog();
        dismissBackgroundDialog();
        // Color dialogs do not need to be dismissed
    }

    @Override
    protected void onDestroy() {
        dismissAllDialogs();
        LoadedObservable.getInstance().deleteObserver(this);
        nickrout.lenslauncher.background.NightModeObservable.getInstance().deleteObserver(this);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        finish();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.fade_in, R.anim.fade_out);
    }

    private class FragmentPagerAdapter extends FragmentStatePagerAdapter {

        private static final int NUM_PAGES = 3;

        private Context mContext;

        public FragmentPagerAdapter(FragmentManager fragmentManager, Context context) {
            super(fragmentManager);
            mContext = context;
        }

        @Override
        public Fragment getItem(int position) {
            switch (position) {
                case 0:
                    return SettingsFragment.newInstance(SettingsFragment.PAGE_HOME);
                case 1:
                    return SettingsFragment.newInstance(SettingsFragment.PAGE_CONTROLS);
                case 2:
                    return AppsFragment.newInstance();
            }
            return new Fragment();
        }

        @Override
        public int getCount() {
            return NUM_PAGES;
        }

        @Override
        public CharSequence getPageTitle(int position) {
            switch (position) {
                case 0:
                    return mContext.getResources().getString(R.string.tab_home);
                case 1:
                    return mContext.getResources().getString(R.string.tab_controls);
                case 2:
                    return mContext.getResources().getString(R.string.tab_apps);
            }
            return super.getPageTitle(position);
        }
    }
}
