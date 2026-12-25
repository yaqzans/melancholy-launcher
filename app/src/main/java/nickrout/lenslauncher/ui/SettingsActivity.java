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
        BarCover.on((android.view.ViewGroup) findViewById(R.id.main_content), androidx.core.content.ContextCompat.getColor(this, R.color.settingsBg));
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
        nickrout.lenslauncher.util.Changes.look(this); // what is saved now: anything different later is a change
        setupSearch();
        openAsked(getIntent());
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
    private final long mOpenedAt = android.os.SystemClock.uptimeMillis();
    private String mPictureKey = Settings.KEY_HOME_STYLE; // the look changed last: the close-up shows that part
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener mLookChanged =
            new android.content.SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(android.content.SharedPreferences prefs, String key) {
                    if (key != null && nickrout.lenslauncher.util.Changes.OF.containsKey(key)) noteChange();
                    if (key != null && HomePicture.spotOf(key) != null) {
                        // the first time ever, filling in the switches writes their defaults: nothing you changed
                        if (android.os.SystemClock.uptimeMillis() - mOpenedAt > 500L) mPictureKey = key;
                        redrawHomePicture(220L); // after the switch has finished sliding
                    }
                }
            };

    /** The picture at the top of the Home or Controls page ([page]), made by that page. */
    void addHomePicture(int page, android.view.View card) {
        HomePictureView picture = card.findViewById(R.id.home_picture);
        picture.setPictureHeight((int) (156 * getResources().getDisplayMetrics().density));
        picture.setSteady(true);
        picture.setOnThing(new HomePictureView.OnThing() {
            @Override
            public void tapped(HomePicture.Thing thing) {
                showThing(thing);
            }
        });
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
            ((android.widget.TextView) card.findViewById(R.id.home_picture_title)).setText(open ? R.string.preview_title_open : R.string.preview_title);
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
        nickrout.lenslauncher.util.Changes.look(this, android.os.SystemClock.uptimeMillis() - mOpenedAt < 700L); // changed on a page of its own, or on home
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
    private java.util.List<Deeds.Deed> mDeeds = new java.util.ArrayList<>(); // things the search can do, above what it found
    private String mQuery = "";
    private String mMissed = ""; // a search that found nothing that fits: the setting changed next was meant
    private long mMissedAt = 0L;

    /** Open Settings on this one setting (its string resource's name). */
    public static final String EXTRA_FIND = "find";

    private void setupSearch() {
        final android.widget.EditText field = findViewById(R.id.settings_search);
        final android.widget.ListView results = findViewById(R.id.settings_search_results);
        final android.widget.BaseAdapter adapter = new android.widget.BaseAdapter() {
            @Override
            public int getCount() {
                int n = mDeeds.size() + mHits.size();
                return n == 0 && mQuery.trim().length() > 0 ? 1 : n; // one line that says so when nothing fits
            }

            @Override
            public Object getItem(int position) {
                return position < mDeeds.size() ? mDeeds.get(position) : mHits.isEmpty() ? null : mHits.get(position - mDeeds.size());
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public android.view.View getView(int position, android.view.View convert, android.view.ViewGroup parent) {
                Object what = getItem(position);
                if (what == null) {
                    android.widget.TextView none = new android.widget.TextView(SettingsActivity.this);
                    float d = getResources().getDisplayMetrics().density;
                    none.setPadding((int) (20 * d), (int) (20 * d), (int) (20 * d), (int) (20 * d));
                    none.setText(nickrout.lenslauncher.util.Ask.isUndo(mQuery) ? R.string.do_undo_none : R.string.search_none);
                    none.setTextSize(15);
                    none.setTextColor(androidx.core.content.ContextCompat.getColor(SettingsActivity.this, R.color.panelMute));
                    return none;
                }
                if (what instanceof Deeds.Deed) {
                    Deeds.Deed deed = (Deeds.Deed) what;
                    return SettingsSearch.INSTANCE.row(SettingsActivity.this, deed.getNote() ? "" : getString(R.string.search_do), deed.getTitle(), deed.getLine(), null, convert, null);
                }
                return resultRow((SettingsSearch.Hit) what, ((SettingsSearch.Hit) what).getSection(), mQuery, convert, new Runnable() {
                    @Override
                    public void run() {
                        SettingsSearch.picked(SettingsActivity.this, (SettingsSearch.Hit) what, mQuery);
                        notifyDataSetChanged(); // another result may depend on it
                    }
                });
            }

            @Override
            public boolean isEnabled(int position) {
                return getItem(position) != null;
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
                boolean searching = mQuery.trim().length() > 0;
                mHits = SettingsSearch.INSTANCE.search(SettingsActivity.this, mQuery);
                mDeeds = searching ? Deeds.INSTANCE.read(SettingsActivity.this, mQuery, new kotlin.jvm.functions.Function0<Deeds.Deed>() {
                    @Override
                    public Deeds.Deed invoke() {
                        return undoDeed();
                    }
                }) : new java.util.ArrayList<Deeds.Deed>();
                if (nickrout.lenslauncher.util.Ask.isUndo(mQuery)) mHits = new java.util.ArrayList<>(); // that, or nothing to undo
                if (searching && mDeeds.isEmpty() && SettingsSearch.INSTANCE.found(SettingsActivity.this, mQuery, 1, false).isEmpty()) {
                    mMissed = mQuery;
                    mMissedAt = android.os.SystemClock.uptimeMillis();
                } else if (searching) {
                    mMissed = "";
                }
                adapter.notifyDataSetChanged();
                showHomePicture();
                results.setVisibility(searching ? android.view.View.VISIBLE : android.view.View.GONE);
                mViewPager.setVisibility(searching ? android.view.View.INVISIBLE : android.view.View.VISIBLE);
            }
        });
        results.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, android.view.View view, int position, long id) {
                Object what = adapter.getItem(position);
                if (what instanceof SettingsSearch.Hit) SettingsSearch.picked(SettingsActivity.this, (SettingsSearch.Hit) what, mQuery);
                mMissed = "";
                closeSearch();
                if (what instanceof Deeds.Deed) {
                    perform((Deeds.Deed) what);
                } else {
                    open((SettingsSearch.Hit) what);
                }
            }
        });
    }

    private void closeSearch() {
        android.widget.EditText field = findViewById(R.id.settings_search);
        field.setText("");
        field.clearFocus();
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(field.getWindowToken(), 0);
    }

    // a result, with what it is on now, or its own switch
    private android.view.View resultRow(SettingsSearch.Hit hit, String section, String query, android.view.View convert, Runnable flipped) {
        android.view.View page = pageView(hit.getPage());
        android.widget.CompoundButton itself = SettingsSearch.switchOf(page, hit);
        return SettingsSearch.INSTANCE.row(this, section, SettingsSearch.INSTANCE.highlight(this, hit.getTitle(), query),
                itself != null ? "" : SettingsSearch.valueOf(page, hit), itself, convert, flipped);
    }

    /** Go to a setting: its page, scrolled there, flashing once. An answer opens the tour where it shows it moving. */
    private void open(final SettingsSearch.Hit hit) {
        if (hit.getPage() == SettingsSearch.PAGE_HELP) {
            nickrout.lenslauncher.util.SettingsMatch.Help help = nickrout.lenslauncher.util.SettingsMatch.HELP.get(hit.getKey());
            startActivity(new Intent(this, WalkthroughActivity.class).putExtra(WalkthroughActivity.EXTRA_PAGE, help == null ? 0 : help.page));
            return;
        }
        if (hit.getKey().equals("tour_again")) { // "where is the intro": straight there
            startActivity(new Intent(this, WalkthroughActivity.class));
            return;
        }
        mViewPager.setCurrentItem(hit.getPage(), true);
        mViewPager.postDelayed(new Runnable() {
            @Override
            public void run() {
                revealHit(hit);
            }
        }, 380); // after the page has slid in
    }

    // asked for from the app list: once the pages are there
    private void openAsked(Intent intent) {
        String key = intent == null ? null : intent.getStringExtra(EXTRA_FIND);
        if (key == null) return;
        intent.removeExtra(EXTRA_FIND);
        final java.util.List<SettingsSearch.Hit> hits = SettingsSearch.named(this, java.util.Collections.singletonList(key));
        if (hits.isEmpty()) return;
        mViewPager.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isDestroyed()) open(hits.get(0));
            }
        }, 250);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openAsked(intent);
    }

    // ---- doing things from the search, and taking them back

    private void perform(Deeds.Deed deed) {
        final Deeds.Done done = deed.getRun().invoke();
        refreshPages();
        if (done == null) return; // Android's own screen is in front now
        Snackbar bar = Snackbar.make(mViewPager, done.getWords(), done.getUndo() == null ? Snackbar.LENGTH_LONG : 6000);
        if (done.getUndo() != null) {
            bar.setAction(R.string.app_list_undo, new android.view.View.OnClickListener() {
                @Override
                public void onClick(android.view.View v) {
                    done.getUndo().invoke();
                    refreshPages();
                }
            });
        }
        bar.show();
    }

    private void refreshPages() {
        for (androidx.fragment.app.Fragment f : getSupportFragmentManager().getFragments()) {
            if (f instanceof SettingsFragment) ((SettingsFragment) f).refresh();
        }
        redrawHomePicture(120L);
    }

    /** The last change, ready to be taken back, or null when there is none. */
    private Deeds.Deed undoDeed() {
        nickrout.lenslauncher.util.Changes.look(this);
        final nickrout.lenslauncher.util.Changes.Step step = nickrout.lenslauncher.util.Changes.last(this);
        if (step == null) return null;
        java.util.List<String> names = nickrout.lenslauncher.util.Changes.names(step);
        java.util.List<SettingsSearch.Hit> hits = SettingsSearch.named(this, names);
        String title = names.size() == 1 ? getString(R.string.do_undo, hits.isEmpty() ? getString(R.string.settings_group_limits) : hits.get(0).getTitle())
                : getString(R.string.do_undo_many, names.size());
        long now = System.currentTimeMillis();
        String when = now - step.getAt() < 60_000L ? getString(R.string.just_now)
                : android.text.format.DateUtils.getRelativeTimeSpanString(step.getAt(), now, android.text.format.DateUtils.MINUTE_IN_MILLIS).toString();
        return new Deeds.Deed(title, getString(R.string.do_undo_line, when), null, false, new kotlin.jvm.functions.Function0<Deeds.Done>() {
            @Override
            public Deeds.Done invoke() {
                java.util.Set<String> keys = nickrout.lenslauncher.util.Changes.undo(SettingsActivity.this, step);
                if (keys.contains(Settings.KEY_BACKGROUND) || keys.contains(Settings.KEY_BACKGROUND_COLOR)) sendBackgroundChangedBroadcast();
                if (keys.contains(Settings.KEY_ICON_PACK_LABEL_NAME) || keys.contains(Settings.KEY_ICON_STYLE)) sendUpdateAppsBroadcast();
                if (keys.contains(Settings.KEY_SORT_TYPE) || keys.contains(Settings.KEY_FREE_MODE)) sendEditAppsBroadcast();
                if (keys.contains(Settings.KEY_DAILY_LIMITS)) nickrout.lenslauncher.util.FocusHours.forgetUsage();
                if (keys.contains(Settings.KEY_NIGHT_MODE)) sendNightModeBroadcast();
                return new Deeds.Done(getString(R.string.do_undo_done), null);
            }
        });
    }

    // a setting was changed: a step to undo, and maybe what a search just now was about
    private void noteChange() {
        java.util.Set<String> names = nickrout.lenslauncher.util.Changes.look(this, android.os.SystemClock.uptimeMillis() - mOpenedAt < 700L);
        if (names.isEmpty() || mMissed.isEmpty()) return;
        String missed = mMissed;
        mMissed = "";
        if (android.os.SystemClock.uptimeMillis() - mMissedAt > 3 * 60_000L) return;
        java.util.List<SettingsSearch.Hit> hits = SettingsSearch.named(this, names);
        if (hits.size() == 1) SettingsSearch.picked(this, hits.get(0), missed); // those words mean this one from now on
    }

    // ---- tap something in the picture of home: the settings behind it

    private void showThing(final HomePicture.Thing thing) {
        final java.util.List<SettingsSearch.Hit> hits = new java.util.ArrayList<>();
        for (SettingsSearch.Hit h : SettingsSearch.named(this, thing.keys)) {
            if (h.getPage() == SettingsSearch.PAGE_APPS || SettingsSearch.applies(pageView(h.getPage()), h)) hits.add(h);
        }
        if (hits.isEmpty()) return;
        final android.widget.BaseAdapter rows = new android.widget.BaseAdapter() {
            @Override
            public int getCount() {
                return hits.size();
            }

            @Override
            public Object getItem(int position) {
                return hits.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public android.view.View getView(int position, android.view.View convert, android.view.ViewGroup parent) {
                return resultRow(hits.get(position), "", "", convert, null); // what they belong to is in the title
            }
        };
        mDialog = new androidx.appcompat.app.AlertDialog.Builder(this).setTitle(thing.title)
                .setAdapter(rows, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        open(hits.get(which));
                    }
                })
                .setNegativeButton(R.string.preview_close, null).show();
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
            case R.id.menu_item_undo:
                Deeds.Deed undo = undoDeed();
                if (undo == null) Snackbar.make(mViewPager, R.string.do_undo_none, Snackbar.LENGTH_SHORT).show();
                else perform(undo);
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
            for (androidx.fragment.app.Fragment f : getSupportFragmentManager().getFragments()) {
                if (f instanceof SettingsFragment) ((SettingsFragment) f).showChosenApps(); // their names come with the apps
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
                Math.max(0, iconPackNames.indexOf(mSettings.getString(Settings.KEY_ICON_PACK_LABEL_NAME))), // no pack, or one since removed: the default icons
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
