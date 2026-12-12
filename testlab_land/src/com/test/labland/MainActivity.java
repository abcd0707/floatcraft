package com.test.labland;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.IOException;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** 测试靶场：给注入器各功能提供可验证的靶点。 */
public class MainActivity extends Activity {
    private int counter = 0;
    private long rare = 123400000L;
    private float fval = 3.25f;
    private double dval = 6.5;
    private int ticker = 0;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private static byte[] IMG1, IMG2, IMG3;

    private TextView tvCounter, tvRare, tvFloat, tvDouble, tvTicker, tvNet, tvFile, tvInfo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 启动即写一份样例 SharedPreferences，供「配置(SP)」工具测试
        try {
            getSharedPreferences("lab", MODE_PRIVATE).edit()
                .putString("user", "tester")
                .putInt("level", 7)
                .putBoolean("vip", false)
                .putLong("gold", 12345L)
                .putFloat("rate", 1.5f)
                .commit();
        } catch (Throwable ignore) {
        }
        try {
            IMG1 = readAsset("pic_checker.png");
            IMG2 = readAsset("pic_radial.png");
            IMG3 = readAsset("pic_redblue.png");
        } catch (Throwable ignore) {
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(18), dp(18), dp(28));
        col.setBackgroundColor(0xFF0E1B26);

        TextView title = new TextView(this);
        title.setText("测试靶场");
        title.setTextSize(24);
        title.setTextColor(0xFFE8F3FF);
        col.addView(title);

        tvInfo = new TextView(this);
        tvInfo.setTextSize(12);
        tvInfo.setTextColor(0xFF8FB3D0);
        tvInfo.setPadding(0, dp(8), 0, dp(14));
        col.addView(tvInfo);

        col.addView(section("数值（内存工具）"));
        tvCounter = row(col, "int 计数", counter);
        tvRare = row(col, "long 稀有值", rare);
        tvFloat = row(col, "float 值", fval);
        tvDouble = row(col, "double 值", dval);
        tvTicker = row(col, "自动 ticker（每 300ms +1，冻结测试用）", ticker);

        Button b1 = button(col, "计数 +1", 0xFF2E7DF6);
        b1.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                counter++;
                tvCounter.setText("int 计数：" + counter);
            }
        });
        Button b2 = button(col, "稀有值 +1000", 0xFF7C5CFF);
        b2.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                rare += 1000;
                tvRare.setText("long 稀有值：" + rare);
            }
        });
        Button b3 = button(col, "float +0.5", 0xFF10B981);
        b3.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                fval += 0.5f;
                tvFloat.setText("float 值：" + fval);
            }
        });
        Button b4 = button(col, "double +0.25", 0xFFF59E0B);
        b4.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                dval += 0.25;
                tvDouble.setText("double 值：" + dval);
            }
        });

        col.addView(section("图片（图片查看器）"));
        ImageView iv = new ImageView(this);
        iv.setImageResource(0);
        try {
            iv.setImageDrawable(new android.graphics.drawable.BitmapDrawable(getResources(),
                    android.graphics.BitmapFactory.decodeStream(getAssets().open("pic_radial.png"))));
        } catch (Throwable ignore) {
        }
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(96), dp(96));
        ilp.topMargin = dp(6);
        col.addView(iv, ilp);
        TextView imgNote = new TextView(this);
        imgNote.setText("界面 1 张 + 内存里 3 张编码 PNG（pic_checker / pic_radial / pic_redblue）");
        imgNote.setTextSize(11);
        imgNote.setTextColor(0xFF8FB3D0);
        col.addView(imgNote);

        col.addView(section("网络（网络监听，需勾选注入选项）"));
        tvNet = new TextView(this);
        tvNet.setTextSize(11);
        tvNet.setTextColor(0xFF9FB2C6);
        tvNet.setText("未请求");
        tvNet.setPadding(0, dp(4), 0, dp(6));
        col.addView(tvNet);
        Button bn = button(col, "发一个 OkHttp 请求（GET）", 0xFF3B82F6);
        bn.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                doNet();
            }
        });

        col.addView(section("文件（文件工具）"));
        tvFile = new TextView(this);
        tvFile.setTextSize(11);
        tvFile.setTextColor(0xFF9FB2C6);
        tvFile.setText("未写入");
        col.addView(tvFile);
        Button bf = button(col, "写测试文件 + SharedPreferences", 0xFF94A3B8);
        bf.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                doFile();
            }
        });
        Button bf2 = button(col, "显示文件路径", 0xFF94A3B8);
        bf2.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                tvFile.setText(tvFile.getText() + "\ncache=" + getCacheDir().getAbsolutePath()
                        + "\ndata=" + getDataDir().getAbsolutePath());
            }
        });

        ScrollView sv = new ScrollView(this);
        sv.addView(col);
        setContentView(sv);

        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                ticker++;
                tvTicker.setText("自动 ticker（每 300ms +1，冻结测试用）：" + ticker);
                tvInfo.setText(infoText());
                ui.postDelayed(this, 300);
            }
        }, 300);
    }

    private String infoText() {
        int orient = getResources().getConfiguration().orientation;
        return "包名 com.test.lab · ABI " + android.os.Build.SUPPORTED_ABIS[0]
                + "\nSDK " + android.os.Build.VERSION.SDK_INT + " · pid " + android.os.Process.myPid()
                + "\n方向 " + (orient == 2 ? "横屏" : "竖屏")
                + " · 密度 " + getResources().getDisplayMetrics().densityDpi;
    }

    private void doNet() {
        tvNet.setText("请求中…");
        OkHttpClient client = new OkHttpClient.Builder().build();
        Request req = new Request.Builder().url("https://www.baidu.com/").build();
        client.newCall(req).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                final String msg = "失败：" + e;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        tvNet.setText(msg);
                    }
                });
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                String body = "";
                try {
                    body = response.body() == null ? "" : response.body().string();
                } catch (Throwable ignore) {
                }
                final String msg = "HTTP " + response.code() + " · 长度 " + body.length();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        tvNet.setText(msg);
                    }
                });
                response.close();
            }
        });
    }

    private void doFile() {
        try {
            File f = new File(getCacheDir(), "lab_test.txt");
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(("测试文件 " + System.currentTimeMillis()).getBytes());
            fos.close();
            getSharedPreferences("lab", MODE_PRIVATE).edit().putLong("t", System.currentTimeMillis()).commit();
            tvFile.setText("已写入 cache/lab_test.txt，大小 " + f.length() + " 字节；prefs 也写了一条");
        } catch (Throwable t) {
            tvFile.setText("写文件失败：" + t);
        }
    }

    private byte[] readAsset(String name) throws IOException {
        InputStream in = getAssets().open(name);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) bos.write(b, 0, n);
        in.close();
        return bos.toByteArray();
    }

    private TextView section(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14);
        t.setTextColor(0xFFE8F3FF);
        t.setPadding(0, dp(16), 0, dp(6));
        return t;
    }

    private TextView row(LinearLayout parent, String label, Object value) {
        TextView t = new TextView(this);
        t.setText(label + "：" + value);
        t.setTextSize(14);
        t.setTextColor(0xFF9BE7B0);
        t.setPadding(0, dp(2), 0, dp(2));
        parent.addView(t);
        return t;
    }

    private Button button(LinearLayout parent, String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(10));
        b.setBackground(bg);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(6);
        b.setLayoutParams(p);
        parent.addView(b);
        return b;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
