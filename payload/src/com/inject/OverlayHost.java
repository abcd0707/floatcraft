package com.inject;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

/**
 * 悬浮窗生命周期 + 首次启动自动跳转悬浮窗授权页。
 * - 系统悬浮模式：一直显示。
 * - 仅应用内模式：只在宿主 Activity 前台时显示。
 */
final class OverlayHost {
    private static final String TAG = "BOInject";
    private static final int RETRY_MS = 1500;
    private static final int MAX_ATTEMPTS = 120;
    private static final int POLL_MS = 700;

    private static OverlayPanel sPanel;
    private static Handler sHandler;
    private static Context sApp;
    private static Config sCfg;
    private static int sAttempts;
    private static boolean sStarted;
    private static boolean sUserHidden;
    private static boolean sAppVisible;
    private static boolean sPermRequested;
    private static ToolWindow sTool;
    private static ImageWindow sImage;
    private static NetWindow sNet;
    private static FileWindow sFiles;
    private static SettingsWindow sSettings;
    private static SpeedWindow sSpeed;
    private static PrefsWindow sPrefs;
    private static ToolMenuWindow sMenu;
    private static java.lang.ref.WeakReference<android.app.Activity> sActivity;

    static void start(Context ctx) {
        if (sStarted) {
            Log.i(TAG, "already started");
            return;
        }
        sStarted = true;
        sApp = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        sHandler = new Handler(Looper.getMainLooper());
        sCfg = Config.read(sApp);
        BoSettings.load(sApp);
        Ui.initDensity(sApp);
        sCurrentLand = isLandscape();
        sLandInit = true;
        registerRotationHandler();
        startSizeWatch();
        Log.i(TAG, "start mode=" + sCfg.mode + " canDraw=" + canDraw(sApp));

        registerLifecycle();

        if (sCfg.mode == Config.MODE_SYSTEM) {
            sHandler.post(new Runnable() {
                @Override
                public void run() {
                    attachWhenAllowed();
                }
            });
        }
    }

