package com.test.plain;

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
    // 把三张 PNG 读进内存并长期持有，这样内存里就有编码图片数据可扫
    private static byte[] IMG1, IMG2, IMG3;                 // 小数值，噪声大，用于测试「再次搜索」
    private long rare = 123400000L;        // 稀有值，命中很少，用于验证引擎本身

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            IMG1 = readAsset("pic_redblue.png");
            IMG2 = readAsset("pic_checker.png");
            IMG3 = readAsset("pic_radial.png");
        } catch (Throwable t) {
            t.printStackTrace();
        }
        int imgCount = (IMG1 != null ? 1 : 0) + (IMG2 != null ? 1 : 0) + (IMG3 != null ? 1 : 0);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(60), dp(24), dp(24));
        root.setBackgroundColor(0xFF10202E);

        TextView title = new TextView(this);
        title.setText("注入测试 App");
        title.setTextSize(22);
        title.setTextColor(0xFFE8F3FF);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("宿主：com.test.plain ｜ 内存图片：" + imgCount + " 张\n"
                + (IMG1 == null ? "-" : IMG1.length) + " / "
                + (IMG2 == null ? "-" : IMG2.length) + " / "
                + (IMG3 == null ? "-" : IMG3.length) + " 字节");
        sub.setTextSize(13);
        sub.setTextColor(0xFF8FB3D0);
        sub.setPadding(0, dp(8), 0, dp(24));
        root.addView(sub);

        final TextView status = new TextView(this);
        status.setText("点击次数：" + count);
        status.setTextSize(17);
        status.setTextColor(0xFF9BE7B0);
        status.setPadding(0, 0, 0, dp(10));
        root.addView(status);

        Button btn = mkButton("点我 +1", 0xFF2E7DF6);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                count++;
                status.setText("点击次数：" + count);
            }
        });
        root.addView(btn);

        final TextView rareView = new TextView(this);
        final Handler ticker = new Handler(Looper.getMainLooper());
        final Runnable refresh = new Runnable() {
            @Override
            public void run() {
           // 每 300ms 从内存重读，方便验证冻结
                ticker.postDelayed(this, 300);
            }
        };

        rareView.setTextSize(17);
        rareView.setTextColor(0xFFFFD166);
        rareView.setPadding(0, dp(22), 0, dp(10));
        root.addView(rareView);

        Button rareBtn = mkButton("稀有值 +1000", 0xFF7C5CFF);
        rareBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                rare += 1000;
        
            }
        });
        root.addView(rareBtn);

        setContentView(root);
        ticker.post(refresh);
    }

    private Button mkButton(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        b.setTextColor(Color.WHITE);
        b.setPadding(dp(28), dp(10), dp(28), dp(10));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(6);
        b.setLayoutParams(p);
        return b;
    }

    private byte[] readAsset(String name) throws java.io.IOException {
        java.io.InputStream in = getAssets().open(name);
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) bos.write(b, 0, n);
        in.close();
        return bos.toByteArray();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
