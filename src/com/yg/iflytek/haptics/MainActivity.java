package com.yg.iflytek.haptics;

import android.app.Activity;
import android.app.BroadcastOptions;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Insets;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private TextView status;
    private BroadcastReceiver receiver;
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        final int pad = dp(20);
        root.setPadding(pad, pad, pad, pad);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(pad + i.left, pad + i.top, pad + i.right, pad + i.bottom);
            return insets;
        });
        TextView title = new TextView(this);
        title.setText("讯飞输入法 × ColorOS 原生触感");
        title.setTextSize(22); title.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView help = new TextView(this);
        help.setText("\n作用：在讯飞输入法按键时沿用 ColorOS 的 O-Haptics 预烘焙波形（轻/中/强），不再使用输入法自带的普通震动。\n\n启用步骤\n1. 安装 LSPosed（或兼容 Xposed API 93 的框架）。\n2. 启用本模块，作用域勾选「系统框架（android / system_server）」。\n3. 重启手机，或重启 system_server。\n4. 在讯飞输入法内打开按键震动，强度调到中档；建议关闭按键音后对比手感。\n\n说明\n• 只处理包名前缀 com.iflytek.inputmethod 的短触感（≤102ms）。\n• 不接管长振动、铃声、通知与其它应用。\n• 若讯飞使用自定义 RichTap 波形或关闭了按键反馈，本模块不会强制产生震动。\n• 不同 ColorOS 版本的类名可能变化；状态页会显示当前 Hook 是否成功。\n");
        help.setTextSize(15); help.setLineSpacing(4, 1f);
        root.addView(help, new LinearLayout.LayoutParams(-1, -2));
        Button check = new Button(this);
        check.setText("检查 Hook 状态");
        check.setOnClickListener(v -> query());
        root.addView(check, new LinearLayout.LayoutParams(-1, -2));
        status = new TextView(this);
        status.setText("状态：点击上方按钮检查");
        status.setTextSize(15);
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (i != null && Config.ACTION_STATE.equals(i.getAction())) {
                    boolean active = i.getBooleanExtra(Config.EXTRA_ACTIVE, false);
                    String log = i.getStringExtra(Config.EXTRA_LOG);
                    status.setText("状态：" + (active ? "已启用" : "未启用") + "\n" + (log == null ? "" : log));
                }
            }
        };
        registerReceiver(receiver, new IntentFilter(Config.ACTION_STATE), Context.RECEIVER_EXPORTED);
    }

    private void query() {
        Intent i = new Intent(Config.ACTION_QUERY);
        i.setPackage("android");
        i.putExtra(Config.EXTRA_FROM, getPackageName());
        sendBroadcast(i, null, BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle());
        status.setText("已发送查询，等待系统服务回应…");
        getWindow().getDecorView().postDelayed(() -> {
            if (status.getText().toString().startsWith("已发送")) {
                status.setText("状态：未收到 system_server 回应\n请确认模块已启用、作用域包含「系统框架」，并已重启手机。");
            }
        }, 2500);
    }
}
