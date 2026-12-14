package nickrout.lenslauncher.util;

import android.app.Application;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import androidx.core.app.ActivityOptionsCompat;
import androidx.core.content.ContextCompat;
import android.view.View;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import nickrout.lenslauncher.R;
import nickrout.lenslauncher.background.BroadcastReceivers;
import nickrout.lenslauncher.model.App;
import nickrout.lenslauncher.model.AppPersistent;

/**
 * Created by nickrout on 2016/04/02.
 */
public class AppUtil {

    private static final String TAG = AppUtil.class.getSimpleName();

    // Get all available apps for launcher
    public static ArrayList<App> getApps(
            PackageManager packageManager, Context context, Application application,
            String iconPackLabelName, AppSorter.SortType sortType) {
        ArrayList<App> apps = new ArrayList<>();
        Intent intent = new Intent(Intent.ACTION_MAIN, null);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> availableActivities = null;
        try {
            availableActivities = packageManager.queryIntentActivities(intent, 0);
        } catch (RuntimeException e) {
            e.printStackTrace();
            final Context appContext = context.getApplicationContext();
            new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(appContext, R.string.error_too_many_apps, Toast.LENGTH_SHORT).show();
                }
            });
        }
        if (availableActivities != null) {
            IconPackManager.IconPack selectedIconPack = null;
            if (iconPackLabelName != null && !iconPackLabelName.equals(Settings.DEFAULT_ICON_PACK_LABEL_NAME)) {
                ArrayList<IconPackManager.IconPack> iconPacks = new IconPackManager().getAvailableIconPacksWithIcons(true, application);
                for (IconPackManager.IconPack iconPack : iconPacks) {
                    if (iconPack.mName.equals(iconPackLabelName))
                        selectedIconPack = iconPack;
                }
            }
            int iconStyle = new Settings(context).getInt(Settings.KEY_ICON_STYLE, Settings.DEFAULT_ICON_STYLE);
            String packStamp = iconPackLabelName;
            if (selectedIconPack != null) {
                try { // an icon pack update must refresh every cached icon
                    packStamp += "@" + packageManager.getPackageInfo(selectedIconPack.mPackageName, 0).lastUpdateTime;
                } catch (PackageManager.NameNotFoundException ignored) {
                }
            }
            int night = context.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
            IconCache.beginLoad();

            for (int i = 0; i < availableActivities.size(); i++) {
                ResolveInfo resolveInfo = availableActivities.get(i);
                App app = new App();
                app.setId(i);
                long updated = 0;
                try {
                    android.content.pm.PackageInfo info = packageManager.getPackageInfo(resolveInfo.activityInfo.packageName, 0);
                    app.setInstallDate(info.firstInstallTime);
                    updated = info.lastUpdateTime;
                } catch (PackageManager.NameNotFoundException e) {
                    app.setInstallDate(0);
                }
                app.setLabel(resolveInfo.loadLabel(packageManager));
                app.setPackageName(resolveInfo.activityInfo.packageName);
                app.setName(resolveInfo.activityInfo.name);
                app.setIconResId(resolveInfo.activityInfo.getIconResource());
                String pkg = resolveInfo.activityInfo.packageName;
                int iconRes = resolveInfo.activityInfo.getIconResource();
                String component = pkg + "/" + resolveInfo.activityInfo.name;
                String stamp = updated + "|" + iconRes + "|" + iconStyle + "|" + night + "|" + packStamp;
                IconCache.Entry cached = IconCache.get(context, component, stamp);
                if (cached != null) {
                    app.setIcon(cached.bitmap);
                    app.setPaletteColor(cached.palette);
                    apps.add(app);
                    continue;
                }
                if (selectedIconPack != null) {
                    // icon packs get the plain square icon and apply their own shape; we round the result
                    Bitmap raw = BitmapUtil.packageNameToRawBitmap(packageManager, pkg, iconRes);
                    Bitmap packed = BitmapUtil.circleCrop(selectedIconPack.getIconForPackage(pkg, raw));
                    if (iconStyle == 1) {
                        packed = BitmapUtil.greyscale(packed);
                    }
                    app.setIcon(packed);
                } else {
                    app.setIcon(BitmapUtil.packageNameToBitmap(context, packageManager, pkg, iconRes));
                }
                if (app.getIcon() == null) {
                    continue; // no usable icon: skip the app instead of crashing on it
                }
                app.setPaletteColor(ColorUtil.getPaletteColorFromApp(app));
                IconCache.put(context, component, stamp, new IconCache.Entry(app.getIcon(), app.getPaletteColor()));
                apps.add(app);
            }
            IconCache.endLoad(context);
        }
        AppSorter.sort(apps, sortType);
        return apps;
    }

    // Launch apps, for launcher :-P
    public static void launchComponent(Context context, String packageName, String name, View view, Rect bounds) {
        if (packageName != null && name != null) {
            // focus hours: a focus app stops at the pause screen first
            if (FocusHours.blocks(context, packageName)) {
                context.startActivity(new Intent(context, nickrout.lenslauncher.ui.FocusPauseActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(nickrout.lenslauncher.ui.FocusPauseActivity.EXTRA_PACKAGE, packageName)
                        .putExtra(nickrout.lenslauncher.ui.FocusPauseActivity.EXTRA_NAME, name));
                return;
            }
            Intent componentIntent = new Intent();
            componentIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            componentIntent.setComponent(new ComponentName(packageName, name));
            if (!packageName.equals(context.getPackageName())) {
                componentIntent.setAction(Intent.ACTION_MAIN);
            }
            componentIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            try {
                // Launch Component
                ContextCompat.startActivity(context, componentIntent, getLauncherOptionsBundle(context, view, bounds));
                // Increment app open count
                AppPersistent.incrementAppCount(packageName, name);
                UsageTracker.recordLaunch(context, AppPersistent.generateIdentifier(packageName, name));
                // Resort apps (if open count selected)
                Settings settings = new Settings(context);
                if (settings.getSortType() == AppSorter.SortType.OPEN_COUNT_ASCENDING ||
                        settings.getSortType() == AppSorter.SortType.OPEN_COUNT_DESCENDING) {
                    Intent editAppsIntent = new Intent(context, BroadcastReceivers.AppsEditedReceiver.class);
                    context.sendBroadcast(editAppsIntent);
                }
            } catch (ActivityNotFoundException e) {
                Toast.makeText(context, R.string.error_app_not_found, Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(context, R.string.error_app_not_found, Toast.LENGTH_SHORT).show();
        }
    }

    private static Bundle getLauncherOptionsBundle(Context context, View source, Rect bounds) {
        Bundle optionsBundle = null;
        if (source != null) {
            ActivityOptionsCompat options;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && bounds != null) {
                // Clip reveal animation for Marshmallow and above
                options = ActivityOptionsCompat.makeClipRevealAnimation(source, bounds.left, bounds.top, bounds.width(), bounds.height());
            } else {
                // Fade animation otherwise
                options = ActivityOptionsCompat.makeCustomAnimation(context, R.anim.fade_in, R.anim.fade_out);
            }
            optionsBundle = options.toBundle();
        }
        return optionsBundle;
    }
}
