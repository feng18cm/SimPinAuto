package com.ai.simpinauto;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * SIM PIN Auto 设置页：卡1 / 卡2 各自独立 PIN，默认留空由用户自己填。
 * 保存时同步写入 Settings.Global（SystemUI 进程据此读取），
 * 任何一张卡留空就表示不自动输入该卡。
 */
public class MainActivity extends Activity {

    private static final String PREFS = PinConfig.PREFS;

    private static final int C_BG = 0xFF0A0F1A;
    private static final int C_BG_TOP = 0xFF0B1628;
    private static final int C_CARD = 0xFF121E34;
    private static final int C_CARD_BORDER = 0xFF1C2E4A;
    private static final int C_INPUT = 0xFF0E1828;
    private static final int C_TEXT = 0xFFEAF2FF;
    private static final int C_TEXT2 = 0xFF8FA6C6;
    private static final int C_TEXT3 = 0xFF5C7396;
    private static final int C_ACCENT = 0xFF4D9FFF;
    private static final int C_ACCENT_DARK = 0xFF2A6BD0;
    private static final int C_OK = 0xFF3DD68C;
    private static final int C_WARN = 0xFFF5A623;

    private EditText pinSlot0;
    private EditText pinSlot1;
    private TextView chip0;
    private TextView chip1;
    private TextView label0;
    private TextView label1;
    private TextView enabledChip;

