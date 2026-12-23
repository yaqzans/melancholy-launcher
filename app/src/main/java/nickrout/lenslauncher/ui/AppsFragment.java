package nickrout.lenslauncher.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Locale;

import butterknife.BindView;
import butterknife.ButterKnife;
import me.zhanghai.android.materialprogressbar.MaterialProgressBar;
import nickrout.lenslauncher.AppsSingleton;
import nickrout.lenslauncher.R;
import nickrout.lenslauncher.adapter.AppRecyclerAdapter;
import nickrout.lenslauncher.background.BroadcastReceivers;
import nickrout.lenslauncher.model.App;
import nickrout.lenslauncher.model.AppPersistent;
import nickrout.lenslauncher.util.AppSorter;
import nickrout.lenslauncher.util.Settings;

/**
 * Settings > Apps: find an app, show All or only Hidden, change the order, and
 * hide or show each app on home with its eye. Tapping a row opens its options.
 */
public class AppsFragment extends Fragment implements SettingsActivity.AppsInterface {

    @BindView(R.id.recycler_apps)
    RecyclerView mRecycler;

    @BindView(R.id.progress_apps)
    MaterialProgressBar mProgress;

    @BindView(R.id.apps_search)
    EditText mSearch;

    @BindView(R.id.apps_filter_all)
    TextView mFilterAll;

    @BindView(R.id.apps_filter_hidden)
    TextView mFilterHidden;

    @BindView(R.id.apps_order)
    TextView mOrder;

    @BindView(R.id.apps_empty)
    TextView mEmpty;

    private Settings mSettings;
    private ArrayList<App> mAllApps = new ArrayList<>();
    private boolean mHiddenOnly = false;

    public AppsFragment() {
    }

    public static AppsFragment newInstance() {
        return new AppsFragment();
    }

    @Nullable
    @Override
    public View onCreateView(LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_apps, container, false);
        ButterKnife.bind(this, view);
        mSettings = new Settings(getActivity());
        mRecycler.setLayoutManager(new LinearLayoutManager(getActivity()));
        mRecycler.setItemAnimator(new DefaultItemAnimator());
        mSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                showList();
            }
        });
        mFilterAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setHiddenOnly(false);
            }
        });
        mFilterHidden.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setHiddenOnly(true);
            }
        });
        mOrder.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (getActivity() instanceof SettingsActivity) {
                    ((SettingsActivity) getActivity()).showSortTypeDialog();
                }
            }
        });
        setApps(AppsSingleton.getInstance().getApps());
        mRecycler.scrollToPosition(nickrout.lenslauncher.util.SettingsPlace.down(requireContext(), SettingsSearch.PAGE_APPS));
        return view;
    }

    @Override
    public void onPause() {
        if (mRecycler != null && mSearch.length() == 0 && !mHiddenOnly) { // the app at the top of the whole list
            int top = ((LinearLayoutManager) mRecycler.getLayoutManager()).findFirstVisibleItemPosition();
            nickrout.lenslauncher.util.SettingsPlace.saveDown(requireContext(), SettingsSearch.PAGE_APPS, Math.max(0, top));
        }
        super.onPause();
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        if (getActivity() != null && getActivity() instanceof SettingsActivity) {
            ((SettingsActivity) getActivity()).setAppsInterface(this);
        }
    }

    private void sendEditAppsBroadcast() {
        if (getActivity() == null) {
            return;
        }
        Intent editAppsIntent = new Intent(getActivity(), BroadcastReceivers.AppsEditedReceiver.class);
        getActivity().sendBroadcast(editAppsIntent);
    }

    private void setApps(ArrayList<App> apps) {
        if (getActivity() == null || apps == null || apps.size() == 0) {
            return;
        }
        mAllApps = new ArrayList<>(apps);
        mProgress.setVisibility(View.INVISIBLE);
        mRecycler.setVisibility(View.VISIBLE);
        mOrder.setText(getString(R.string.apps_order, getString(mSettings.getSortType().getDisplayNameResId())));
        showList();
    }

    private void setHiddenOnly(boolean hiddenOnly) {
        mHiddenOnly = hiddenOnly;
        showList();
    }

    private static boolean isHidden(App app) {
        return !AppPersistent.getAppVisibility(app.getPackageName().toString(), app.getName().toString());
    }

    // the list for the current search and filter, plus the two counts on the chips
    private void showList() {
        if (getActivity() == null) {
            return;
        }
        String q = mSearch.getText().toString().trim().toLowerCase(Locale.getDefault());
        ArrayList<App> shown = new ArrayList<>();
        int hidden = 0;
        for (App app : mAllApps) {
            boolean h = isHidden(app);
            if (h) {
                hidden++;
            }
            if (mHiddenOnly && !h) {
                continue;
            }
            if (!q.isEmpty() && !app.getLabel().toString().toLowerCase(Locale.getDefault()).contains(q)) {
                continue;
            }
            shown.add(app);
        }
        updateChips(hidden);
        mRecycler.setAdapter(new AppRecyclerAdapter(getActivity(), shown, new Runnable() {
            @Override
            public void run() {
                int count = 0;
                for (App app : mAllApps) {
                    if (isHidden(app)) {
                        count++;
                    }
                }
                updateChips(count); // the row stays where it is until the filter changes, so nothing jumps
            }
        }));
        mEmpty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        mEmpty.setText(mHiddenOnly && q.isEmpty() ? R.string.apps_none_hidden : R.string.apps_none_match);
    }

    private void updateChips(int hidden) {
        mFilterAll.setText(getString(R.string.apps_filter_all, mAllApps.size()));
        mFilterHidden.setText(getString(R.string.apps_filter_hidden, hidden));
        styleChip(mFilterAll, !mHiddenOnly);
        styleChip(mFilterHidden, mHiddenOnly);
    }

    private void styleChip(TextView chip, boolean on) {
        chip.setBackgroundResource(on ? R.drawable.chip_on : R.drawable.chip_off);
        chip.setTextColor(on ? 0xFFFFFFFF : ContextCompat.getColor(requireContext(), R.color.panelMute));
    }

    @Override
    public void onDefaultsReset() {
        if (mSettings.getSortType() != AppSorter.SortType.values()[Settings.DEFAULT_SORT_TYPE]) {
            mSettings.save(Settings.KEY_SORT_TYPE, Settings.DEFAULT_SORT_TYPE);
            sendEditAppsBroadcast();
        }
    }

    @Override
    public void onAppsUpdated(ArrayList<App> apps) {
        setApps(apps);
    }
}
