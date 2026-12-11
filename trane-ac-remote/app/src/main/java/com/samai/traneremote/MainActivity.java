package com.samai.traneremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.ConsumerIrManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {

    private static final int BG = 0xFF0B1A2E, CARD = 0xFF13294B, ACCENT = 0xFF29B6F6,
            ON = 0xFF2E7D32, OFF = 0xFFC62828, TEXT = 0xFFFFFFFF, SUB = 0xFF90A4AE, BTN = 0xFF1E3A66;

    private static final String[] MODE_NAMES = {"❄ เย็น", "💧 แห้ง", "🌀 พัดลม", "A อัตโนมัติ"};
    private static final String[] FAN_NAMES = {"อัตโนมัติ", "เบา", "กลาง", "แรง"};

    private ConsumerIrManager ir;
    private SharedPreferences prefs;

    private boolean power;
    private int temp = 25, mode = IrCodec.MODE_COOL, fan = IrCodec.FAN_AUTO, protocol = IrCodec.PROTO_COOLIX;
    private boolean swing;

    private TextView tempView, statusView, powerLabel;
    private Button powerBtn, swingBtn;
    private final Button[] modeBtns = new Button[4], fanBtns = new Button[4];
    private LinearLayout customBox;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 21) getWindow().setStatusBarColor(BG);
        ir = (ConsumerIrManager) getSystemService(Context.CONSUMER_IR_SERVICE);
        prefs = getSharedPreferences("ac", MODE_PRIVATE);
        power = prefs.getBoolean("power", false);
        temp = prefs.getInt("temp", 25);
        mode = prefs.getInt("mode", IrCodec.MODE_COOL);
        fan = prefs.getInt("fan", IrCodec.FAN_AUTO);
        swing = prefs.getBoolean("swing", false);
        protocol = prefs.getInt("protocol", IrCodec.PROTO_COOLIX);
        setContentView(buildUi());
        refresh();
    }

    // ------------------------------------------------------------------- UI
    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(24));
        scroll.addView(root);

        TextView title = text("TRANE  Convertible", 24, TEXT, true);
        root.addView(title);
        root.addView(text("24,000 BTU · แฟนคอยล์ MCX524GB5RBA · คอนเดนซิ่ง TTK524LB50GA", 12, SUB, false));

        TextView irState = text("", 13, TEXT, false);
        irState.setPadding(dp(12), dp(8), dp(12), dp(8));
        boolean hasIr = ir != null && ir.hasIrEmitter();
        irState.setText(hasIr ? "✓ พบตัวส่งอินฟราเรด (IR) ในเครื่อง — หันหัวโทรศัพท์ไปทางแอร์"
                : "✗ โทรศัพท์เครื่องนี้ไม่มีตัวส่ง IR — แอปจะส่งสัญญาณไม่ได้ (ต้องใช้มือถือที่มี IR blaster เช่น Xiaomi/Redmi/POCO บางรุ่น)");
        irState.setBackground(round(hasIr ? 0xFF1B5E20 : 0xFF8E2424, 10));
        root.addView(irState, lp(-1, -2, 12));

        // protocol picker
        LinearLayout protoRow = row();
        protoRow.addView(text("รูปแบบสัญญาณ: ", 14, SUB, false));
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, IrCodec.PROTOCOL_NAMES) {
            @Override public View getView(int pos, View v, ViewGroup parent) {
                TextView tv = (TextView) super.getView(pos, v, parent); tv.setTextColor(TEXT); return tv;
            }
        };
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(ad);
        spinner.setSelection(protocol);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { protocol = pos; save(); }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        protoRow.addView(spinner, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(protoRow, lp(-1, -2, 8));

        Button finder = button("🔍 ค้นหารูปแบบสัญญาณที่แอร์ตอบสนอง", BTN);
        finder.setOnClickListener(v -> startFinder(0));
        root.addView(finder, lp(-1, dp(48), 8));

        TextView tips = text("เคล็ดลับถ้าแอร์ไม่ตอบสนอง:\n"
                + "• ยืนห่างแฟนคอยล์ไม่เกิน 2–3 ม. เล็งหัวโทรศัพท์ตรงช่องรับสัญญาณ (มักมีไฟ LED อยู่ใกล้ๆ)\n"
                + "• ทดสอบว่ามือถือยิง IR จริง: เปิดกล้องหน้าของมือถืออีกเครื่อง ส่องหัวมือถือแล้วกดปุ่ม ต้องเห็นแสงม่วงกระพริบ\n"
                + "• ถ้าแอร์ใช้ \"รีโมทมีสาย/ตัวตั้งอุณหภูมิติดผนัง\" และตัวเครื่องไม่มีช่องรับ IR แอปนี้สั่งไม่ได้", 12, SUB, false);
        tips.setPadding(dp(12), dp(8), dp(12), dp(8));
        tips.setBackground(round(CARD, 10));
        root.addView(tips, lp(-1, -2, 8));

        // display card
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(round(CARD, 20));
        powerLabel = text("", 16, SUB, true);
        card.addView(powerLabel);
        tempView = text("25°", 84, TEXT, true);
        tempView.setGravity(Gravity.CENTER);
        card.addView(tempView);
        statusView = text("", 15, ACCENT, false);
        card.addView(statusView);
        root.addView(card, lp(-1, -2, 16));

        // temp / power row
        LinearLayout tr = row();
        Button minus = button("−", BTN); minus.setTextSize(32);
        minus.setOnClickListener(v -> { if (temp > 17) { temp--; sendState(v); } });
        powerBtn = button("⏻", OFF); powerBtn.setTextSize(30);
        powerBtn.setOnClickListener(v -> { power = !power; sendState(v); });
        Button plus = button("+", BTN); plus.setTextSize(32);
        plus.setOnClickListener(v -> { if (temp < 30) { temp++; sendState(v); } });
        tr.addView(minus, weight(dp(80)));
        tr.addView(powerBtn, weight(dp(80)));
        tr.addView(plus, weight(dp(80)));
        root.addView(tr, lp(-1, -2, 16));

        root.addView(section("โหมด"));
        LinearLayout mr = row();
        for (int i = 0; i < 4; i++) {
            final int m = i;
            modeBtns[i] = button(MODE_NAMES[i], BTN);
            modeBtns[i].setTextSize(13);
            modeBtns[i].setOnClickListener(v -> { mode = m; power = true; sendState(v); });
            mr.addView(modeBtns[i], weight(dp(56)));
        }
        root.addView(mr);

        root.addView(section("ความแรงพัดลม"));
        LinearLayout fr = row();
        for (int i = 0; i < 4; i++) {
            final int f = i;
            fanBtns[i] = button(FAN_NAMES[i], BTN);
            fanBtns[i].setTextSize(13);
            fanBtns[i].setOnClickListener(v -> { fan = f; power = true; sendState(v); });
            fr.addView(fanBtns[i], weight(dp(56)));
        }
        root.addView(fr);

        swingBtn = button("↕ สวิง (บานสวิงขึ้นลง)", BTN);
        swingBtn.setOnClickListener(v -> {
            swing = !swing;
            haptic(v);
            transmit(IrCodec.swingToggle(protocol, power, temp, mode, fan, swing));
            save(); refresh();
        });
        root.addView(swingBtn, lp(-1, dp(56), 12));

        // custom / learned buttons
        root.addView(section("ปุ่มโค้ดกำหนดเอง (Pronto / Raw)"));
        root.addView(text("ถ้ารูปแบบสัญญาณสำเร็จรูปใช้ไม่ได้ ให้นำโค้ดที่อ่านจากรีโมทจริงมาใส่ที่นี่ (กดค้างที่ปุ่มเพื่อลบ)", 12, SUB, false));
        customBox = new LinearLayout(this);
        customBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(customBox);
        Button add = button("+ เพิ่มปุ่มใหม่", 0xFF37474F);
        add.setOnClickListener(v -> addCustomDialog());
        root.addView(add, lp(-1, dp(48), 8));
        loadCustom();

        return scroll;
    }

    private void refresh() {
        tempView.setText(mode == IrCodec.MODE_FAN ? "--" : temp + "°");
        tempView.setAlpha(power ? 1f : 0.35f);
        powerLabel.setText(power ? "● เปิดอยู่" : "○ ปิดอยู่");
        powerLabel.setTextColor(power ? 0xFF66BB6A : SUB);
        statusView.setText(MODE_NAMES[mode] + "   ·   พัดลม " + FAN_NAMES[fan] + (swing ? "   ·   สวิง" : ""));
        powerBtn.setBackground(round(power ? ON : OFF, 16));
        for (int i = 0; i < 4; i++) {
            modeBtns[i].setBackground(round(i == mode ? ACCENT : BTN, 14));
            fanBtns[i].setBackground(round(i == fan ? ACCENT : BTN, 14));
        }
        swingBtn.setBackground(round(swing ? ACCENT : BTN, 14));
    }

    // ------------------------------------------------------------ sending
    private void sendState(View v) {
        haptic(v);
        transmit(IrCodec.build(protocol, power, temp, mode, fan, swing));
        save();
        refresh();
    }

    private boolean transmit(IrCodec.Signal s) {
        if (ir == null || !ir.hasIrEmitter()) {
            Toast.makeText(this, "ไม่มีตัวส่ง IR ในโทรศัพท์เครื่องนี้", Toast.LENGTH_SHORT).show();
            return false;
        }
        try {
            ir.transmit(s.frequency, s.pattern);
            return true;
        } catch (Exception e) {
            Toast.makeText(this, "ส่งสัญญาณไม่สำเร็จ: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return false;
        }
    }

    /** Walks through each protocol, sending "cool 25°C" and asking whether the unit reacted. */
    private void startFinder(int idx) {
        if (idx >= IrCodec.PROTOCOL_NAMES.length) {
            new AlertDialog.Builder(this)
                    .setTitle("ไม่พบรูปแบบที่ตรงกัน")
                    .setMessage("แอร์ไม่ตอบสนองกับรูปแบบสำเร็จรูปเลย\n\nให้อ่านโค้ดจากรีโมทตัวจริง (เช่นด้วย Broadlink, ESP32 + ตัวรับ IR หรือแอป IR ที่เรียนรู้ได้) แล้วนำโค้ด Pronto/Raw มาเพิ่มในส่วน \"ปุ่มโค้ดกำหนดเอง\"")
                    .setPositiveButton("ตกลง", null).show();
            return;
        }
        transmit(IrCodec.build(idx, true, 25, IrCodec.MODE_COOL, IrCodec.FAN_AUTO, false));
        new AlertDialog.Builder(this)
                .setTitle("ทดสอบ " + (idx + 1) + "/" + IrCodec.PROTOCOL_NAMES.length)
                .setMessage("ส่งคำสั่ง \"เปิด · เย็น · 25°C\" ด้วย\n" + IrCodec.PROTOCOL_NAMES[idx]
                        + "\n\nแอร์มีเสียงปี๊บ หรือเปิดขึ้นมาไหม?")
                .setPositiveButton("ใช่ ใช้แบบนี้", (d, w) -> {
                    protocol = idx; power = true; temp = 25; mode = IrCodec.MODE_COOL; fan = IrCodec.FAN_AUTO;
                    save(); setContentView(buildUi()); refresh();
                    Toast.makeText(this, "บันทึกแล้ว", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("ส่งซ้ำ", (d, w) -> startFinder(idx))
                .setNegativeButton("ไม่ ลองแบบถัดไป", (d, w) -> startFinder(idx + 1))
                .setCancelable(false)
                .show();
    }

    // ------------------------------------------------------------ custom
    private void loadCustom() {
        customBox.removeAllViews();
        try {
            JSONArray arr = new JSONArray(prefs.getString("custom", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                final int index = i;
                final String name = o.getString("name"), code = o.getString("code");
                Button btn = button(name, BTN);
                btn.setBackground(round(BTN, 14));
                btn.setOnClickListener(v -> {
                    haptic(v);
                    try { transmit(IrCodec.parseCustom(code)); }
                    catch (Exception e) { Toast.makeText(this, "โค้ดผิดรูปแบบ: " + e.getMessage(), Toast.LENGTH_LONG).show(); }
                });
                btn.setOnLongClickListener(v -> {
                    new AlertDialog.Builder(this).setTitle("ลบปุ่ม \"" + name + "\"?")
                            .setPositiveButton("ลบ", (d, w) -> removeCustom(index))
                            .setNegativeButton("ยกเลิก", null).show();
                    return true;
                });
                customBox.addView(btn, lp(-1, dp(52), 8));
            }
        } catch (Exception ignored) {}
    }

    private void addCustomDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        EditText name = new EditText(this);
        name.setHint("ชื่อปุ่ม เช่น เปิด เย็น 25°C");
        EditText code = new EditText(this);
        code.setHint("Pronto: 0000 006D ...\nหรือ Raw: 38000: 4400,4400,560,1650,...");
        code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        code.setMinLines(4);
        box.addView(name);
        box.addView(code);
        new AlertDialog.Builder(this).setTitle("เพิ่มปุ่มโค้ดกำหนดเอง").setView(box)
                .setPositiveButton("บันทึก", (d, w) -> {
                    String c = code.getText().toString();
                    try { IrCodec.parseCustom(c); }
                    catch (Exception e) {
                        Toast.makeText(this, "โค้ดผิดรูปแบบ: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        return;
                    }
                    try {
                        JSONArray arr = new JSONArray(prefs.getString("custom", "[]"));
                        JSONObject o = new JSONObject();
                        String n = name.getText().toString().trim();
                        o.put("name", n.isEmpty() ? "ปุ่ม " + (arr.length() + 1) : n);
                        o.put("code", c);
                        arr.put(o);
                        prefs.edit().putString("custom", arr.toString()).apply();
                        loadCustom();
                    } catch (Exception ignored) {}
                })
                .setNegativeButton("ยกเลิก", null).show();
    }

    private void removeCustom(int index) {
        try {
            JSONArray arr = new JSONArray(prefs.getString("custom", "[]"));
            JSONArray out = new JSONArray();
            for (int i = 0; i < arr.length(); i++) if (i != index) out.put(arr.get(i));
            prefs.edit().putString("custom", out.toString()).apply();
            loadCustom();
        } catch (Exception ignored) {}
    }

    // ------------------------------------------------------------ helpers
    private void save() {
        prefs.edit().putBoolean("power", power).putInt("temp", temp).putInt("mode", mode)
                .putInt("fan", fan).putBoolean("swing", swing).putInt("protocol", protocol).apply();
    }

    private void haptic(View v) { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView section(String s) {
        TextView t = text(s, 14, SUB, true);
        t.setPadding(0, dp(16), 0, dp(6));
        return t;
    }

    private Button button(String s, int color) {
        Button b = new Button(this);
        b.setText(s); b.setTextColor(TEXT); b.setAllCaps(false);
        b.setBackground(round(color, 14));
        if (Build.VERSION.SDK_INT >= 21) b.setStateListAnimator(null);
        return b;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private LinearLayout.LayoutParams weight(int height) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, height, 1);
        p.setMargins(dp(4), 0, dp(4), 0);
        return p;
    }

    private LinearLayout.LayoutParams lp(int w, int h, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(topDp);
        return p;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }
}