    private static final int ID_EDIT_PIN = 0x7f0a0001;
    private static final int ID_CHIP_STATUS = 0x7f0a0002;
    private static final int ID_LABEL = 0x7f0a0003;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(C_BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, dp(28), pad, dp(28));
        root.setBackgroundColor(C_BG);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 顶部渐变头
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable hb = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF164E84, 0xFF0B1628});
        hb.setCornerRadius(dp(22));
        header.setBackground(hb);
        header.setPadding(dp(20), dp(22), dp(20), dp(20));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView logo = new TextView(this);
        logo.setText("SIM");
        logo.setTextSize(14);
        logo.setTypeface(Typeface.DEFAULT_BOLD);
        logo.setTextColor(Color.WHITE);
        GradientDrawable lb = new GradientDrawable();
        lb.setColor(0xFF0F4C96);
        lb.setCornerRadius(dp(12));
        logo.setBackground(lb);
        logo.setPadding(dp(10), dp(8), dp(10), dp(8));
        titleRow.addView(logo);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tclp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tclp.leftMargin = dp(14);
        titleCol.setLayoutParams(tclp);

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.WHITE);
        titleCol.addView(title);

        TextView sub = new TextView(this);
        sub.setText(R.string.app_tagline);
        sub.setTextSize(12);
        sub.setTextColor(0xFF9DB6D8);
        sub.setPadding(0, dp(3), 0, 0);
        titleCol.addView(sub);

        titleRow.addView(titleCol);
        header.addView(titleRow);

        // 状态胶囊行
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(0, dp(18), 0, 0);
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipLp.rightMargin = dp(8);
        enabledChip = makeChip("已开启");
        chips.addView(enabledChip, chipLp);
        header.addView(chips);

        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 卡片 1
        LinearLayout card1 = buildCard(R.string.card1, 0);
        pinSlot0 = (EditText) card1.getTag(ID_EDIT_PIN);
        chip0 = (TextView) card1.getTag(ID_CHIP_STATUS);
        label0 = (TextView) card1.getTag(ID_LABEL);
        root.addView(card1, cardLp());

        // 卡片 2
        LinearLayout card2 = buildCard(R.string.card2, 1);
        pinSlot1 = (EditText) card2.getTag(ID_EDIT_PIN);
        chip1 = (TextView) card2.getTag(ID_CHIP_STATUS);
        label1 = (TextView) card2.getTag(ID_LABEL);
        root.addView(card2, cardLp());

        // 按钮行
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(8), 0, 0);

        TextView clear = new TextView(this);
        clear.setText(R.string.btn_clear);
        clear.setTextSize(16);
        clear.setTextColor(C_ACCENT);
        clear.setGravity(Gravity.CENTER);
        GradientDrawable gb = new GradientDrawable();
        gb.setColor(C_CARD);
        gb.setCornerRadius(dp(14));
        gb.setStroke(dp(1), C_ACCENT);
        clear.setBackground(gb);
        clear.setPadding(0, dp(16), 0, dp(16));
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pinSlot0.setText("");
                pinSlot1.setText("");
                Toast.makeText(MainActivity.this, R.string.toast_cleared, Toast.LENGTH_SHORT).show();
                refreshStatus();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.rightMargin = dp(12);
        btnRow.addView(clear, clp);

        TextView save = new TextView(this);
        save.setText(R.string.btn_save);
        save.setTextSize(16);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        save.setTextColor(Color.WHITE);
        save.setGravity(Gravity.CENTER);
        GradientDrawable sb = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{C_ACCENT, C_ACCENT_DARK});
        sb.setCornerRadius(dp(14));
        save.setBackground(sb);
        save.setPadding(0, dp(16), 0, dp(16));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                savePins();
            }
        });
        btnRow.addView(save, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        root.addView(btnRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 说明卡
        LinearLayout guide = new LinearLayout(this);
        guide.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(C_CARD);
        gd.setCornerRadius(dp(18));
        gd.setStroke(dp(1), C_CARD_BORDER);
        guide.setBackground(gd);
        guide.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.topMargin = dp(18);
        guide.setLayoutParams(glp);

        TextView gt = new TextView(this);
        gt.setText(R.string.sec_guide);
        gt.setTextSize(13);
        gt.setTypeface(Typeface.DEFAULT_BOLD);
        gt.setTextColor(C_TEXT2);
        gt.setLetterSpacing(0.08f);
        guide.addView(gt);

        TextView gb2 = new TextView(this);
        gb2.setText(R.string.guide_body);
        gb2.setTextSize(14);
        gb2.setTextColor(C_TEXT2);
        gb2.setLineSpacing(dp(3), 1f);
        gb2.setPadding(0, dp(8), 0, 0);
        guide.addView(gb2);
        root.addView(guide);

        scroll.addView(root);
        setContentView(scroll);

        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (label0 != null) {
            label0.setText(cardTitle(0));
        }
        if (label1 != null) {
            label1.setText(cardTitle(1));
        }
    }

    /** 卡片标题：卡 1（SIM 1 · 199），读不到手机号就退回运营商名。 */
    private String cardTitle(int slot) {
        String base = getString(slot == 0 ? R.string.card1 : R.string.card2);
        String tag = simTag(slot);
        if (tag.isEmpty()) {
            return base + "（SIM " + (slot + 1) + "）";
        }
        return base + "（SIM " + (slot + 1) + " · " + tag + "）";
    }

    private String simTag(int slot) {
        try {
            SubscriptionManager sm = (SubscriptionManager) getSystemService(
                    Context.TELEPHONY_SUBSCRIPTION_SERVICE);
            if (sm == null) {
                return "";
            }
            List<SubscriptionInfo> subs = sm.getActiveSubscriptionInfoList();
            if (subs == null) {
                return "";
            }
            for (SubscriptionInfo si : subs) {
                if (si.getSimSlotIndex() != slot) {
                    continue;
                }
                String num = null;
                try {
                    num = si.getNumber();
                } catch (Throwable ignored) {
                }
                if (num != null) {
                    String clean = num.trim();
                    if (clean.startsWith("+86")) {
                        clean = clean.substring(3);
                    }
                    clean = clean.replaceAll("[^0-9]", "");
                    if (clean.length() >= 3) {
                        return clean.substring(0, 3);
                    }
                }
                CharSequence carrier = si.getCarrierName();
                if (carrier != null && carrier.length() > 0) {
                    return carrier.toString();
                }
                CharSequence display = si.getDisplayName();
                if (display != null && display.length() > 0) {
                    return display.toString();
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(18);
        return lp;
    }

    private LinearLayout buildCard(int titleRes, final int slot) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(C_CARD);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), C_CARD_BORDER);
        card.setBackground(bg);
        card.setPadding(dp(18), dp(16), dp(18), dp(18));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView label = new TextView(this);
        label.setText(titleRes);
        label.setTextSize(16);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextColor(C_TEXT);
        head.addView(label, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chip = new TextView(this);
        chip.setTextSize(12);
        chip.setTextColor(C_TEXT3);
        head.addView(chip);
        card.addView(head);

        EditText et = new EditText(this);
        et.setHint(R.string.card_hint);
        et.setHintTextColor(C_TEXT3);
        et.setTextSize(20);
        et.setTextColor(C_TEXT);
        et.setTypeface(Typeface.MONOSPACE);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        et.setSingleLine(true);
        et.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable inBg = new GradientDrawable();
        inBg.setColor(C_INPUT);
        inBg.setCornerRadius(dp(12));
        inBg.setStroke(dp(1), C_CARD_BORDER);
        et.setBackground(inBg);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.topMargin = dp(12);
        card.addView(et, elp);
        et.setText(loadPin(slot));
        et.setTransformationMethod(PasswordTransformationMethod.getInstance());

        card.setTag(ID_EDIT_PIN, et);
        card.setTag(ID_CHIP_STATUS, chip);
        card.setTag(ID_LABEL, label);

        et.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateChip(chip, s.toString());
            }
        });
        return card;
    }

    private TextView makeChip(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12);
        tv.setTextColor(C_OK);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable d = new GradientDrawable();
        d.setColor(0xFF123422);
        d.setCornerRadius(dp(26));
        d.setStroke(dp(1), 0xFF1F5C3A);
        tv.setBackground(d);
        tv.setPadding(dp(12), dp(6), dp(12), dp(6));
        tv.setCompoundDrawablePadding(dp(6));
        tv.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, 0);
        return tv;
    }

    private void updateChip(TextView chip, String value) {
        if (value == null || value.isEmpty()) {
            chip.setText(R.string.st_unset);
            chip.setTextColor(C_TEXT3);
            return;
        }
        if (value.matches("[0-9]{4,8}")) {
            chip.setText(R.string.st_set);
            chip.setTextColor(C_OK);
        } else {
            chip.setText(R.string.st_invalid);
            chip.setTextColor(C_WARN);
        }
    }

    private String loadPin(int slot) {
        SharedPreferences sp = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String pin = sp.getString(String.format(PinConfig.KEY_PIN_SLOT_FMT, slot), "");
        if (pin != null && !pin.isEmpty()) {
            return pin;
        }
        // 兜底：SharedPreferences 若丢失，回读 Settings.Global（保存时同步写入，持久化更强）
        try {
            String g = android.provider.Settings.Global.getString(
                    getContentResolver(), String.format(PinConfig.G_PIN_SLOT_FMT, slot));
            if (g != null && !g.trim().isEmpty()) {
                return g.trim();
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private void savePins() {
        String p0 = pinSlot0.getText().toString().trim();
        String p1 = pinSlot1.getText().toString().trim();

        if (!p0.isEmpty() && !p0.matches("[0-9]{4,8}")) {
            Toast.makeText(this, "卡 1 " + getString(R.string.toast_invalid), Toast.LENGTH_SHORT).show();
            return;
        }
        if (!p1.isEmpty() && !p1.matches("[0-9]{4,8}")) {
            Toast.makeText(this, "卡 2 " + getString(R.string.toast_invalid), Toast.LENGTH_SHORT).show();
            return;
        }

        SharedPreferences sp = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        SharedPreferences.Editor ed = sp.edit();
        ed.putString(String.format(PinConfig.KEY_PIN_SLOT_FMT, 0), p0);
        ed.putString(String.format(PinConfig.KEY_PIN_SLOT_FMT, 1), p1);
        ed.remove(PinConfig.KEY_PIN);
        ed.commit();

        boolean synced = pushGlobalSettings(p0, p1);
        Toast.makeText(this, synced ? R.string.toast_saved : R.string.toast_saved_local,
                Toast.LENGTH_SHORT).show();
        refreshStatus();
    }

    private boolean pushGlobalSettings(String p0, String p1) {
        try {
            android.content.ContentResolver cr = getContentResolver();
            android.provider.Settings.Global.putString(cr,
                    String.format(PinConfig.G_PIN_SLOT_FMT, 0), p0);
            android.provider.Settings.Global.putString(cr,
                    String.format(PinConfig.G_PIN_SLOT_FMT, 1), p1);
            android.provider.Settings.Global.putString(cr, PinConfig.G_ENABLE, "1");
            android.provider.Settings.Global.putString(cr, PinConfig.G_PIN, null);
            return true;
        } catch (Throwable ignored) {
        }
        try {
            StringBuilder cmd = new StringBuilder();
            cmd.append("settings put global ").append(PinConfig.G_PIN_SLOT_FMT.replace("%d", "0"))
                    .append(" '").append(p0).append("'; ");
            cmd.append("settings put global ").append(PinConfig.G_PIN_SLOT_FMT.replace("%d", "1"))
                    .append(" '").append(p1).append("'; ");
            cmd.append("settings delete global ").append(PinConfig.G_PIN).append("; ");
            cmd.append("settings put global ").append(PinConfig.G_ENABLE).append(" '1'");
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd.toString()});
            int rc = p.waitFor();
            return rc == 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void refreshStatus() {
        String p0 = loadPin(0);
        String p1 = loadPin(1);
        boolean enabled = false;
        try {
            String v = android.provider.Settings.Global.getString(
                    getContentResolver(), PinConfig.G_ENABLE);
            enabled = !"0".equals(v);
        } catch (Throwable ignored) {
            enabled = true;
        }
        if (enabledChip != null) {
            statusChip(enabledChip, enabled);
        }
        if (chip0 != null) {
            updateChip(chip0, p0);
            updateChip(chip1, p1);
        }
    }

    private void statusChip(TextView tv, boolean enabled) {
        tv.setText(enabled ? R.string.st_enabled : R.string.st_disabled);
        tv.setTextColor(enabled ? C_OK : C_WARN);
        GradientDrawable d = new GradientDrawable();
        d.setColor(enabled ? 0xFF123422 : 0xFF3A2A12);
        d.setCornerRadius(dp(26));
        d.setStroke(dp(1), enabled ? 0xFF1F5C3A : 0xFF6B4A1A);
        tv.setBackground(d);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(enabled ? C_OK : C_WARN);
        dot.setSize(dp(8), dp(8));
        tv.setCompoundDrawablesWithIntrinsicBounds(dot, null, null, null);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
