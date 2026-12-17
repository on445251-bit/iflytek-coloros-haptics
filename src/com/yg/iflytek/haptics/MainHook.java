package com.yg.iflytek.haptics;

import android.app.BroadcastOptions;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Binder;
import android.os.CombinedVibration;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.IBinder;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Runs in system_server (package "android").
 *
 * Two complementary hooks:
 *  1. VibrationEffectConvertor.isInputMethodPackage(String) -> let ColorOS treat iFlytek
 *     as a supported IME so its native O-Haptics keyboard mapping (110/111/112) applies.
 *  2. VibratorManagerService.startVibrationLocked(SingleVibrationSession) -> fallback that
 *     rewrites short iFlytek StepSegment taps into OplusPrebakedSegment when the OEM
 *     converter did not already do it.
 */
public final class MainHook implements IXposedHookLoadPackage {
    private static final String TAG = "[IflytekColorOSHaptics] ";
    private static volatile boolean sActive;
    private static volatile String sReport = "等待系统服务加载";
    private static volatile ClassLoader sLoader;
    private static volatile Context sContext;
    private static volatile boolean sReceiverRegistered;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) {
        if (lp == null || lp.classLoader == null) return;
        String pkg = lp.packageName;
        if (!"android".equals(pkg) && !"system_server".equals(pkg)) return;
        sLoader = lp.classLoader;
        try {
            Class<?> convertor = XposedHelpers.findClassIfExists(
                    "com.android.server.vibrator.VibrationEffectConvertor", sLoader);
            if (convertor != null) {
                try {
                    XposedHelpers.findAndHookMethod(convertor, "isInputMethodPackage", String.class,
                            new XC_MethodHook() {
                                @Override protected void beforeHookedMethod(MethodHookParam p) {
                                    if (p.args[0] != null && Config.isIflytek((String) p.args[0])) {
                                        p.setResult(true);
                                    }
                                }
                            });
                    XposedBridge.log(TAG + "convertor.isInputMethodPackage hooked");
                    sReport = "已 Hook ColorOS 输入法识别；等待会话 Hook";
                } catch (Throwable t) {
                    XposedBridge.log(TAG + "convertor hook failed: " + t);
                }
            }

            Class<?> session = XposedHelpers.findClassIfExists(
                    "com.android.server.vibrator.SingleVibrationSession", sLoader);
            Class<?> vms = XposedHelpers.findClassIfExists(
                    "com.android.server.vibrator.VibratorManagerService", sLoader);
            if (session == null || vms == null) {
                sReport = "不兼容：未找到 VibratorManagerService / SingleVibrationSession";
                XposedBridge.log(TAG + sReport);
                return;
            }
            final Method getVibration = session.getMethod("getVibration");
            final Method getCaller = session.getMethod("getCallerInfo");
            XposedHelpers.findAndHookMethod(vms, "startVibrationLocked", session, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        Object hal = getVibration.invoke(p.args[0]);
                        Object caller = getCaller.invoke(p.args[0]);
                        if (hal == null || caller == null) return;
                        String opPkg = (String) XposedHelpers.getObjectField(caller, "opPkg");
                        if (!Config.isIflytek(opPkg)) return;
                        String reason = (String) XposedHelpers.getObjectField(caller, "reason");
                        if (Config.TEST_REASON.equals(reason)) return;
                        VibrationAttributes attrs = (VibrationAttributes) XposedHelpers.getObjectField(caller, "attrs");
                        if (attrs == null) return;
                        int usage = attrs.getUsage();
                        if (usage != VibrationAttributes.USAGE_TOUCH && usage != 82) return;

                        CombinedVibration old = (CombinedVibration) XposedHelpers.getObjectField(hal, "mEffectToPlay");
                        int wf = pickWaveform(old);
                        if (wf < 0) return; // complex effect, long effect, or already converted by ColorOS
                        CombinedVibration replacement = CombinedVibration.createParallel(buildOplusEffect(wf, 32L, 1600, true));
                        if (replacement == null) return;
                        XposedHelpers.setObjectField(hal, "mEffectToPlay", replacement);
                        sReport = "已接管 " + opPkg + " · 波形 " + wf + " · usage " + usage;
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + "hotpath error: " + t);
                    }
                }
            });
            try {
                XposedHelpers.findAndHookMethod(vms, "performHapticFeedbackWithEffect",
                        int.class, int.class, String.class, int.class, String.class,
                        IBinder.class, VibrationEffect.class, VibrationAttributes.class,
                        new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam p) {
                        try {
                            if (p.args == null) return;
                            boolean fromIflytek = false;
                            int effectIdx = -1;
                            for (int i = 0; i < p.args.length; i++) {
                                Object a = p.args[i];
                                if (a instanceof String && Config.isIflytek((String) a)) fromIflytek = true;
                                if (a instanceof VibrationEffect) effectIdx = i;
                            }
                            if (!fromIflytek || effectIdx < 0) return;
                            VibrationEffect kb = buildOplusEffect(111, 32L, 1600, true);
                            if (kb != null) {
                                p.args[effectIdx] = kb;
                                sReport = "已接管讯飞 HapticFeedback → ColorOS 键盘波形 111";
                            }
                        } catch (Throwable t) { XposedBridge.log(TAG + "hapticFeedback hook err: " + t); }
                    }
                });
                XposedBridge.log(TAG + "performHapticFeedbackWithEffect hooked");
            } catch (Throwable t) {
                XposedBridge.log(TAG + "performHapticFeedback hook unavailable: " + t);
            }

            sActive = true;
            sReport = "Hook 已启用：讯飞按键短震 → ColorOS 预烘焙触感";
            XposedBridge.log(TAG + "startVibrationLocked hooked");

            try {
                XposedHelpers.findAndHookMethod(vms, "systemReady", new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam p) {
                        try { initService(XposedHelpers.getObjectField(p.thisObject, "mContext")); }
                        catch (Throwable t) { XposedBridge.log(TAG + "systemReady err: " + t); }
                    }
                });
            } catch (Throwable t) {
                XposedBridge.log(TAG + "systemReady hook failed: " + t);
            }
        } catch (Throwable t) {
            sReport = "模块初始化异常：" + t;
            XposedBridge.log(TAG + t);
        }
    }

    private static void initService(Object rawContext) {
        try {
            if (!(rawContext instanceof Context)) return;
            if (sReceiverRegistered) { sContext = (Context) rawContext; return; }
            final Context ctx = (Context) rawContext;
            sContext = ctx;
            BroadcastReceiver r = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    if (i == null || !Config.ACTION_QUERY.equals(i.getAction())) return;
                    String from = i.getStringExtra(Config.EXTRA_FROM);
                    if (!Config.PKG.equals(from)) return;
                    Intent out = new Intent(Config.ACTION_STATE);
                    out.setPackage(Config.PKG);
                    out.putExtra(Config.EXTRA_ACTIVE, sActive);
                    out.putExtra(Config.EXTRA_LOG, sReport);
                    long id = Binder.clearCallingIdentity();
                    try {
                        ctx.sendBroadcast(out, null,
                                BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle());
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + "reply err: " + t);
                    } finally {
                        Binder.restoreCallingIdentity(id);
                    }
                }
            };
            ctx.registerReceiver(r, new IntentFilter(Config.ACTION_QUERY), Context.RECEIVER_EXPORTED);
            sReceiverRegistered = true;
            XposedBridge.log(TAG + "query receiver ready");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "initService error: " + t);
        }
    }

    /**
     * Inspect the current effect.
     * @return 110/111/112 to build a ColorOS prebaked replacement, or -1 for "leave untouched".
     */
    private static int pickWaveform(CombinedVibration cv) {
        if (cv == null) return -1;
        try {
            // Already produced by ColorOS converter: keep the OEM result.
            if (containsOplusPrebaked(cv)) return -1;
            Object ve = XposedHelpers.callMethod(cv, "getEffect");
            Object rawSegs = XposedHelpers.callMethod(ve, "getSegments");
            if (!(rawSegs instanceof List)) return -1;
            List<?> segs = (List<?>) rawSegs;
            if (segs.isEmpty() || segs.size() > 8) return -1;
            long total = 0;
            for (Object seg : segs) {
                if (seg == null || !seg.getClass().getName().endsWith("StepSegment")) return -1;
                long d = ((Long) XposedHelpers.callMethod(seg, "getDuration"));
                float amp = ((Float) XposedHelpers.callMethod(seg, "getAmplitude"));
                if (d <= 0 || amp <= 0f) return -1;
                total += d;
                if (total > 102) return -1;
            }
            if (total <= 12) return 110;
            if (total <= 52) return 111;
            return 112;
        } catch (Throwable t) {
            return -1;
        }
    }

    private static boolean containsOplusPrebaked(CombinedVibration cv) {
        try {
            Object ve = XposedHelpers.callMethod(cv, "getEffect");
            Object raw = XposedHelpers.callMethod(ve, "getSegments");
            if (!(raw instanceof List)) return false;
            for (Object seg : (List<?>) raw) {
                if (seg != null && seg.getClass().getName().endsWith("OplusPrebakedSegment")) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static VibrationEffect buildOplusEffect(int waveform, long duration, int strength, boolean rtp) {
        try {
            ClassLoader cl = sLoader;
            Class<?> segCls = Class.forName("android.os.vibrator.OplusPrebakedSegment", false, cl);
            Constructor<?> ctor = segCls.getDeclaredConstructor(int.class, long.class, int.class, boolean.class);
            ctor.setAccessible(true);
            Object seg = ctor.newInstance(waveform, duration, strength, rtp);
            try { XposedHelpers.callMethod(seg, "setDefaultUsage", VibrationAttributes.USAGE_TOUCH); }
            catch (Throwable ignored) {}
            Class<?> composedCls = Class.forName("android.os.VibrationEffect$Composed", false, cl);
            Constructor<?> cc = composedCls.getDeclaredConstructor(List.class, int.class);
            cc.setAccessible(true);
            return (VibrationEffect) cc.newInstance(Collections.singletonList(seg), -1);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "buildOplusEffect failed: " + t);
            return null;
        }
    }
}
