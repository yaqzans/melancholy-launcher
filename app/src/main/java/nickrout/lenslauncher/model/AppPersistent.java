package nickrout.lenslauncher.model;

import com.orm.SugarRecord;
import com.orm.query.Condition;
import com.orm.query.Select;
import com.orm.util.NamingHelper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Created by rish on 20/5/16.
 */
public class AppPersistent extends SugarRecord {

    private static final String TAG = "AppPersistent";

    /* Required Default Constructor */
    public AppPersistent() {
    }

    private String mPackageName;
    private String mName;
    private String mIdentifier;
    private long mOpenCount;
    private int mOrderNumber;
    private boolean mAppVisible;

    private static boolean DEFAULT_APP_VISIBILITY = true;
    private static int DEFAULT_ORDER_NUMBER = -1;
    private static long DEFAULT_OPEN_COUNT = 1;

    // In-memory copy of open counts, so drawing and sorting don't hit SQLite every time.
    private static final Map<String, Long> sOpenCounts = new HashMap<>();
    // identifier -> visible, mirrors the DB so drawing and lists never query SQLite per app
    private static final Map<String, Boolean> sVisible = new HashMap<>();
    private static boolean sOpenCountsLoaded = false;
    // DB writes go here instead of the main thread (upstream issue #15).
    private static final ExecutorService sDbWriter = Executors.newSingleThreadExecutor();
    // Guards every find-then-insert so two threads cannot create duplicate rows for one app.
    private static final Object sDbLock = new Object();

    // Load the open-count cache on the background thread at app start, so the first draw doesn't read SQLite.
    public static void preloadOpenCounts() {
        sDbWriter.execute(new Runnable() {
            @Override
            public void run() {
                List<AppPersistent> all = AppPersistent.listAll(AppPersistent.class); // slow part, no lock held
                synchronized (AppPersistent.class) {
                    if (sOpenCountsLoaded) {
                        return; // someone loaded it meanwhile (and may have counted launches since)
                    }
                    for (AppPersistent appPersistent : all) {
                        sOpenCounts.put(appPersistent.getIdentifier(), appPersistent.getOpenCount());
                        sVisible.put(appPersistent.getIdentifier(), appPersistent.isAppVisible());
                    }
                    sOpenCountsLoaded = true;
                }
            }
        });
    }

    private static void ensureOpenCountsLoaded() {
        if (sOpenCountsLoaded) {
            return;
        }
        List<AppPersistent> all = AppPersistent.listAll(AppPersistent.class);
        for (AppPersistent appPersistent : all) {
            sOpenCounts.put(appPersistent.getIdentifier(), appPersistent.getOpenCount());
            sVisible.put(appPersistent.getIdentifier(), appPersistent.isAppVisible());
        }
        sOpenCountsLoaded = true;
    }

    private static synchronized void cacheNewRecord(String identifier) {
        if (sOpenCountsLoaded && !sOpenCounts.containsKey(identifier)) {
            sOpenCounts.put(identifier, 0L); // hide / order rows: not opened yet
        }
    }

    public AppPersistent(String packageName, String name, long openCount, int orderNumber, boolean appVisible) {
        this.mPackageName = packageName;
        this.mName = name;
        this.mIdentifier = AppPersistent.generateIdentifier(packageName, name);
        this.mOpenCount = openCount;
        this.mOrderNumber = orderNumber;
        this.mAppVisible = appVisible;
    }

    public String getPackageName() {
        return mPackageName;
    }

    public void setPackageName(String packageName) {
        this.mPackageName = packageName;
        this.mIdentifier =
                AppPersistent.generateIdentifier(this.mPackageName, this.mName);
    }

    public String getName() {
        return mName;
    }

    public void setName(String name) {
        mName = name;
        this.mIdentifier =
                AppPersistent.generateIdentifier(this.mPackageName, this.mName);
    }

    public String getIdentifier() {
        return mIdentifier;
    }

    public long getOpenCount() {
        return mOpenCount;
    }

    public void setOpenCount(long openCount) {
        this.mOpenCount = openCount;
    }

    public int getOrderNumber() {
        return mOrderNumber;
    }

    public void setOrderNumber(int orderNumber) {
        this.mOrderNumber = orderNumber;
    }

    public boolean isAppVisible() {
        return mAppVisible;
    }

    public void setAppVisible(boolean appVisible) {
        this.mAppVisible = appVisible;
    }

    @Override
    public String toString() {
        return "AppPersistent{" +
                "mPackageName='" + mPackageName + '\'' +
                ", mName='" + mName + '\'' +
                ", mIdentifier='" + mIdentifier + '\'' +
                ", mOpenCount=" + mOpenCount +
                ", mOrderNumber=" + mOrderNumber +
                ", mAppVisible=" + mAppVisible +
                '}';
    }

    public static String generateIdentifier(String packageName, String name) {
        return packageName + "-" + name;
    }

