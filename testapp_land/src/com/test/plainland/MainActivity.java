package com.test.plainland;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    private int count = 0;
    private long rare = 123400000L;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(dp(28), dp(16), dp(28), dp(16));
        root.setBackgroundColor(0xFF0E1B26);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("横屏测试");
        title.setTextSize(26);
        title.setTextColor(0xFFE8F3FF);
        left.addView(title);

        TextView sub = new TextView(this);
        sub.setText("com.test.plainland · 固定 landscape");
        sub.setTextSize(13);
        sub.setTextColor(0xFF8FB3D0);
        sub.setPadding(0, dp(6), 0, dp(18));
        left.addView(sub);

        final TextView status = new TextView(this);
        status.setText("点击次数：" + count);
        status.setTextSize(18);
        status.setTextColor(0xFF9BE7B0);
        status.setPadding(0, 0, 0, dp(10));
        left.addView(status);

        Button btn = mkButton("点我 +1", 0xFF2E7DF6);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                count++;
                status.setText("点击次数：" + count);
            }
        });
        left.addView(btn);

        final TextView rareView = new TextView(this);
        rareView.setText("稀有值：" + rare);
        rareView.setTextSize(17);
        rareView.setTextColor(0xFFFFD166);
        rareView.setPadding(0, dp(16), 0, dp(8));
        left.addView(rareView);

        Button rareBtn = mkButton("稀有值 +1000", 0xFF7C5CFF);
        rareBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                rare += 1000;
            }
        });
        left.addView(rareBtn);

        root.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        // 右侧放一排色块，方便观察悬浮窗在横屏右边缘的表现
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.HORIZONTAL);
        right.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < 4; i++) {
            View box = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xFF000000 | (0x30 + i * 0x30) << 16 | (0x60 + i * 0x20) << 8 | 0xC0);
            g.setCornerRadius(dp(10));
            box.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(56), dp(56));
            lp.leftMargin = dp(8);
            right.addView(box, lp);
        }
        root.addView(right);

        setContentView(root);

        final Handler h = ui;
        h.post(new Runnable() {
            @Override
            public void run() {
                rareView.setText("稀有值：" + rare);
                h.postDelayed(this, 300);
            }
        });
    }

    private Button mkButton(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        b.setTextColor(Color.WHITE);
        b.setPadding(dp(24), dp(8), dp(24), dp(8));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(6);
        b.setLayoutParams(p);
        return b;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
