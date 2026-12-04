package nickrout.lenslauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;

import com.orm.SugarApp;

import java.util.Observable;
import java.util.Observer;

import nickrout.lenslauncher.background.BroadcastReceivers;
import nickrout.lenslauncher.background.SortAppsTask;
import nickrout.lenslauncher.background.EditedObservable;
import nickrout.lenslauncher.background.UpdatedObservable;
import nickrout.lenslauncher.background.UpdateAppsTask;
import nickrout.lenslauncher.model.AppPersistent;
import nickrout.lenslauncher.util.UsageTracker;

/**
 * Created by nicholasrout on 2016/06/12.
 */
public class LensLauncherApplication extends SugarApp implements Observer {

    // Reload requests are coalesced: a burst (one package update fires several callbacks) becomes one reload,
    // and only one UpdateAppsTask runs at a time. All of this runs on the main thread.
    private static final long RELOAD_DELAY_MS = 300;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private boolean mReloadScheduled = false;
    private boolean mLoading = false;
    private boolean mReloadPending = false;

    private final Runnable mRunReload = new Runnable() {
        @Override
        public void run() {
            mReloadScheduled = false;
            if (mLoading) {
                mReloadPending = true;
                return;
            }
            mLoading = true;
            new UpdateAppsTask(
                    getPackageManager(),
                    getApplicationContext(),
                    LensLauncherApplication.this)
                    .execute();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        UpdatedObservable.getInstance().addObserver(this);
        EditedObservable.getInstance().addObserver(this);
        AppPersistent.preloadOpenCounts();
        UsageTracker.load(this);
        nickrout.lenslauncher.util.NotificationDots.INSTANCE.setEnabled(
                new nickrout.lenslauncher.util.Settings(this).getBoolean(nickrout.lenslauncher.util.Settings.KEY_NOTIFICATION_DOTS));
        registerAppChangeListener();
        mRunReload.run(); // first load right away; later requests are debounced
    }

    // The manifest PACKAGE_* receiver no longer fires on Android 8+, so uninstalled apps stayed on the grid
    // (upstream issue #39). LauncherApps is the launcher API for this.
    private void registerAppChangeListener() {
        LauncherApps launcherApps = (LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
        launcherApps.registerCallback(new LauncherApps.Callback() {
            @Override
            public void onPackageRemoved(String packageName, UserHandle user) {
                // show the change at once, then do the normal full reload in the background
                if (AppsSingleton.getInstance().removePackage(packageName)) {
                    sendBroadcast(new Intent(LensLauncherApplication.this, BroadcastReceivers.AppsLoadedReceiver.class));
                }
                updateApps();
            }

            @Override
            public void onPackageAdded(String packageName, UserHandle user) {
                updateApps();
            }

            @Override
            public void onPackageChanged(String packageName, UserHandle user) {
                updateApps();
            }

            @Override
            public void onPackagesAvailable(String[] packageNames, UserHandle user, boolean replacing) {
                updateApps();
            }

            @Override
            public void onPackagesUnavailable(String[] packageNames, UserHandle user, boolean replacing) {
                updateApps();
            }
        });
    }

    @Override
    public void update(Observable observable, Object data) {
        if (observable instanceof UpdatedObservable) {
            updateApps();
        } else if (observable instanceof EditedObservable) {
            editApps();
        }
    }

    private void updateApps() {
        mHandler.removeCallbacks(mRunReload);
        mHandler.postDelayed(mRunReload, RELOAD_DELAY_MS);
        mReloadScheduled = true;
    }

    // Called by UpdateAppsTask when it finishes.
    public void onAppsLoaded() {
        mLoading = false;
        if (mReloadPending) {
            mReloadPending = false;
            updateApps();
        }
    }

    // Guard for upstream issue #40 (stuck spinner after boot): reload if the list is empty and nothing is loading.
    public void reloadIfEmpty() {
        if (!mLoading && !mReloadScheduled && AppsSingleton.getInstance().getApps().isEmpty()) {
            updateApps();
        }
    }

    private void editApps() {
        if (mLoading || mReloadScheduled) {
            mReloadPending = true; // the reload sorts too; a sort now would overwrite it with the old list
            return;
        }
        new SortAppsTask(
                getApplicationContext(),
                this)
                .execute();
    }
}