    public static void incrementAppCount(final String packageName, final String name) {
        final String identifier = AppPersistent.generateIdentifier(packageName, name);
        synchronized (AppPersistent.class) {
            ensureOpenCountsLoaded();
            Long count = sOpenCounts.get(identifier);
            sOpenCounts.put(identifier, count == null ? DEFAULT_OPEN_COUNT : count + 1);
        }
        sDbWriter.execute(new Runnable() {
            @Override
            public void run() {
                incrementAppCountInDb(packageName, name, identifier);
            }
        });
    }

    private static void incrementAppCountInDb(String packageName, String name, String identifier) {
        synchronized (sDbLock) {
            incrementAppCountInDbLocked(packageName, name, identifier);
        }
    }

    private static void incrementAppCountInDbLocked(String packageName, String name, String identifier) {
        AppPersistent appPersistent = Select.from(AppPersistent.class).where(Condition.prop(NamingHelper.toSQLNameDefault("mIdentifier")).eq(identifier)).first();
        if (appPersistent != null) {
            appPersistent.setOpenCount(appPersistent.getOpenCount() + 1);
            appPersistent.save();
        } else {
            AppPersistent newAppPersistent = new AppPersistent(packageName, name, DEFAULT_OPEN_COUNT, DEFAULT_ORDER_NUMBER, DEFAULT_APP_VISIBILITY);
            newAppPersistent.save();
        }
    }

    public static void setAppOrderNumber(String packageName, String name, int orderNumber) {
        synchronized (sDbLock) {
            setAppOrderNumberLocked(packageName, name, orderNumber);
        }
    }

    private static void setAppOrderNumberLocked(String packageName, String name, int orderNumber) {
        String identifier = AppPersistent.generateIdentifier(packageName, name);
        AppPersistent appPersistent = Select.from(AppPersistent.class).where(Condition.prop(NamingHelper.toSQLNameDefault("mIdentifier")).eq(identifier)).first();
        if (appPersistent != null) {
            appPersistent.setOrderNumber(orderNumber);
            appPersistent.save();
        } else {
            AppPersistent newAppPersistent = new AppPersistent(packageName, name, 0L, DEFAULT_ORDER_NUMBER, DEFAULT_APP_VISIBILITY);
            newAppPersistent.save();
            cacheNewRecord(identifier);
        }
    }

    public static synchronized java.util.List<String> hiddenIdentifiers() {
        ensureOpenCountsLoaded();
        java.util.List<String> out = new java.util.ArrayList<>();
        for (Map.Entry<String, Boolean> e : sVisible.entrySet()) {
            if (!e.getValue()) {
                out.add(e.getKey());
            }
        }
        return out;
    }

    public static synchronized boolean getAppVisibility(String packageName, String name) {
        ensureOpenCountsLoaded();
        Boolean visible = sVisible.get(AppPersistent.generateIdentifier(packageName, name));
        return visible == null || visible;
    }

    public static void setAppVisibility(String packageName, String name, boolean mHideApp) {
        synchronized (AppPersistent.class) {
            ensureOpenCountsLoaded();
            sVisible.put(AppPersistent.generateIdentifier(packageName, name), mHideApp);
        }
        synchronized (sDbLock) {
            setAppVisibilityLocked(packageName, name, mHideApp);
        }
    }

    private static void setAppVisibilityLocked(String packageName, String name, boolean mHideApp) {
        String identifier = AppPersistent.generateIdentifier(packageName, name);
        AppPersistent appPersistent = Select.from(AppPersistent.class).where(Condition.prop(NamingHelper.toSQLNameDefault("mIdentifier")).eq(identifier)).first();
        if (appPersistent != null) {
            appPersistent.setAppVisible(mHideApp);
            appPersistent.save();
        } else {
            AppPersistent newAppPersistent = new AppPersistent(packageName, name, 0L, DEFAULT_ORDER_NUMBER, mHideApp);
            newAppPersistent.save();
            cacheNewRecord(identifier);
        }
    }

    // Settings > Clear usage history: every app back to 0 opens (memory now, database in the background)
    public static void clearOpenCounts() {
        synchronized (AppPersistent.class) {
            for (Map.Entry<String, Long> e : sOpenCounts.entrySet()) {
                e.setValue(0L);
            }
        }
        sDbWriter.execute(new Runnable() {
            @Override
            public void run() {
                synchronized (sDbLock) {
                    AppPersistent.executeQuery("UPDATE " + NamingHelper.toSQLName(AppPersistent.class)
                            + " SET " + NamingHelper.toSQLNameDefault("mOpenCount") + " = 0");
                }
            }
        });
    }

    public static synchronized long getAppOpenCount(String packageName, String name) {
        ensureOpenCountsLoaded();
        Long count = sOpenCounts.get(AppPersistent.generateIdentifier(packageName, name));
        return count == null ? 0 : count;
    }
}