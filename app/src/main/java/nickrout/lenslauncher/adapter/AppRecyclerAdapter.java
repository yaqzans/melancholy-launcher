package nickrout.lenslauncher.adapter;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.net.Uri;
import android.provider.Settings;
import com.google.android.material.snackbar.Snackbar;
import androidx.appcompat.widget.PopupMenu;
import androidx.recyclerview.widget.RecyclerView;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

import butterknife.BindView;
import butterknife.ButterKnife;
import nickrout.lenslauncher.R;
import nickrout.lenslauncher.background.BroadcastReceivers;
import nickrout.lenslauncher.model.App;
import nickrout.lenslauncher.model.AppPersistent;
import nickrout.lenslauncher.ui.SettingsActivity;
import nickrout.lenslauncher.util.AppUtil;

public class AppRecyclerAdapter extends RecyclerView.Adapter {

    public static final String TAG = "AppRecyclerAdapter";

    private Context mContext;
    private final List<App> mApps;
    private final Runnable mOnVisibilityChanged; // the Apps tab updates its All / Hidden counts

    public AppRecyclerAdapter(Context mContext, List<App> mApps, Runnable onVisibilityChanged) {
        this.mContext = mContext;
        this.mApps = mApps;
        this.mOnVisibilityChanged = onVisibilityChanged;
    }

    public App getItemForPosition(int position) {
        return mApps.get(position);
    }

    @Override
    public int getItemCount() {
        return mApps.size();
    }

    @Override
    public long getItemId(int position) {
        return mApps.get(position).getId();
    }

    @Override
    public AppViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        View view = inflater.inflate(R.layout.recycler_item_app, parent, false);
        final AppViewHolder holder = new AppViewHolder(view, mContext, mOnVisibilityChanged);
        holder.setOnClickListeners();
        return holder;
    }

    @Override
    public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
        App app = getItemForPosition(position);
        if (app == null) {
            return;
        }
        AppViewHolder appViewHolder = (AppViewHolder) holder;
        appViewHolder.setAppElement(app);
    }

    public static class AppViewHolder extends RecyclerView.ViewHolder implements PopupMenu.OnMenuItemClickListener {

        @BindView(R.id.element_app_container)
        View mContainer;

        @BindView(R.id.element_app_label)
        TextView mLabel;

        @BindView(R.id.element_app_icon)
        ImageView mIcon;

        @BindView(R.id.element_app_hide)
        ImageView mToggleAppVisibility;

        private App mApp;
        private Context mContext;
        private Runnable mOnVisibilityChanged;

        public AppViewHolder(View itemView, Context context, Runnable onVisibilityChanged) {
            super(itemView);
            ButterKnife.bind(this, itemView);
            this.mContext = context;
            this.mOnVisibilityChanged = onVisibilityChanged;
        }

        public void setAppElement(App app) {
            this.mApp = app;
            mLabel.setText(mApp.getLabel());
            mIcon.setImageBitmap(mApp.getIcon());
            boolean isAppVisible =
                    AppPersistent.getAppVisibility(mApp.getPackageName().toString(), mApp.getName().toString());
            showVisibility(isAppVisible);
            if (mApp.getPackageName().toString().equals(mContext.getPackageName())) {
                mToggleAppVisibility.setVisibility(View.INVISIBLE);
            } else {
                mToggleAppVisibility.setVisibility(View.VISIBLE);
            }
        }

        public void toggleAppVisibility(App app) {
            this.mApp = app;
            boolean isAppVisible =
                    AppPersistent.getAppVisibility(mApp.getPackageName().toString(), mApp.getName().toString());
            AppPersistent.setAppVisibility(
                    mApp.getPackageName().toString(),
                    mApp.getName().toString(),
                    !isAppVisible);
            Snackbar.make(mContainer, mApp.getLabel() + (isAppVisible ? " is now hidden from home" : " is back on home"),
                    Snackbar.LENGTH_SHORT).show();
            showVisibility(!isAppVisible);
            if (mOnVisibilityChanged != null) {
                mOnVisibilityChanged.run();
            }
        }

        // a hidden app: crossed-out eye, and the row fades so the list reads at a glance
        private void showVisibility(boolean visible) {
            mToggleAppVisibility.setImageResource(visible ? R.drawable.ic_visibility_grey_24dp : R.drawable.ic_visibility_off_grey_24dp);
            mIcon.setAlpha(visible ? 1f : 0.4f);
            mLabel.setAlpha(visible ? 1f : 0.45f);
            mToggleAppVisibility.setContentDescription(mContext.getString(visible ? R.string.apps_hide : R.string.apps_show));
        }

        private void sendChangeAppsVisibilityBroadcast() {
            if (mContext == null) {
                return;
            }
            if (!(mContext instanceof SettingsActivity)) {
                return;
            }
            SettingsActivity settingsActivity = (SettingsActivity) mContext;
            Intent changeAppsVisibilityIntent = new Intent(settingsActivity, BroadcastReceivers.AppsVisibilityChangedReceiver.class);
            settingsActivity.sendBroadcast(changeAppsVisibilityIntent);
        }

        public void setOnClickListeners() {
            // the row opens the app's options: open, app info, uninstall (the eye is the quick action)
            itemView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    PopupMenu popupMenu = new PopupMenu(mContext, mLabel);
                    popupMenu.setOnMenuItemClickListener(AppViewHolder.this);
                    popupMenu.getMenu().add(0, R.id.menu_item_element_open, 0, R.string.apps_open);
                    popupMenu.inflate(R.menu.menu_app);
                    popupMenu.show();
                }
            });
            mToggleAppVisibility.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (mApp != null) {
                        sendChangeAppsVisibilityBroadcast();
                        toggleAppVisibility(mApp);
                    } else {
                        Snackbar.make(mContainer, mContext.getString(R.string.error_app_not_found), Snackbar.LENGTH_LONG).show();
                    }
                }
            });

        }

        @Override
        public boolean onMenuItemClick(MenuItem item) {
            if (item.getItemId() == R.id.menu_item_element_open) {
                AppUtil.launchComponent(mContext, mApp.getPackageName().toString(), mApp.getName().toString(),
                        itemView, new Rect(0, 0, itemView.getMeasuredWidth(), itemView.getMeasuredHeight()));
                return true;
            }
            switch (item.getItemId()) {
                case R.id.menu_item_element_app_info:
                    try {
                        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        intent.setData(Uri.parse("package:" + mApp.getPackageName()));
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        mContext.startActivity(intent);
                    } catch (ActivityNotFoundException e) {
                        Toast.makeText(mContext, R.string.error_app_not_found, Toast.LENGTH_SHORT).show();
                    }
                    return true;
                case R.id.menu_item_element_uninstall:
                    try {
                        Intent intent = new Intent(Intent.ACTION_DELETE);
                        intent.setData(Uri.parse("package:" + mApp.getPackageName()));
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        mContext.startActivity(intent);
                    } catch (ActivityNotFoundException e) {
                        Toast.makeText(mContext, R.string.error_app_not_found, Toast.LENGTH_SHORT).show();
                    }
                    return true;
            }
            return false;
        }
    }
}
