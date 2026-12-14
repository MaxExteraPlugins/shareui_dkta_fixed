package com.exteraplugins.shareui_dkta_fixed;

import android.content.Context;
import android.os.PowerManager;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

public class Main {
    private static final String TAG = "ShareuiDktaFixed";
    private static volatile boolean loaded = false;
    private static volatile boolean enabled = true;
    private static volatile boolean wakeLockEnabled = true;

    private static final List<XC_MethodHook.Unhook> hooks = new ArrayList<XC_MethodHook.Unhook>();
    private static PowerManager.WakeLock wakeLock = null;
    private static Field fLoadingCancelled;
    private static Field fPutInDownloadsStore;
    private static Field fCurrentAccount;
    private static Method mDcGetInstance;
    private static Method mDcStartDownloadFile;
    private static Method mIsStickerDocument;
    private static Method mIsAnimatedStickerDocument;
    private static Method mIsVideoSticker;
    private static Field fAppContext;
    private static Field fDownloadingFiles;

    public static synchronized void load() {
        if (loaded) return;
        loaded = true;
        Log.d(TAG, "Loading native hooks...");
        installHooks();
    }

    public static synchronized void unload() {
        Log.d(TAG, "Unloading native hooks...");
        for (XC_MethodHook.Unhook unhook : hooks) {
            try {
                unhook.unhook();
            } catch (Throwable ignored) {}
        }
        hooks.clear();
        releaseWakeLock();
        loaded = false;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
        if (!enabled) {
            releaseWakeLock();
        }
    }

    public static void setWakeLockEnabled(boolean value) {
        wakeLockEnabled = value;
        if (!wakeLockEnabled) {
            releaseWakeLock();
        }
    }