    static boolean canDraw(Context c) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                return Settings.canDrawOverlays(c);
            } catch (Throwable t) {
                return false;
            }
        }
        return true;
    }

    /* ---------------- 自动申请权限 ---------------- */

    private static void maybeRequestOverlayPermission() {
        if (sPermRequested) return;
        if (canDraw(sApp)) return;
        sPermRequested = true;
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + sApp.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            sApp.startActivity(i);
            Log.i(TAG, "auto request overlay permission");
        } catch (Throwable t) {
            Log.e(TAG, "auto request failed", t);
            try {
                sApp.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable t2) {
                Log.e(TAG, "auto request fallback failed", t2);
            }
        }
    }

    /* ---------------- 生命周期 ---------------- */

    private static void registerLifecycle() {
        Application app = asApplication(sApp);
        if (app == null) {
            Log.i(TAG, "no Application, fallback");
            if (sCfg.mode == Config.MODE_IN_APP) {
                startImportancePoll();
            }
            return;
        }
        try {
            app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                @Override
                public void onActivityCreated(Activity a, Bundle b) {
                }

                @Override
                public void onActivityStarted(Activity a) {
                }

                @Override
                public void onActivityResumed(Activity a) {
                    Log.i(TAG, "resumed " + a.getClass().getName());
                    sActivity = new java.lang.ref.WeakReference<Activity>(a);
                    sAppVisible = true;
                    maybeRequestOverlayPermission();
                    attachWhenAllowed();
                }

                @Override
                public void onActivityPaused(Activity a) {
                    sAppVisible = false;
                    if (sCfg.mode == Config.MODE_IN_APP) {
                        Log.i(TAG, "paused, hide");
                        hidePanel();
                    }
                }

                @Override
                public void onActivityStopped(Activity a) {
                }

                @Override
                public void onActivitySaveInstanceState(Activity a, Bundle b) {
                }

                @Override
                public void onActivityDestroyed(Activity a) {
                }
            });
            Log.i(TAG, "lifecycle callbacks registered");
        } catch (Throwable t) {
            Log.e(TAG, "register lifecycle failed", t);
            if (sCfg.mode == Config.MODE_IN_APP) startImportancePoll();
        }
    }

    private static Application asApplication(Context ctx) {
        try {
            Object o = ctx.getApplicationContext();
            if (o instanceof Application) return (Application) o;
            if (ctx instanceof Application) return (Application) ctx;
        } catch (Throwable ignore) {
        }
        return null;
    }

    /* ---------------- 显示控制 ---------------- */

    private static void attachWhenAllowed() {
        if (sUserHidden) return;
        if (sTool != null && sTool.isShown()) return;
        if (sImage != null && sImage.isShown()) return;
        if (sMenu != null && sMenu.isShown()) return;
        if (sNet != null && sNet.isShown()) return;
        if (sFiles != null && sFiles.isShown()) return;
        if (sSettings != null && sSettings.isShown()) return;
        if (sSpeed != null && sSpeed.isShown()) return;
        if (sPrefs != null && sPrefs.isShown()) return;
        if (sCfg.mode == Config.MODE_IN_APP && !sAppVisible) return;
        if (sPanel != null && sPanel.isShown()) return;
        if (!canDraw(sApp)) {
            if (sAttempts < MAX_ATTEMPTS) {
                if (sAttempts % 20 == 0) {
                    Log.i(TAG, "waiting overlay permission, attempts=" + sAttempts);
                }
                sAttempts++;
                sHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        attachWhenAllowed();
                    }
                }, RETRY_MS);
            }
            return;
        }
        try {
            if (sPanel == null) sPanel = new OverlayPanel(sApp);
            sPanel.show();
            Log.i(TAG, "overlay shown");
        } catch (Throwable t) {
            Log.e(TAG, "show failed", t);
            sHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    attachWhenAllowed();
                }
            }, 600);
        }
    }

    private static void startImportancePoll() {
        sHandler.post(new Runnable() {
            @Override
            public void run() {
                boolean visible = selfProcessVisible();
                if (visible != sAppVisible) {
                    sAppVisible = visible;
                    if (visible) {
                        attachWhenAllowed();
                    } else {
                        hidePanel();
                    }
                }
                sHandler.postDelayed(this, POLL_MS);
            }
        });
    }

    private static boolean selfProcessVisible() {
        try {
            ActivityManager am = (ActivityManager) sApp.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return false;
            for (ActivityManager.RunningAppProcessInfo p : am.getRunningAppProcesses()) {
                if (p.pid == android.os.Process.myPid()) {
                    return p.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE;
                }
            }
        } catch (Throwable t) {
            Log.i(TAG, "importance: " + t);
        }
        return false;
    }

    private static void hidePanel() {
        if (sPanel != null) {
            try {
                sPanel.hide();
            } catch (Throwable t) {
                Log.i(TAG, "hide: " + t);
            }
        }
    }

    /** 点悬浮球：先弹出工具列表。 */
    private static boolean sRotationRegistered;
    private static Runnable sSizeWatch;
    private static android.os.Handler sSizeHandler;
    private static int sLastW = -1, sLastH = -1;
    private static boolean sLastLand;
    private static volatile boolean sCurrentLand;
    private static volatile boolean sLandInit;

    private static void startSizeWatch() {
        if (sSizeWatch != null) return;
        sSizeHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        sSizeWatch = new Runnable() {
            @Override
            public void run() {
                try {
                    android.util.DisplayMetrics m = Ui.realMetrics(sApp);
                    boolean land = isLandscape();
                    if (sLastW < 0 || m.widthPixels != sLastW || m.heightPixels != sLastH
                            || land != sLastLand) {
                        sLastW = m.widthPixels;
                        sLastH = m.heightPixels;
                        sLastLand = land;
                        relayoutAll();
                    }
                } catch (Throwable ignore) {
                }
                sSizeHandler.postDelayed(this, 800);
            }
        };
        sSizeHandler.post(sSizeWatch);
    }

    private static void registerRotationHandler() {
        if (sRotationRegistered || sApp == null) return;
        sRotationRegistered = true;
        try {
            sApp.registerComponentCallbacks(new android.content.ComponentCallbacks2() {
                @Override
                public void onConfigurationChanged(android.content.res.Configuration cfg) {
                    try {
                        sCurrentLand = cfg.orientation
                                == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
                        sLandInit = true;
                    } catch (Throwable ignore) {
                    }
                    relayoutAll();
                }

                @Override
                public void onLowMemory() {
                }

                @Override
                public void onTrimMemory(int level) {
                }
            });
        } catch (Throwable t) {
            Log.i(TAG, "register rotation: " + t);
        }
    }

    private static void relayoutAll() {
        try {
            if (sTool != null) sTool.rebuild();
            if (sImage != null) sImage.rebuild();
            if (sNet != null) sNet.rebuild();
            if (sFiles != null) sFiles.rebuild();
            if (sSettings != null) sSettings.rebuild();
            if (sSpeed != null) sSpeed.rebuild();
            if (sMenu != null) sMenu.rebuild();
            if (sPanel != null) sPanel.relayout();
        } catch (Throwable t) {
            Log.i(TAG, "relayoutAll: " + t);
        }
    }

    static boolean isLandscape() {
        return Ui.rawLandscape(sApp);
    }

    static String dumpWindows() {
        StringBuilder sb = new StringBuilder();
        if (sTool != null) sb.append(sTool.dumpInfo()).append('\n');
        if (sImage != null) sb.append(sImage.dumpInfo()).append('\n');
        if (sNet != null) sb.append(sNet.dumpInfo()).append('\n');
        if (sFiles != null) sb.append(sFiles.dumpInfo()).append('\n');
        if (sSettings != null) sb.append(sSettings.dumpInfo()).append('\n');
        if (sSpeed != null) sb.append(sSpeed.dumpInfo()).append('\n');
        if (sMenu != null) sb.append(sMenu.dumpInfo()).append('\n');
        return sb.toString();
    }

    static void openMenu() {
        try {
            if (sMenu == null) sMenu = new ToolMenuWindow(sApp);
            sMenu.show();
            if (sMenu.isShown() && sPanel != null) sPanel.hide();
        } catch (Throwable t) {
            Log.e(TAG, "open menu failed", t);
        }
    }

    static void openSpeed() {
        try {
            if (sSpeed == null) sSpeed = new SpeedWindow(sApp);
            sSpeed.show();
            if (sSpeed.isShown() && sPanel != null) sPanel.hide();
        } catch (Throwable t) {
            Log.e(TAG, "open speed failed", t);
        }
    }

    static void closeSpeed() {
        try {
            if (sSpeed != null) sSpeed.hide();
        } catch (Throwable t) {
            Log.i(TAG, "close speed: " + t);
        }
        if (sCfg != null) attachWhenAllowed();
    }

    static void openPrefs() {
        try {
            if (sPrefs == null) sPrefs = new PrefsWindow(sApp);
            sPrefs.show();
            if (sPrefs.isShown() && sPanel != null) sPanel.hide();
        } catch (Throwable t) {
            Log.e(TAG, "open prefs failed", t);
        }
    }

    static void closePrefs() {
        try {
            if (sPrefs != null) sPrefs.hide();
        } catch (Throwable t) {
            Log.i(TAG, "close prefs: " + t);
        }
        if (sCfg != null) attachWhenAllowed();
    }

    static void openSettings() {
        try {
            if (sSettings == null) sSettings = new SettingsWindow(sApp);
            sSettings.show();
            if (sSettings.isShown() && sPanel != null) sPanel.hide();
        } catch (Throwable t) {
            Log.e(TAG, "open settings failed", t);
        }
    }

    static void closeSettings() {
        try {
            if (sSettings != null) sSettings.hide();
        } catch (Throwable t) {
            Log.i(TAG, "close settings: " + t);
        }
        if (sCfg != null) attachWhenAllowed();
    }

    /** 设置改了：把所有窗口销毁重建（主题/尺寸/背景都是创建时定死的） */
    static void applySettings() {
        boolean settingsOpen = sSettings != null && sSettings.isShown();
        try {
            if (sPanel != null) {
                sPanel.hide();
                sPanel = null;
            }
            if (sMenu != null) {
                sMenu.hide();
                sMenu = null;
            }
            if (sTool != null) {
                sTool.hide();
                sTool = null;
            }
            if (sImage != null) {
                sImage.hide();
                sImage = null;
            }
            if (sNet != null) {
                sNet.hide();
                sNet = null;
            }
            if (sFiles != null) {
                sFiles.hide();
                sFiles = null;
            }
            if (sSettings != null) {
                sSettings.hide();
                sSettings = null;
            }
            if (sSpeed != null) {
                sSpeed.hide();
                sSpeed = null;
            }
            if (sPrefs != null) {
                sPrefs.hide();
                sPrefs = null;
            }
        } catch (Throwable t) {
            Log.i(TAG, "applySettings: " + t);
        }
        sAttempts = 0;
        if (settingsOpen) {
            openSettings();
        }
        if (sCfg != null) attachWhenAllowed();
    }

    static void openFiles() {
        try {
            if (sFiles == null) sFiles = new FileWindow(sApp);
            sFiles.show();
            if (sFiles.isShown() && sPanel != null) sPanel.hide();
        } catch (Throwable t) {
            Log.e(TAG, "open files failed", t);
        }
    }

    static void closeFiles() {
        try {
            if (sFiles != null) sFiles.hide();
        } catch (Throwable t) {
            Log.i(TAG, "close files: " + t);
        }
        if (sCfg != null) attachWhenAllowed();
    }

    static void openNet() {
        try {
            if (sNet == null) sNet = new NetWindow(sApp);
            sNet.show();
            if (sNet.isShown() && sPanel != null) sPanel.hide();
        } catch (Throwable t) {
            Log.e(TAG, "open net failed", t);
        }
    }

    static void closeNet() {
        try {
            if (sNet != null) sNet.hide();
        } catch (Throwable t) {
            Log.i(TAG, "close net: " + t);
        }
        if (sCfg != null) attachWhenAllowed();
    }

    static void closeMenu() {
        try {
            if (sMenu != null) sMenu.hide();
        } catch (Throwable t) {
            Log.i(TAG, "close menu: " + t);
        }
        if (sCfg != null) attachWhenAllowed();
    }

    /** 打开悬浮式内存工具面板（不暂停宿主）。 */
    static void openTool() {
        try {
            if (sTool == null) sTool = new ToolWindow(sApp);
            sTool.show();
            if (sTool.isShown() && sPanel != null) {
                sPanel.hide();
            }
        } catch (Throwable t) {
            Log.e(TAG, "open tool failed", t);
        }
    }

    /** 打开独立的「内存图片」悬浮窗。 */
    static void openImage() {
        try {
            if (sImage == null) sImage = new ImageWindow(sApp);
            sImage.show();
            if (sImage.isShown() && sPanel != null) sPanel.hide();
        } catch (Throwable t) {
            Log.e(TAG, "open image failed", t);
        }
    }

    static void closeImage() {
        try {
            if (sImage != null) sImage.hide();
        } catch (Throwable t) {
            Log.i(TAG, "close image: " + t);
        }
        if (sCfg != null) attachWhenAllowed();
    }

    static void closeTool() {
        try {
            if (sTool != null) sTool.hide();
        } catch (Throwable t) {
            Log.i(TAG, "close tool: " + t);
        }
        if (sCfg != null) attachWhenAllowed();
    }

    static Activity currentActivity() {
        return sActivity == null ? null : sActivity.get();
    }

    static void onUserHidden() {
        sUserHidden = true;
        sPanel = null;
        Log.i(TAG, "hidden by user");
    }
}
