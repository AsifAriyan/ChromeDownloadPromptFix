package io.github.asifariyan.chromedownloadpromptfix;

import android.app.Activity;
import android.os.Bundle;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Hides Chrome's "Download from this site? Make sure you trust..." confirmation dialog
 * (z == false) while keeping real Safe Browsing dangerous-file warnings (z == true) intact.
 */
public class ChromeHook implements IXposedHookLoadPackage {
    private static final String CHROME_PKG = "com.android.chrome";
    private static final String BRIDGE_CLASS =
            "org.chromium.chrome.browser.download.DangerousDownloadDialogBridge";

    private static final AtomicBoolean DIALOG_HOOKED = new AtomicBoolean(false);
    private static final AtomicBoolean BRIDGE_HOOKED = new AtomicBoolean(false);

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!CHROME_PKG.equals(lpparam.packageName)) {
            return;
        }

        tryHookSplit(lpparam.classLoader);

        // Chrome uses isolatedSplits=true; split_chrome.apk classes load on Activity creation.
        XposedHelpers.findAndHookMethod(
                Activity.class.getName(),
                lpparam.classLoader,
                "onCreate",
                Bundle.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.thisObject != null) {
                            tryHookSplit(param.thisObject.getClass().getClassLoader());
                        }
                    }
                });
    }

    private static void tryHookSplit(ClassLoader cl) {
        if (cl == null) {
            return;
        }

        if (!DIALOG_HOOKED.get()) {
            Class<?> knownDialogCls = findClassSafe("g67", cl);
            if (knownDialogCls != null) {
                hookDialogClassIfMatch(knownDialogCls);
            }
        }

        if (!BRIDGE_HOOKED.get()) {
            Class<?> bridgeCls = findClassSafe(BRIDGE_CLASS, cl);
            if (bridgeCls != null && BRIDGE_HOOKED.compareAndSet(false, true)) {
                hookBridgeFallback(bridgeCls);
            }
        }
    }

    private static Class<?> findClassSafe(String name, ClassLoader cl) {
        try {
            return Class.forName(name, false, cl);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean hookDialogClassIfMatch(Class<?> cls) {
        for (Method m : cls.getDeclaredMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (p.length == 7
                    && p[0] == Activity.class
                    && p[2] == String.class
                    && p[3] == long.class
                    && p[4] == String.class
                    && p[6] == boolean.class) {
                if (DIALOG_HOOKED.compareAndSet(false, true)) {
                    XposedBridge.hookAllMethods(
                            cls,
                            m.getName(),
                            new XC_MethodHook() {
                                @Override
                                protected void beforeHookedMethod(MethodHookParam param) {
                                    if (param.args != null
                                            && param.args.length == 7
                                            && Boolean.FALSE.equals(param.args[6])) {
                                        Object callback = param.args[5];
                                        if (callback != null) {
                                            XposedHelpers.callMethod(
                                                    callback, "onResult", Integer.valueOf(1));
                                        }
                                        param.setResult(null);
                                    }
                                }
                            });
                }
                return true;
            }
        }
        return false;
    }

    private static void hookBridgeFallback(Class<?> bridgeCls) {
        XposedBridge.hookAllMethods(
                bridgeCls,
                "showDialog",
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (DIALOG_HOOKED.get()
                                || param.args == null
                                || param.args.length != 7
                                || !Boolean.FALSE.equals(param.args[6])) {
                            return;
                        }
                        String downloadGuid = (String) param.args[1];
                        if (downloadGuid == null || param.thisObject == null) {
                            return;
                        }
                        discoverAndDismissFromBridge(param.thisObject, downloadGuid);
                    }
                });
    }

    private static void discoverAndDismissFromBridge(Object bridge, String downloadGuid) {
        for (Field f : bridge.getClass().getDeclaredFields()) {
            if (!Map.class.isAssignableFrom(f.getType())) {
                continue;
            }
            try {
                f.setAccessible(true);
                Object mapObj = f.get(bridge);
                if (!(mapObj instanceof Map)) {
                    continue;
                }
                Object holder = ((Map<?, ?>) mapObj).get(downloadGuid);
                if (holder == null) {
                    continue;
                }
                if (hookDialogClassIfMatch(holder.getClass())) {
                    dismissCurrentHolder(holder);
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void dismissCurrentHolder(Object holder) throws IllegalAccessException {
        Object callback = null;
        Object propertyModel = null;
        Object modalManager = null;

        for (Field f : holder.getClass().getDeclaredFields()) {
            f.setAccessible(true);
            Object val = f.get(holder);
            if (val == null) {
                continue;
            }
            String typeName = f.getType().getName();
            if ("org.chromium.base.Callback".equals(typeName)) {
                callback = val;
            } else if ("org.chromium.ui.modelutil.PropertyModel".equals(typeName)) {
                propertyModel = val;
            } else {
                modalManager = val;
            }
        }

        if (callback != null) {
            XposedHelpers.callMethod(callback, "onResult", Integer.valueOf(1));
        }
        if (modalManager != null && propertyModel != null) {
            for (Method m : modalManager.getClass().getDeclaredMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 2
                        && "org.chromium.ui.modelutil.PropertyModel".equals(p[0].getName())
                        && p[1] == int.class) {
                    try {
                        m.setAccessible(true);
                        m.invoke(modalManager, propertyModel, Integer.valueOf(1));
                        break;
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    }
}
