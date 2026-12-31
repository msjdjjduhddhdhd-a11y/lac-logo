package serverlogo;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import java.io.File;
import local.lacmods.api.LacPlugin;
import local.lacmods.api.PluginContext;

public final class ServerLogoPlugin implements LacPlugin, Application.ActivityLifecycleCallbacks {

    // ====== ปรับแต่งโลโก้ได้ตรงนี้ ======
    private static final int LOGO_SIZE_DP = 64;          // ขนาดโลโก้ (dp)
    private static final int MARGIN_TOP_DP = 16;         // ระยะห่างขอบบน (dp)
    private static final int MARGIN_SIDE_DP = 16;        // ระยะห่างขอบซ้าย/ขวา (dp)
    private static final float LOGO_ALPHA = 0.90f;       // ความโปร่งใส 0.0f - 1.0f
    private static final int LOGO_GRAVITY = Gravity.TOP | Gravity.START; // มุมบนซ้าย (เปลี่ยนเป็น Gravity.END เพื่อไว้ขวา)
    private static final String CUSTOM_LOGO_FILE = "logo.png"; // วางไฟล์ logo.png ในโฟลเดอร์ข้อมูลปลั๊กอินเพื่อเปลี่ยนรูปได้
    // =====================================

    private static final String OVERLAY_TAG = "lacmod_server_logo_overlay";

    private PluginContext ctx;
    private Application app;
    private Bitmap logoBitmap;
    private Activity currentActivity;
    private ImageView overlayView;
    private boolean running;

    @Override
    public void onStart(PluginContext context) {
        this.ctx = context;
        this.running = true;

        try {
            logoBitmap = loadLogoBitmap(context);
            Activity act = context.activity();
            if (act != null) {
                app = act.getApplication();
                if (app != null) {
                    app.registerActivityLifecycleCallbacks(this);
                }
                attachLater(act);
            }
            context.log("ServerLogoPlugin started");
        } catch (Throwable t) {
            context.log("ServerLogoPlugin start error: " + t);
        }
    }

    @Override
    public void onStop() {
        running = false;
        if (app != null) {
            try {
                app.unregisterActivityLifecycleCallbacks(this);
            } catch (Throwable ignored) {}
            app = null;
        }
        if (ctx != null && ctx.mainHandler() != null) {
            final ImageView viewToRemove = overlayView;
            overlayView = null;
            ctx.mainHandler().post(new Runnable() {
                @Override
                public void run() {
                    removeViewSafely(viewToRemove);
                }
            });
        } else {
            removeViewSafely(overlayView);
            overlayView = null;
        }
        currentActivity = null;
        if (logoBitmap != null && !logoBitmap.isRecycled()) {
            logoBitmap.recycle();
        }
        logoBitmap = null;
    }

    private Bitmap loadLogoBitmap(PluginContext context) {
        // 1) ลองโหลดไฟล์ logo.png จาก dataDirectory() ก่อน (เปลี่ยนรูปได้โดยไม่ต้องคอมไพล์ใหม่)
        try {
            File dir = context.dataDirectory();
            if (dir != null) {
                File customFile = new File(dir, CUSTOM_LOGO_FILE);
                if (customFile.isFile()) {
                    Bitmap custom = BitmapFactory.decodeFile(customFile.getAbsolutePath());
                    if (custom != null) {
                        context.log("Loaded custom logo from " + customFile.getAbsolutePath());
                        return custom;
                    }
                }
            }
        } catch (Throwable t) {
            context.log("Custom logo load failed, using embedded logo: " + t);
        }

        // 2) ใช้โลโก้เริ่มต้นที่ฝังอยู่ในปลั๊กอิน
        StringBuilder sb = new StringBuilder();
        for (String part : EMBEDDED_LOGO_BASE64_PARTS) {
            sb.append(part);
        }
        byte[] decoded = Base64.decode(sb.toString(), Base64.DEFAULT);
        return BitmapFactory.decodeByteArray(decoded, 0, decoded.length);
    }

    private void attachLater(final Activity activity) {
        if (!running || activity == null || ctx == null || ctx.mainHandler() == null) {
            return;
        }
        ctx.mainHandler().post(new Runnable() {
            @Override
            public void run() {
                attachOnUiThread(activity);
            }
        });
    }

    private void attachOnUiThread(Activity activity) {
        if (!running || activity == null || activity.isFinishing() || logoBitmap == null) {
            return;
        }
        try {
            View decor = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
            if (!(decor instanceof FrameLayout)) {
                return;
            }
            FrameLayout root = (FrameLayout) decor;

            // ป้องกันการสร้างซ้ำถ้าติดอยู่แล้วใน Activity เดิม
            View existing = root.findViewWithTag(OVERLAY_TAG);
            if (existing instanceof ImageView) {
                overlayView = (ImageView) existing;
                overlayView.setImageBitmap(logoBitmap);
                overlayView.bringToFront();
                currentActivity = activity;
                return;
            }

            if (overlayView != null) {
                removeViewSafely(overlayView);
                overlayView = null;
            }

            ImageView iv = new ImageView(activity);
            iv.setTag(OVERLAY_TAG);
            iv.setImageBitmap(logoBitmap);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setAlpha(LOGO_ALPHA);

            // ไม่ขวางการกดหน้าจอเกม
            iv.setClickable(false);
            iv.setFocusable(false);
            iv.setFocusableInTouchMode(false);
            iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

            int sizePx = dp(activity, LOGO_SIZE_DP);
            int topPx = dp(activity, MARGIN_TOP_DP);
            int sidePx = dp(activity, MARGIN_SIDE_DP);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(sizePx, sizePx, LOGO_GRAVITY);
            lp.setMargins(sidePx, topPx, sidePx, topPx);

            root.addView(iv, lp);
            iv.bringToFront();

            overlayView = iv;
            currentActivity = activity;
        } catch (Throwable t) {
            if (ctx != null) {
                ctx.log("Attach logo overlay error: " + t);
            }
        }
    }

    private static void removeViewSafely(View v) {
        if (v == null) return;
        try {
            ViewGroup parent = (ViewGroup) v.getParent();
            if (parent != null) {
                parent.removeView(v);
            }
        } catch (Throwable ignored) {}
    }

    private static int dp(Activity activity, int dpValue) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dpValue,
            activity.getResources().getDisplayMetrics()
        ));
    }

    @Override
    public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}

    @Override
    public void onActivityStarted(Activity activity) {}

    @Override
    public void onActivityResumed(Activity activity) {
        attachLater(activity);
    }

    @Override
    public void onActivityPaused(Activity activity) {}

    @Override
    public void onActivityStopped(Activity activity) {}

    @Override
    public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}

    @Override
    public void onActivityDestroyed(Activity activity) {
        if (activity == currentActivity) {
            removeViewSafely(overlayView);
            overlayView = null;
            currentActivity = null;
        }
    }

    private static final String[] EMBEDDED_LOGO_BASE64_PARTS = new String[] {
        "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"
    };
}
