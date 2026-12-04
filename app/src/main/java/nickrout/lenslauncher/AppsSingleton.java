package nickrout.lenslauncher;

import android.graphics.Bitmap;

import java.util.ArrayList;
import nickrout.lenslauncher.model.App;

/**
 * Created by nicholasrout on 2016/05/30.
 */
public class AppsSingleton {

    private static AppsSingleton mAppsSingleton;

    private ArrayList<App> mApps;
    private ArrayList<Bitmap> mAppIcons;

    private AppsSingleton() {}

    public static AppsSingleton getInstance() {
        if (mAppsSingleton == null) {
            mAppsSingleton = new AppsSingleton();
        }
        return mAppsSingleton;
    }

    public ArrayList<App> getApps() {
        ArrayList<App> apps = new ArrayList<>();
        if (mApps == null) {
            return apps;
        }
        apps.addAll(mApps);
        return apps;
    }

    public void setApps(ArrayList<App> apps) {
        mApps = apps;
    }

    public ArrayList<Bitmap> getAppIcons() {
        ArrayList<Bitmap> appIcons = new ArrayList<>();
        if (mAppIcons == null) {
            return appIcons;
        }
        appIcons.addAll(mAppIcons);
        return appIcons;
    }

    public void setAppIcons(ArrayList<Bitmap> appIcons) {
        mAppIcons = appIcons;
    }

    // Drop every entry of a package right away (uninstall), without waiting for a full reload.
    // Returns true if something was removed. Main thread only, like the setters above.
    public boolean removePackage(String packageName) {
        if (mApps == null || mAppIcons == null || mApps.size() != mAppIcons.size()) {
            return false;
        }
        ArrayList<App> apps = new ArrayList<>(mApps);
        ArrayList<Bitmap> icons = new ArrayList<>(mAppIcons);
        boolean removed = false;
        for (int i = apps.size() - 1; i >= 0; i--) {
            if (packageName.equals(apps.get(i).getPackageName().toString())) {
                apps.remove(i);
                icons.remove(i);
                removed = true;
            }
        }
        if (removed) {
            mApps = apps;
            mAppIcons = icons;
        }
        return removed;
    }
}