    private static void initReflection(Class<?> moClass, Class<?> docClass) {
        try {
            if (fLoadingCancelled == null && moClass != null) {
                try {
                    fLoadingCancelled = moClass.getField("loadingCancelled");
                } catch (Throwable ignored) {
                    fLoadingCancelled = moClass.getDeclaredField("loadingCancelled");
                }
                fLoadingCancelled.setAccessible(true);
            }
        } catch (Throwable ignored) {}
        try {
            if (fPutInDownloadsStore == null && moClass != null) {
                try {
                    fPutInDownloadsStore = moClass.getField("putInDownloadsStore");
                } catch (Throwable ignored) {
                    fPutInDownloadsStore = moClass.getDeclaredField("putInDownloadsStore");
                }
                fPutInDownloadsStore.setAccessible(true);
            }
        } catch (Throwable ignored) {}
        try {
            if (fCurrentAccount == null) {
                Class<?> bcClass = Class.forName("org.telegram.messenger.BaseController");
                fCurrentAccount = bcClass.getDeclaredField("currentAccount");
                fCurrentAccount.setAccessible(true);
            }
        } catch (Throwable ignored) {}
        try {
            if (mDcGetInstance == null) {
                Class<?> dcClass = Class.forName("org.telegram.messenger.DownloadController");
                mDcGetInstance = dcClass.getMethod("getInstance", int.class);
                if (docClass != null && moClass != null) {
                    mDcStartDownloadFile = dcClass.getMethod("startDownloadFile", docClass, moClass);
                }
                try {
                    fDownloadingFiles = dcClass.getField("downloadingFiles");
                } catch (Throwable ignored) {
                    try {
                        fDownloadingFiles = dcClass.getDeclaredField("downloadingFiles");
                        fDownloadingFiles.setAccessible(true);
                    } catch (Throwable ignored2) {}
                }
            }
        } catch (Throwable ignored) {}
        try {
            if (moClass != null && docClass != null) {
                if (mIsStickerDocument == null) mIsStickerDocument = moClass.getMethod("isStickerDocument", docClass);
                if (mIsAnimatedStickerDocument == null) mIsAnimatedStickerDocument = moClass.getMethod("isAnimatedStickerDocument", docClass, boolean.class);
                if (mIsVideoSticker == null) mIsVideoSticker = moClass.getMethod("isVideoSticker", docClass);
            }
        } catch (Throwable ignored) {}
        try {
            if (fAppContext == null) {
                Class<?> appLoader = Class.forName("org.telegram.messenger.ApplicationLoader");
                fAppContext = appLoader.getDeclaredField("applicationContext");
                fAppContext.setAccessible(true);
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isStickerDoc(Object docObj) {
        if (docObj == null) return false;
        try {
            if (mIsStickerDocument != null && Boolean.TRUE.equals(mIsStickerDocument.invoke(null, docObj))) return true;
            if (mIsAnimatedStickerDocument != null && Boolean.TRUE.equals(mIsAnimatedStickerDocument.invoke(null, docObj, Boolean.TRUE))) return true;
            if (mIsVideoSticker != null && Boolean.TRUE.equals(mIsVideoSticker.invoke(null, docObj))) return true;
        } catch (Throwable ignored) {}
        return false;
    }

    private static void installHooks() {
        Class<?> moClass = null;
        Class<?> docClass = null;
        try { moClass = Class.forName("org.telegram.messenger.MessageObject"); } catch (Throwable ignored) {}
        try { docClass = Class.forName("org.telegram.tgnet.TLRPC$Document"); } catch (Throwable ignored) {}
        initReflection(moClass, docClass);

        // 1. Hook ChatMessageCell.cancelLoading(MessageObject)
        try {
            Class<?> cmcClass = Class.forName("org.telegram.ui.Cells.ChatMessageCell");
            final Class<?> finalMoClass = moClass;
            for (Method m : cmcClass.getDeclaredMethods()) {
                if ("cancelLoading".equals(m.getName())) {
                    Class<?>[] pTypes = m.getParameterTypes();
                    if (finalMoClass != null && pTypes.length == 1 && pTypes[0].isAssignableFrom(finalMoClass)) {
                        m.setAccessible(true);
                        hooks.add(XposedBridge.hookMethod(m, new XC_MethodHook() {
                            @Override
                            public void beforeHookedMethod(MethodHookParam param) {
                                if (!enabled) return;
                                Object msg = param.args[0];
                                if (msg != null) {
                                    try {
                                        if (fLoadingCancelled != null) {
                                            if (!fLoadingCancelled.getBoolean(msg)) {
                                                param.setResult(null);
                                            }
                                        } else {
                                            param.setResult(null);
                                        }
                                    } catch (Throwable ignored) {
                                        param.setResult(null);
                                    }
                                }
                            }
                        }));
                    }
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "Failed to hook ChatMessageCell.cancelLoading", t);
        }

        // 2. Hook FileLoader.cancelLoadFile to block automatic cancellations from UI lifecycle
        try {
            Class<?> flClass = Class.forName("org.telegram.messenger.FileLoader");
            for (Method m : flClass.getDeclaredMethods()) {
                if ("cancelLoadFile".equals(m.getName())) {
                    m.setAccessible(true);
                    hooks.add(XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        public void beforeHookedMethod(MethodHookParam param) {
                            if (!enabled) return;
                            if (param.args == null || param.args.length == 0) return;
                            StackTraceElement[] stack = Thread.currentThread().getStackTrace();
                            if (isAutoCancel(stack)) {
                                param.setResult(null);
                            }
                        }
                    }));
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "Failed to hook FileLoader.cancelLoadFile", t);
        }

        // 3. Hook FileLoader.changePriority to prevent dropping download priority to 0 (PRIORITY_VALUE_LOW)
        try {
            Class<?> flClass = Class.forName("org.telegram.messenger.FileLoader");
            for (Method m : flClass.getDeclaredMethods()) {
                if ("changePriority".equals(m.getName())) {
                    m.setAccessible(true);
                    hooks.add(XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        public void beforeHookedMethod(MethodHookParam param) {
                            if (!enabled) return;
                            try {
                                if (param.args != null && param.args.length > 0 && param.args[0] instanceof Integer) {
                                    int priority = ((Integer) param.args[0]).intValue();
                                    if (priority <= 0) {
                                        param.args[0] = Integer.valueOf(1);
                                    }
                                }
                            } catch (Throwable ignored) {}
                        }
                    }));
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "Failed to hook FileLoader.changePriority", t);
        }

        // 4. Hook FileLoader.loadFile for real message documents only (skip stickers/avatars/thumbnails)
        try {
            Class<?> flClass = Class.forName("org.telegram.messenger.FileLoader");
            final Class<?> finalMoClass = moClass;
            final Class<?> finalDocClass = docClass;
            for (Method m : flClass.getDeclaredMethods()) {
                if ("loadFile".equals(m.getName())) {
                    m.setAccessible(true);
                    hooks.add(XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        public void beforeHookedMethod(MethodHookParam param) {
                            if (!enabled || param.args == null) return;
                            try {
                                Object docObj = null;
                                Object moObj = null;
                                for (Object arg : param.args) {
                                    if (arg == null) continue;
                                    if (finalMoClass != null && finalMoClass.isAssignableFrom(arg.getClass())) {
                                        moObj = arg;
                                    } else if (finalDocClass != null && finalDocClass.isAssignableFrom(arg.getClass())) {
                                        docObj = arg;
                                    }
                                }
                                if (moObj == null || docObj == null || isStickerDoc(docObj)) {
                                    return;
                                }
                                if (fPutInDownloadsStore != null) {
                                    try { fPutInDownloadsStore.setBoolean(moObj, true); } catch (Throwable ignored) {}
                                }
                                if (fLoadingCancelled != null) {
                                    try { fLoadingCancelled.setBoolean(moObj, false); } catch (Throwable ignored) {}
                                }
                                if (mDcGetInstance != null && mDcStartDownloadFile != null) {
                                    int acc = 0;
                                    try {
                                        if (fCurrentAccount != null && param.thisObject != null) {
                                            acc = fCurrentAccount.getInt(param.thisObject);
                                        }
                                    } catch (Throwable ignored) {}
                                    try {
                                        Object dc = mDcGetInstance.invoke(null, Integer.valueOf(acc));
                                        if (dc != null) {
                                            mDcStartDownloadFile.invoke(dc, docObj, moObj);
                                        }
                                    } catch (Throwable ignored) {}
                                }
                                checkAndAcquireWakeLock();
                            } catch (Throwable ignored) {}
                        }
                    }));
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "Failed to hook FileLoader.loadFile", t);
        }

        // 5. Release WakeLock when DownloadController finishes active downloads
        try {
            Class<?> dcClass = Class.forName("org.telegram.messenger.DownloadController");
            XC_MethodHook finishHook = new XC_MethodHook() {
                @Override
                public void afterHookedMethod(MethodHookParam param) {
                    if (wakeLock == null || !wakeLock.isHeld()) return;
                    try {
                        if (fDownloadingFiles != null && param.thisObject != null) {
                            Object list = fDownloadingFiles.get(param.thisObject);
                            if (list instanceof java.util.Collection && ((java.util.Collection<?>) list).isEmpty()) {
                                releaseWakeLock();
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            };
            hooks.addAll(XposedBridge.hookAllMethods(dcClass, "onDownloadComplete", finishHook));
            hooks.addAll(XposedBridge.hookAllMethods(dcClass, "onDownloadFail", finishHook));
        } catch (Throwable ignored) {}
    }

    private static boolean isAutoCancel(StackTraceElement[] stack) {
        if (stack == null) return false;
        for (int i = 0; i < Math.min(stack.length, 30); i++) {
            String method = stack[i].getMethodName();
            String cls = stack[i].getClassName();

            // Explicit user actions: allow cancel!
            if ("didPressButton".equals(method) || "didPressMiniButton".equals(method) ||
                cls.contains("SearchDownloadsContainer") || "cancelDownloading".equals(method) ||
                "cancelAll".equals(method) || "cancelDownload".equals(method) ||
                "onCancelDownload".equals(method)) {
                return false;
            }

            // Automatic UI lifecycle cleanups: BLOCK cancel!
            if ("cancelLoading".equals(method) || "fileDetach".equals(method) ||
                "onPhotoClosed".equals(method) || "closePhoto".equals(method) ||
                "switchToNextIndex".equals(method) || "checkImageReceiversAttachState".equals(method) ||
                "onDetachedFromWindow".equals(method) || "onViewDetachedFromWindow".equals(method) ||
                "onFragmentDestroy".equals(method) || "onPause".equals(method) || "onStop".equals(method) ||
                "didDetachFromWindow".equals(method) || "clearImage".equals(method) ||
                "resetImage".equals(method)) {
                return true;
            }
        }
        return false;
    }

    public static synchronized void checkAndAcquireWakeLock() {
        if (!wakeLockEnabled) return;
        try {
            if (fAppContext == null) {
                Class<?> appLoader = Class.forName("org.telegram.messenger.ApplicationLoader");
                fAppContext = appLoader.getDeclaredField("applicationContext");
                fAppContext.setAccessible(true);
            }
            Context ctx = (Context) fAppContext.get(null);
            if (ctx == null) return;

            if (wakeLock == null) {
                PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "extera:shareui_dkta_fixed");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null) {
                if (wakeLock.isHeld()) {
                    wakeLock.release();
                }
                wakeLock.acquire(30 * 60 * 1000L); // 30 min safe guard per download burst
            }
        } catch (Throwable ignored) {}
    }

    public static synchronized void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
        } catch (Throwable ignored) {}
    }
}
