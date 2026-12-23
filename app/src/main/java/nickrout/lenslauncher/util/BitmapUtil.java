package nickrout.lenslauncher.util;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PaintFlagsDrawFilter;
import android.graphics.Path;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.os.Build;
import nickrout.lenslauncher.util.Settings;
import android.util.DisplayMetrics;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

/**
 * Created by nickrout on 2016/04/02.
 */
public class BitmapUtil {

    // Draw any icon as a circle. Adaptive icons: both layers full-bleed (the 108dp layer shows its middle 72dp),
    // then a circle mask, like a launcher with a round icon shape. Legacy icons: scaled to fill, circle mask.
    public static Bitmap roundIcon(Drawable drawable, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.setDrawFilter(new PaintFlagsDrawFilter(0, Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
        Path circle = new Path();
        circle.addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW);
        canvas.clipPath(circle);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && drawable instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) drawable;
            int inset = size / 4; // 108 vs 72: layers are 1.5x the visible area
            Drawable[] layers = {adaptive.getBackground(), adaptive.getForeground()};
            for (Drawable layer : layers) {
                if (layer != null) {
                    layer.setBounds(-inset, -inset, size + inset, size + inset);
                    layer.draw(canvas);
                }
            }
        } else {
            drawable.setBounds(0, 0, size, size);
            drawable.draw(canvas);
        }
        return out;
    }

    // Monochrome style: the app's own monochrome glyph (Android 13+ themed icons) in off-white on a graphite circle.
    // Apps without one: their normal round icon turned grey, so the grid still reads as one calm set.
    public static Bitmap monochromeIcon(Drawable drawable, int size) {
        if (Build.VERSION.SDK_INT >= 33 && drawable instanceof AdaptiveIconDrawable
                && ((AdaptiveIconDrawable) drawable).getMonochrome() != null) {
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            canvas.setDrawFilter(new PaintFlagsDrawFilter(0, Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setColor(0xFF1E1E21);
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, bg);
            Drawable mono = ((AdaptiveIconDrawable) drawable).getMonochrome().mutate();
            mono.setTint(0xFFF5F5F7);
            int inset = size / 4;
            mono.setBounds(-inset, -inset, size + inset, size + inset);
            mono.draw(canvas);
            return out;
        }
        return greyscale(roundIcon(drawable, size));
    }

    public static Bitmap greyscale(Bitmap src) {
        if (src == null) {
            return null;
        }
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        android.graphics.ColorMatrix m = new android.graphics.ColorMatrix();
        m.setSaturation(0f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setColorFilter(new android.graphics.ColorMatrixColorFilter(m));
        new Canvas(out).drawBitmap(src, 0, 0, p);
        return out;
    }

    // Circle-crop a bitmap (icon pack icons). Centre-crops to a square first so nothing is stretched.
    public static Bitmap circleCrop(Bitmap bitmap) {
        if (bitmap == null) {
            return null;
        }
        try {
            int side = Math.min(bitmap.getWidth(), bitmap.getHeight());
            Bitmap square = Bitmap.createBitmap(bitmap, (bitmap.getWidth() - side) / 2, (bitmap.getHeight() - side) / 2, side, side);
            return roundIcon(new BitmapDrawable(Resources.getSystem(), square), ROUND_ICON_SIZE_PX);
        } catch (Exception | OutOfMemoryError e) {
            e.printStackTrace();
            return null;
        }
    }

    // Old method - does not allow for adding options i.e. lower quality
    // Source: http://stackoverflow.com/questions/3035692/how-to-convert-a-drawable-to-a-bitmap
    public static Bitmap drawableToBitmap (Drawable drawable) {
        Bitmap bitmap = null;

        if (drawable instanceof BitmapDrawable) {
            BitmapDrawable bitmapDrawable = (BitmapDrawable) drawable;
            bitmapDrawable.setAntiAlias(true);
            bitmapDrawable.setDither(true);
            bitmapDrawable.setTargetDensity(Integer.MAX_VALUE);
            if(bitmapDrawable.getBitmap() != null) {
                return bitmapDrawable.getBitmap();
            }
        }

        if(drawable.getIntrinsicWidth() <= 0 || drawable.getIntrinsicHeight() <= 0) {
            bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888); // Single color bitmap will be created of 1x1 pixel
        } else {
            bitmap = Bitmap.createBitmap(drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight(), Bitmap.Config.ARGB_8888);
        }

        Canvas canvas = new Canvas(bitmap);
        drawable.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
        drawable.draw(canvas);
        return bitmap;
    }

    // Get bitmap from resource id, with quality options
    public static Bitmap resIdToBitmap(Resources res, int resId) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        options.inDither = false;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        options.inPreferQualityOverSpeed = true;
        try {
            return BitmapFactory.decodeResource(res, resId, options);
        } catch (OutOfMemoryError e1) {
            e1.printStackTrace();
            return null;
        }
    }

    // Get res id from app package name
    public static int packageNameToResId(PackageManager packageManager, String packageName) {
        try {
            ApplicationInfo applicationInfo = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA);
            return applicationInfo.icon;
        } catch (PackageManager.NameNotFoundException e) {
            e.printStackTrace();
            return -1;
        }
    }

    // Get bitmap from app package name
    public static Bitmap packageNameToBitmap(PackageManager packageManager, String packageName) {
        try {
            ApplicationInfo applicationInfo = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA);
            Resources resources = packageManager.getResourcesForApplication(applicationInfo);
            int appIconResId = applicationInfo.icon;
            return resIdToBitmap(resources, appIconResId);
        } catch (PackageManager.NameNotFoundException e) {
            e.printStackTrace();
            return null;
        }
    }

    // Pollex draws every icon as a circle so the usage halo matches its shape.
    public static final int ROUND_ICON_SIZE_PX = 168;

    // Get round bitmap from app package name (with res id)
    public static Bitmap packageNameToBitmap(Context context, PackageManager packageManager, String packageName, int resId) {
        return packageNameToBitmap(packageManager, packageName, resId,
                new Settings(context).getInt(Settings.KEY_ICON_STYLE, Settings.DEFAULT_ICON_STYLE));
    }

    // the same in a given icon style (0 original colours, 1 monochrome)
    public static Bitmap packageNameToBitmap(PackageManager packageManager, String packageName, int resId, int iconStyle) {
        Drawable drawable = packageNameToDrawable(packageManager, packageName, resId);
        if (drawable == null) {
            return null;
        }
        try {
            if (iconStyle == 1) {
                return monochromeIcon(drawable, ROUND_ICON_SIZE_PX);
            }
            return roundIcon(drawable, ROUND_ICON_SIZE_PX);
        } catch (Exception | OutOfMemoryError e) {
            // A badly packaged app must never take the whole launcher down; it just gets no icon (and is skipped).
            e.printStackTrace();
            return null;
        }
    }

    // The app's own icon as a Drawable, or null. Never throws: other apps' resources can fail in odd ways.
    public static Drawable packageNameToDrawable(PackageManager packageManager, String packageName, int resId) {
        Drawable drawable = null;
        if (resId != 0) {
            try {
                ApplicationInfo applicationInfo = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA);
                Resources resources = packageManager.getResourcesForApplication(applicationInfo);
                drawable = resources.getDrawableForDensity(resId, DisplayMetrics.DENSITY_XXXHIGH, null);
            } catch (Exception e) {
                drawable = null;
            }
        }
        if (drawable == null) {
            try {
                drawable = packageManager.getApplicationIcon(packageName);
            } catch (Exception e) {
                e.printStackTrace();
                drawable = null;
            }
        }
        return drawable;
    }

    // Square, unmasked bitmap of the app icon, for icon packs (they apply their own back/mask/front).
    public static Bitmap packageNameToRawBitmap(PackageManager packageManager, String packageName, int resId) {
        Drawable drawable = packageNameToDrawable(packageManager, packageName, resId);
        if (drawable == null) {
            return null;
        }
        try {
            Bitmap out = Bitmap.createBitmap(ROUND_ICON_SIZE_PX, ROUND_ICON_SIZE_PX, Bitmap.Config.ARGB_8888);
            drawable.setBounds(0, 0, ROUND_ICON_SIZE_PX, ROUND_ICON_SIZE_PX);
            drawable.draw(new Canvas(out));
            return out;
        } catch (Exception | OutOfMemoryError e) {
            e.printStackTrace();
            return null;
        }
    }
}
