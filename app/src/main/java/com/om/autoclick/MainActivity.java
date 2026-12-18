package com.om.autoclick;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.util.Linkify;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

public class MainActivity extends Activity {

    private TextView statusText;
    private TextView btnOverlay;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(radiusDp));
        g.setColor(color);
        return g;
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(solid(0xFF0F1620));
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(34), dp(20), dp(28));
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("连点助手");
        title.setTextSize(26);
        title.setTextColor(0xFFF2F6FA);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("指定屏幕位置 · 自动高速连续点击");
        sub.setTextSize(13);
        sub.setTextColor(0xFF7E93AA);
        sub.setPadding(0, dp(6), 0, dp(22));
        root.addView(sub);

        // ---- 状态卡 ----
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(18));
        card.setBackground(round(0xFF1A2330, 16));
        root.addView(card, matchWrap());

        statusText = new TextView(this);
        statusText.setTextSize(14);
        statusText.setTextColor(0xFFFFB020);
        statusText.setText("无障碍服务：未开启");
        card.addView(statusText);

        TextView tip = new TextView(this);
        tip.setTextSize(12);
        tip.setTextColor(0xFF7E93AA);
        tip.setPadding(0, dp(6), 0, dp(14));
        tip.setText("手机不 Root 的情况下，只有无障碍服务能在其他应用之上执行点击。");
        card.addView(tip);

        TextView btnAccess = button("① 去开启无障碍服务", 0xFF3D7EFF, 0xFF0B1A33);
        card.addView(btnAccess, matchH(dp(46)));
        btnAccess.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    Toast.makeText(MainActivity.this,
                            "在列表中找到「连点助手」并开启", Toast.LENGTH_LONG).show();
                } catch (Throwable t) {
                    Toast.makeText(MainActivity.this, "无法打开无障碍设置，请在系统设置中手动查找",
                            Toast.LENGTH_LONG).show();
                }
            }
        });

        btnOverlay = button("② 显示 / 隐藏悬浮控制条", 0xFF2FBF71, 0xFF08130C);
        LinearLayout.LayoutParams olp = matchH(dp(46));
        olp.topMargin = dp(10);
        card.addView(btnOverlay, olp);
        btnOverlay.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!isAccessibilityOn()) {
                    Toast.makeText(MainActivity.this, "请先开启无障碍服务", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (ClickService.instance != null) {
                    ClickService.instance.showOverlay();
                    Toast.makeText(MainActivity.this, "控制条已显示，回到游戏即可使用",
                            Toast.LENGTH_SHORT).show();
                    moveTaskToBack(true);
                } else {
                    Toast.makeText(MainActivity.this,
                            "服务正在启动，请稍等 1~2 秒后再点，或直接切回游戏", Toast.LENGTH_LONG).show();
                }
            }
        });

        // ---- 说明卡 ----
        LinearLayout guide = new LinearLayout(this);
        guide.setOrientation(LinearLayout.VERTICAL);
        guide.setPadding(dp(16), dp(16), dp(16), dp(16));
        guide.setBackground(round(0xFF1A2330, 16));
        LinearLayout.LayoutParams glp = matchWrap();
        glp.topMargin = dp(14);
        root.addView(guide, glp);

        TextView gTitle = new TextView(this);
        gTitle.setText("使用步骤");
        gTitle.setTextSize(14);
        gTitle.setTextColor(0xFFF2F6FA);
        guide.addView(gTitle);

        TextView steps = new TextView(this);
        steps.setTextSize(12.5f);
        steps.setTextColor(0xFF9DB0C6);
        steps.setLineSpacing(dp(5), 1f);
        steps.setPadding(0, dp(10), 0, 0);
        steps.setText("1. 点 ① 开启无障碍服务\n"
                + "2. 打开游戏，回到本页点 ② 显示控制条\n"
                + "3. 拖动手柄把红圈圆点挪到要连点的位置\n"
                + "4. 用 − / + 调间隔，点「开始连点」\n"
                + "5. 停止：点红色「停止」按钮，或按一下音量键\n\n"
                + "怎么保证一定能停下来：\n"
                + "· 手指碰到控制条会自动暂停注入，按钮才点得中；\n"
                + "· 音量键随时可停，不依赖屏幕触摸；\n"
                + "· 默认点满 1000 次自动停，可在控制条上切换档位；\n"
                + "· 万一都无效，到 系统设置 → 无障碍 里关掉本服务即可。");
        guide.addView(steps);

        // ---- 华为适配 ----
        LinearLayout hw = new LinearLayout(this);
        hw.setOrientation(LinearLayout.VERTICAL);
        hw.setPadding(dp(16), dp(16), dp(16), dp(16));
        hw.setBackground(round(0xFF1A2330, 16));
        LinearLayout.LayoutParams hlp = matchWrap();
        hlp.topMargin = dp(14);
        root.addView(hw, hlp);

        TextView hTitle = new TextView(this);
        hTitle.setText("华为 / 鸿蒙机型提醒");
        hTitle.setTextSize(14);
        hTitle.setTextColor(0xFFF2F6FA);
        hw.addView(hTitle);

        TextView hBody = new TextView(this);
        hBody.setTextSize(12.5f);
        hBody.setTextColor(0xFF9DB0C6);
        hBody.setLineSpacing(dp(4), 1f);
        hBody.setPadding(0, dp(8), 0, dp(12));
        hBody.setText("如果连点一会儿就自己停了，通常是系统在后台清理。\n"
                + "请到：设置 → 应用 → 连点助手 → 耗电详情，选「允许后台活动」；\n"
                + "再在最近任务里下拉本应用卡片，加锁。");
        hw.addView(hBody);

        TextView btnBattery = button("打开电池优化设置", 0xFF2A3546, 0xFFD6E2EE);
        hw.addView(btnBattery, matchH(dp(42)));
        btnBattery.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                    if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                        Intent i = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                        startActivity(i);
                    } else {
                        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        i.setData(android.net.Uri.parse("package:" + getPackageName()));
                        startActivity(i);
                    }
                } catch (Throwable t) {
                    Toast.makeText(MainActivity.this, "请手动在系统设置中调整", Toast.LENGTH_SHORT).show();
                }
            }
        });

        // ---- 关于 ----
        LinearLayout about = new LinearLayout(this);
        about.setOrientation(LinearLayout.VERTICAL);
        about.setPadding(dp(16), dp(16), dp(16), dp(16));
        about.setBackground(round(0xFF1A2330, 16));
        LinearLayout.LayoutParams alp = matchWrap();
        alp.topMargin = dp(14);
        root.addView(about, alp);

        TextView aTitle = new TextView(this);
        aTitle.setText("关于");
        aTitle.setTextSize(14);
        aTitle.setTextColor(0xFFF2F6FA);
        about.addView(aTitle);

        String versionName = "";
        try {
            versionName = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) { }
        String versionLabel = TextUtils.isEmpty(versionName) ? "" : " v" + versionName;

        TextView aBody = new TextView(this);
        aBody.setTextSize(12.5f);
        aBody.setTextColor(0xFF9DB0C6);
        aBody.setLinkTextColor(0xFF3D7EFF);
        aBody.setLineSpacing(dp(4), 1f);
        aBody.setPadding(0, dp(8), 0, dp(10));
        aBody.setText("连点助手 · AutoClick" + versionLabel + "\n"
                + "©2026 by user-lwl\n"
                + "采用 MIT 开源许可证，源码公开、可自行审阅\n"
                + "主页：https://www.user-lwl.cn/\n"
                + "GitHub：https://github.com/user-lwl");
        Linkify.addLinks(aBody, Linkify.WEB_URLS);
        aBody.setMovementMethod(LinkMovementMethod.getInstance());
        about.addView(aBody);

        TextView btnLicense = button("查看 MIT 开源许可", 0xFF2A3546, 0xFFD6E2EE);
        about.addView(btnLicense, matchH(dp(42)));
        btnLicense.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showLicenseDialog();
            }
        });

        TextView foot = new TextView(this);
        foot.setTextSize(11);
        foot.setTextColor(0xFF54677D);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(20), 0, 0);
        foot.setText("本应用不读取屏幕内容、不联网、不上传任何数据");
        root.addView(foot);

        return scroll;
    }

    /**
     * 读取内置的 MIT 许可全文并以弹窗展示
     *
     * @author user-lwl
     * @Date 2026-12-18 16:15
     */
    private void showLicenseDialog() {
        String licenseText;
        try {
            InputStream in = getResources().openRawResource(R.raw.license);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int len;
            while ((len = in.read(buffer)) != -1) {
                out.write(buffer, 0, len);
            }
            in.close();
            licenseText = new String(out.toByteArray(), "UTF-8");
        } catch (Exception e) {
            licenseText = "MIT License\n\nCopyright (c) 2026 user-lwl";
        }

        TextView content = new TextView(this);
        content.setText(licenseText);
        content.setTextSize(12);
        content.setTextColor(0xFFD6E2EE);
        content.setLineSpacing(dp(3), 1f);
        content.setPadding(dp(16), dp(16), dp(16), dp(16));
        content.setTextIsSelectable(true);

        ScrollView wrapper = new ScrollView(this);
        wrapper.addView(content);

        new AlertDialog.Builder(this)
                .setTitle("MIT License")
                .setView(wrapper)
                .setPositiveButton("关闭", null)
                .show();
    }

    private GradientDrawable solid(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        return g;
    }

    private TextView button(String text, int bg, int fg) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(14);
        tv.setTextColor(fg);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(round(bg, 12));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams matchH(int h) {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, h);
    }

    private boolean isAccessibilityOn() {
        ComponentName cn = new ComponentName(this, ClickService.class);
        String flat = cn.flattenToString();
        String flatShort = cn.flattenToShortString();
        String enabled;
        try {
            enabled = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        } catch (Throwable t) {
            return false;
        }
        if (TextUtils.isEmpty(enabled)) return false;
        return enabled.contains(flat) || enabled.contains(flatShort)
                || enabled.contains(getPackageName() + "/.ClickService")
                || enabled.contains(getPackageName() + "/" + ClickService.class.getName());
    }

    private void refreshStatus() {
        boolean on = isAccessibilityOn();
        if (statusText != null) {
            statusText.setText(on ? "无障碍服务：已开启  ✓" : "无障碍服务：未开启");
            statusText.setTextColor(on ? 0xFF2FBF71 : 0xFFFFB020);
        }
        if (btnOverlay != null) {
            btnOverlay.setAlpha(on ? 1f : 0.45f);
        }
    }
}
