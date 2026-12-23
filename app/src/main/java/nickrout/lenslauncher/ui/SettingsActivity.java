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
    private androidx.appcompat.app.AlertDialog mDialog; // the picker that is open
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
        mViewPager.setOffscreenPageLimit(2); // all three stay: search reads what each setting is on now from its page
        mViewPager.setAdapter(mPagerAdapter);
        mTabLayout.setupWithViewPager(mViewPager);
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finish(); // keeps the fade-out; predictive back skips onBackPressed on Android 16
            }
        });
        setupSearch();
        // where you left it, unless something asked for a page
        final int startTab = getIntent().getIntExtra(EXTRA_PAGE, nickrout.lenslauncher.util.SettingsPlace.tab(this, FragmentPagerAdapter.NUM_PAGES));
        // only once the pager has been laid out: started on a later page it loses count, and the first page then comes up empty
        mViewPager.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                mViewPager.getViewTreeObserver().removeOnPreDrawListener(this);
                if (mViewPager.getCurrentItem() == startTab) {
                    return true;
                }
                mViewPager.setCurrentItem(startTab, false);
                return false; // draw the right page first
            }
        });
        if (startTab != SettingsSearch.PAGE_APPS && nickrout.lenslauncher.util.SettingsPlace.down(this, startTab) > 0) {
            ((com.google.android.material.appbar.AppBarLayout) findViewById(R.id.appbar)).setExpanded(false, false); // the title had scrolled away
        }
        mViewPager.addOnPageChangeListener(new ViewPager.OnPageChangeListener() {
            @Override
            public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
            }

            @Override
            public void onPageSelected(int position) {
                showHomePicture();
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

    // ---- your home, drawn by home itself, above the settings: every switch, slider and colour shows what it did at once
    private final android.util.SparseArray<android.view.View> mPictureCards = new android.util.SparseArray<>(); // by page
    private String mPictureKey = Settings.KEY_HOME_STYLE; // the look changed last: the close-up shows that part
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener mLookChanged =
            new android.content.SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(android.content.SharedPreferences prefs, String key) {
                    if (key != null && HomePicture.spotOf(key) != null) {
                        mPictureKey = key;
                        redrawHomePicture(220L); // after the switch has finished sliding
                    }
                }
            };

    /** The picture at the top of the Home or Controls page ([page]), made by that page. */
    void addHomePicture(int page, android.view.View card) {
        HomePictureView picture = card.findViewById(R.id.home_picture);
        picture.setPictureHeight((int) (156 * getResources().getDisplayMetrics().density));
        picture.setSteady(true);
        card.findViewById(R.id.home_picture_fold).setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                nickrout.lenslauncher.util.SettingsPlace.savePictureOpen(SettingsActivity.this,
                        !nickrout.lenslauncher.util.SettingsPlace.pictureOpen(SettingsActivity.this));
                showHomePicture();
            }
        });
        mPictureCards.put(page, card);
        showHomePicture();
    }

    void removeHomePicture(int page) {
        mPictureCards.remove(page);
    }

    // not on a screen too short to share (landscape), nor when home is not running to be drawn
    private void showHomePicture() {
        boolean there = getResources().getConfiguration().screenHeightDp >= 560 && HomeActivity.pictureWidth(100) > 0;
        boolean open = nickrout.lenslauncher.util.SettingsPlace.pictureOpen(this);
        for (int i = 0; i < mPictureCards.size(); i++) {
            android.view.View card = mPictureCards.valueAt(i);
            card.setVisibility(there ? android.view.View.VISIBLE : android.view.View.GONE);
            card.findViewById(R.id.home_picture).setVisibility(there && open ? android.view.View.VISIBLE : android.view.View.GONE);
            ((android.widget.TextView) card.findViewById(R.id.home_picture_fold_text)).setText(open ? R.string.preview_hide : R.string.preview_show);
        }
        redrawHomePicture(60L);
    }

    // only the page you are on: the other one is drawn when you go there
    private void redrawHomePicture(long delay) {
        android.view.View card = mPictureCards.get(mViewPager.getCurrentItem());
        if (card != null && card.getVisibility() == android.view.View.VISIBLE && nickrout.lenslauncher.util.SettingsPlace.pictureOpen(this)) {
            ((HomePictureView) card.findViewById(R.id.home_picture)).show(java.util.Collections.<String, Object>emptyMap(), mPictureKey, delay);
        }
    }

    // ---- a photo as wallpaper: the system photo picker (no storage permission), then home stands still with it behind
    private final androidx.activity.result.ActivityResultLauncher<androidx.activity.result.PickVisualMediaRequest> mPickWallpaper =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
                    new androidx.activity.result.ActivityResultCallback<android.net.Uri>() {
                        @Override
                        public void onActivityResult(android.net.Uri uri) {
                            if (uri == null) return;
                            Intent home = new Intent(SettingsActivity.this, HomeActivity.class)
                                    .putExtra(HomeActivity.EXTRA_WALLPAPER_PREVIEW, uri)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            home.setClipData(android.content.ClipData.newRawUri("", uri));
                            startActivity(home);
                        }
                    });

    void pickWallpaperPhoto() {
        mPickWallpaper.launch(new androidx.activity.result.PickVisualMediaRequest.Builder()
                .setMediaType(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
    }

    @Override
    protected void onResume() {
        super.onResume();
        android.preference.PreferenceManager.getDefaultSharedPreferences(this).registerOnSharedPreferenceChangeListener(mLookChanged);
        showHomePicture(); // home may have changed, or be there now
    }

    @Override
    protected void onPause() {
        android.preference.PreferenceManager.getDefaultSharedPreferences(this).unregisterOnSharedPreferenceChangeListener(mLookChanged);
        nickrout.lenslauncher.util.SettingsPlace.saveTab(this, mViewPager.getCurrentItem());
        super.onPause();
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
                return mHits.isEmpty() && mQuery.trim().length() > 0 ? 1 : mHits.size(); // one line that says so when nothing fits
            }

            @Override
            public Object getItem(int position) {
                return mHits.isEmpty() ? null : mHits.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public android.view.View getView(int position, android.view.View convert, android.view.ViewGroup parent) {
                if (mHits.isEmpty()) {
                    android.widget.TextView none = new android.widget.TextView(SettingsActivity.this);
                    float d = getResources().getDisplayMetrics().density;
                    none.setPadding((int) (20 * d), (int) (20 * d), (int) (20 * d), (int) (20 * d));
                    none.setText(R.string.search_none);
                    none.setTextSize(15);
                    none.setTextColor(androidx.core.content.ContextCompat.getColor(SettingsActivity.this, R.color.panelMute));
                    return none;
                }
                SettingsSearch.Hit hit = mHits.get(position);
                return SettingsSearch.INSTANCE.row(SettingsActivity.this, hit, mQuery, SettingsSearch.valueOf(pageView(hit.getPage()), hit),
                        convert instanceof android.widget.LinearLayout ? convert : null);
            }

            @Override
            public boolean isEnabled(int position) {
                return !mHits.isEmpty();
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
                showHomePicture();
                results.setVisibility(searching ? android.view.View.VISIBLE : android.view.View.GONE);
                mViewPager.setVisibility(searching ? android.view.View.INVISIBLE : android.view.View.VISIBLE);
            }
        });
        results.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, android.view.View view, int position, long id) {
                final SettingsSearch.Hit hit = mHits.get(position);
                SettingsSearch.picked(SettingsActivity.this, hit, mQuery);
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

    private android.view.View pageView(int page) {
        for (androidx.fragment.app.Fragment f : getSupportFragmentManager().getFragments()) {
            if (f instanceof SettingsFragment && ((SettingsFragment) f).getPage() == page) return f.getView();
        }
        return null;
    }

    private void revealHit(SettingsSearch.Hit hit) {
        if (hit.getPage() == SettingsSearch.PAGE_APPS) {
            return; // the Apps tab opens with its order and Hidden buttons on top
        }
        for (androidx.fragment.app.Fragment f : getSupportFragmentManager().getFragments()) {
            boolean match = f instanceof SettingsFragment && ((SettingsFragment) f).getPage() == hit.getPage();
            if (match && f.getView() != null) {
                if (!SettingsSearch.reveal(f.getView(), hit)) {
                    nickrout.lenslauncher.util.AppSorter.SortType sort = new Settings(this).getSortType();
                    boolean byName = sort == AppSorter.SortType.LABEL_ASCENDING || sort == AppSorter.SortType.LABEL_DESCENDING;
                    if (!byName && !new Settings(this).getBoolean(Settings.KEY_FREE_MODE)
                            && (hit.getKey().startsWith("setting_letter") || hit.getKey().equals("setting_tray_letters"))) {
                        mViewPager.setCurrentItem(SettingsSearch.PAGE_APPS, true); // letters go with an order by name
                        android.widget.Toast.makeText(this, R.string.settings_search_letters_sort, android.widget.Toast.LENGTH_LONG).show();
                        return;
                    }
                    String first = SettingsSearch.revealOpener(this, f.getView(), hit);
                    android.widget.Toast.makeText(this, first == null ? getString(R.string.settings_search_hidden)
                            : getString(R.string.settings_search_change_first, hit.getTitle(), first), android.widget.Toast.LENGTH_LONG).show();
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
            redrawHomePicture(300L); // home takes the new icons first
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
        String[] names = new String[sortTypes.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = getString(sortTypes.get(i).getDisplayNameResId());
        }
        mDialog = HomePicture.choose(this, getString(R.string.setting_sort_apps), names, sortTypes.indexOf(mSettings.getSortType()),
                PickerPreview.Kind.NONE, null, Settings.KEY_SORT_TYPE, new HomePicture.Values() {
                    @Override
                    public java.util.Map<String, Object> of(int which) {
                        return one(Settings.KEY_SORT_TYPE, sortTypes.get(which).ordinal());
                    }
                }, new HomePicture.Use() {
                    @Override
                    public void use(int which) {
                        mSettings.save(sortTypes.get(which));
                        sendEditAppsBroadcast();
                    }
                });
    }

    private static java.util.Map<String, Object> one(String key, Object value) {
        return java.util.Collections.singletonMap(key, value);
    }

    public void showIconPackDialog() {
        final ArrayList<IconPackManager.IconPack> availableIconPacks =
                new IconPackManager().getAvailableIconPacksWithIcons(true, getApplication());
        final ArrayList<String> iconPackNames = new ArrayList<>();
        iconPackNames.add(getString(R.string.setting_default_icon_pack));
        for (int i = 0; i < availableIconPacks.size(); i++) {
            if (!iconPackNames.contains(availableIconPacks.get(i).mName)) {
                iconPackNames.add(availableIconPacks.get(i).mName);
            }
        }
        mDialog = HomePicture.choose(this, getString(R.string.setting_icon_pack), iconPackNames.toArray(new String[0]),
                iconPackNames.indexOf(mSettings.getString(Settings.KEY_ICON_PACK_LABEL_NAME)),
                PickerPreview.Kind.NONE, null, Settings.KEY_ICON_PACK_LABEL_NAME, new HomePicture.Values() {
                    @Override
                    public java.util.Map<String, Object> of(int which) {
                        return one(Settings.KEY_ICON_PACK_LABEL_NAME, iconPackNames.get(which));
                    }
                }, new HomePicture.Use() {
                    @Override
                    public void use(int which) {
                        mSettings.save(Settings.KEY_ICON_PACK_LABEL_NAME, iconPackNames.get(which));
                        valuesUpdated();
                        sendUpdateAppsBroadcast();
                    }
                });
    }

    private void valuesUpdated() {
        if (mSettingsInterface != null) {
            mSettingsInterface.onValuesUpdated();
        }
    }

    public void showHomeLauncherChooser() {
        LauncherUtil.resetPreferredLauncherAndOpenChooser(getApplicationContext());
    }

    public void showNightModeChooser() {
        final String[] names = getResources().getStringArray(R.array.night_modes);
        mDialog = HomePicture.choose(this, getString(R.string.setting_night_mode), names,
                java.util.Arrays.asList(names).indexOf(NightModeUtil.getNightModeDisplayName(mSettings.getNightMode())),
                PickerPreview.Kind.NONE, null, Settings.KEY_NIGHT_MODE, new HomePicture.Values() {
                    @Override
                    public java.util.Map<String, Object> of(int which) {
                        return one(Settings.KEY_NIGHT_MODE, NightModeUtil.getNightModeFromDisplayName(names[which]));
                    }
                }, new HomePicture.Use() {
                    @Override
                    public void use(int which) {
                        mSettings.save(Settings.KEY_NIGHT_MODE, NightModeUtil.getNightModeFromDisplayName(names[which]));
                        sendNightModeBroadcast();
                        valuesUpdated();
                    }
                });
    }

    public void showBackgroundDialog() {
        final String[] names = getResources().getStringArray(R.array.backgrounds);
        mDialog = HomePicture.choose(this, getString(R.string.setting_background), names,
                java.util.Arrays.asList(names).indexOf(mSettings.getString(Settings.KEY_BACKGROUND)),
                PickerPreview.Kind.NONE, null, Settings.KEY_BACKGROUND, new HomePicture.Values() {
                    @Override
                    public java.util.Map<String, Object> of(int which) {
                        return one(Settings.KEY_BACKGROUND, names[which]);
                    }
                }, new HomePicture.Use() {
                    @Override
                    public void use(int which) {
                        if (names[which].equals("Color")) {
                            showBackgroundColorDialog();
                            return;
                        }
                        mSettings.save(Settings.KEY_BACKGROUND, names[which]);
                        sendBackgroundChangedBroadcast();
                        valuesUpdated();
                        showWallpaperPicker();
                    }
                });
    }

    // the colour from the wheel, on your home, before it is kept
    private void showNewBackground(final String hexColor) {
        mDialog = HomePicture.choose(this, getString(R.string.setting_background_color),
                new String[]{getString(R.string.preview_new_background), getString(R.string.preview_old_background)}, 0,
                PickerPreview.Kind.NONE, null, Settings.KEY_BACKGROUND_COLOR, new HomePicture.Values() {
                    @Override
                    public java.util.Map<String, Object> of(int which) {
                        java.util.Map<String, Object> m = new java.util.HashMap<>();
                        if (which == 0) {
                            m.put(Settings.KEY_BACKGROUND, "Color");
                            m.put(Settings.KEY_BACKGROUND_COLOR, hexColor);
                        }
                        return m;
                    }
                }, new HomePicture.Use() {
                    @Override
                    public void use(int which) {
                        if (which == 0) {
                            mSettings.save(Settings.KEY_BACKGROUND, "Color");
                            mSettings.save(Settings.KEY_BACKGROUND_COLOR, hexColor);
                            sendBackgroundChangedBroadcast();
                            valuesUpdated();
                        }
                    }
                });
    }

    public void showWallpaperPicker() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.wallpaper_which)
                .setItems(R.array.wallpaper_ways, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) {
                        if (which == 0) {
                            pickWallpaperPhoto();
                        } else if (which == 1) {
                            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SET_WALLPAPER), getString(R.string.wallpaper_which)));
                        } // else the one there is stays
                    }
                })
                .show();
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
        mDialog = HomePicture.choose(this, getString(R.string.setting_highlight_color), names, selected,
                PickerPreview.Kind.NONE, null, Settings.KEY_HIGHLIGHT_COLOR, new HomePicture.Values() {
                    @Override
                    public java.util.Map<String, Object> of(int which) {
                        return one(Settings.KEY_HIGHLIGHT_COLOR, colors[which]);
                    }
                }, new HomePicture.Use() {
                    @Override
                    public void use(int which) {
                        mSettings.save(Settings.KEY_HIGHLIGHT_COLOR, colors[which]);
                        valuesUpdated();
                    }
                });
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
            showNewBackground(hexColor);
            return;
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

    private void dismissAllDialogs() {
        if (mDialog != null && mDialog.isShowing()) {
            mDialog.dismiss();
        }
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
