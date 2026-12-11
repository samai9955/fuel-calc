package com.samai.traneremote;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds raw IR timing patterns (microseconds, mark/space alternating, starting
 * with a mark) for the air-conditioner protocols this app can speak.
 */
public final class IrCodec {

    public static final int MODE_COOL = 0, MODE_DRY = 1, MODE_FAN = 2, MODE_AUTO = 3;
    public static final int FAN_AUTO = 0, FAN_LOW = 1, FAN_MED = 2, FAN_HIGH = 3;

    public static final int PROTO_COOLIX = 0, PROTO_GREE = 1, PROTO_TOSHIBA = 2, PROTO_MITSUBISHI = 3,
            PROTO_LG = 4, PROTO_DAIKIN = 5, PROTO_GREE_ALT = 6;
    public static final String[] PROTOCOL_NAMES = {
            "แบบที่ 1 — Coolix (Midea/OEM)",
            "แบบที่ 2 — Gree (YAW1F)",
            "แบบที่ 3 — Toshiba/Carrier",
            "แบบที่ 4 — Mitsubishi Electric",
            "แบบที่ 5 — LG",
            "แบบที่ 6 — Daikin",
            "แบบที่ 7 — Gree (YB1FA/YACIFB)"
    };

    /** A pattern ready for ConsumerIrManager.transmit(). */
    public static final class Signal {
        public final int frequency;
        public final int[] pattern;
        Signal(int frequency, int[] pattern) { this.frequency = frequency; this.pattern = pattern; }
    }

    private IrCodec() {}

    // ------------------------------------------------------------------ state
    public static Signal build(int protocol, boolean power, int temp, int mode, int fan, boolean swing) {
        switch (protocol) {
            case PROTO_GREE: return gree(power, temp, mode, fan, swing, false);
            case PROTO_GREE_ALT: return gree(power, temp, mode, fan, swing, true);
            case PROTO_TOSHIBA: return toshiba(power, temp, mode, fan);
            case PROTO_MITSUBISHI: return mitsubishi(power, temp, mode, fan, swing);
            case PROTO_LG: return lg(power, temp, mode, fan);
            case PROTO_DAIKIN: return daikin(power, temp, mode, fan, swing);
            default: return power ? coolix(coolixState(temp, mode, fan)) : coolix(0xB27BE0);
        }
    }

    /** One-shot "toggle swing" command where the protocol has one, else null. */
    public static Signal swingToggle(int protocol, boolean power, int temp, int mode, int fan, boolean swing) {
        if (protocol == PROTO_COOLIX) return coolix(0xB26BE0);
        return build(protocol, power, temp, mode, fan, swing);
    }

    // ---------------------------------------------------------------- Coolix
    private static final int[] COOLIX_TEMP = {
            0b0000, 0b0001, 0b0011, 0b0010, 0b0110, 0b0111, 0b0101,   // 17-23
            0b0100, 0b1100, 0b1101, 0b1001, 0b1000, 0b1010, 0b1011    // 24-30
    };

    static int coolixState(int temp, int mode, int fan) {
        int t = Math.max(17, Math.min(30, temp));
        int tempCode = COOLIX_TEMP[t - 17];
        int modeBits;
        switch (mode) {
            case MODE_DRY: modeBits = 0b01; break;
            case MODE_AUTO: modeBits = 0b10; break;
            case MODE_FAN: modeBits = 0b01; tempCode = 0b1110; break;
            default: modeBits = 0b00;
        }
        int fanBits;
        if (mode == MODE_DRY || mode == MODE_AUTO) {
            fanBits = 0b000;                       // forced auto in these modes
        } else {
            switch (fan) {
                case FAN_LOW: fanBits = 0b100; break;
                case FAN_MED: fanBits = 0b010; break;
                case FAN_HIGH: fanBits = 0b001; break;
                default: fanBits = 0b101;
            }
        }
        return 0xB20000 | (((fanBits << 5) | 0x1F) << 8) | (tempCode << 4) | (modeBits << 2);
    }

    static Signal coolix(int code) {
        final int hdrMark = 4480, hdrSpace = 4480, bitMark = 560, one = 1680, zero = 560, gap = 5040;
        List<Integer> p = new ArrayList<>();
        for (int rep = 0; rep < 2; rep++) {
            p.add(hdrMark); p.add(hdrSpace);
            for (int shift = 16; shift >= 0; shift -= 8) {
                int b = (code >> shift) & 0xFF;
                int[] pair = {b, (~b) & 0xFF};
                for (int v : pair) {
                    for (int bit = 7; bit >= 0; bit--) {
                        p.add(bitMark);
                        p.add(((v >> bit) & 1) == 1 ? one : zero);
                    }
                }
            }
            p.add(bitMark);
            if (rep == 0) p.add(gap);
        }
        return new Signal(38000, toArray(p));
    }

    // ------------------------------------------------------------------ Gree
    static byte[] greeState(boolean power, int temp, int mode, int fan, boolean swing, boolean alt) {
        int m;
        switch (mode) {
            case MODE_DRY: m = 2; break;
            case MODE_FAN: m = 3; break;
            case MODE_AUTO: m = 0; break;
            default: m = 1;
        }
        int f = (mode == MODE_DRY) ? 1 : fan;  // dry is always low fan on Gree
        int t = Math.max(16, Math.min(30, temp));
        int[] s = new int[8];
        s[0] = m | (power ? 0x08 : 0) | ((f & 3) << 4) | (swing ? 0x40 : 0);
        s[1] = (t - 16) & 0x0F;
        s[2] = 0x20;                 // light on
        s[3] = 0x50;
        s[4] = swing ? 0x01 : 0x00;  // vertical swing: auto
        s[5] = alt ? 0x00 : 0x20;
        s[6] = 0x00;
        if (alt) s[2] |= 0x40;       // YB1FA-style model bit
        s[7] = 0x00;
        int sum = 10;
        for (int i = 0; i < 4; i++) sum += s[i] & 0x0F;
        for (int i = 4; i < 7; i++) sum += (s[i] >> 4) & 0x0F;
        s[7] = ((sum & 0x0F) << 4) | (s[7] & 0x0F);
        byte[] out = new byte[8];
        for (int i = 0; i < 8; i++) out[i] = (byte) s[i];
        return out;
    }

    static Signal gree(boolean power, int temp, int mode, int fan, boolean swing, boolean alt) {
        byte[] s = greeState(power, temp, mode, fan, swing, alt);
        final int hdrMark = 9000, hdrSpace = 4500, bitMark = 620, one = 1600, zero = 540, msgSpace = 19980;
        List<Integer> p = new ArrayList<>();
        p.add(hdrMark); p.add(hdrSpace);
        for (int i = 0; i < 4; i++) lsbByte(p, s[i] & 0xFF, bitMark, one, zero);
        int footer = 0b010;  // 3 bits, LSB first
        for (int bit = 0; bit < 3; bit++) { p.add(bitMark); p.add(((footer >> bit) & 1) == 1 ? one : zero); }
        p.add(bitMark); p.add(msgSpace);
        for (int i = 4; i < 8; i++) lsbByte(p, s[i] & 0xFF, bitMark, one, zero);
        p.add(bitMark);
        return new Signal(38000, toArray(p));
    }

    private static void lsbByte(List<Integer> p, int v, int mark, int one, int zero) {
        for (int bit = 0; bit < 8; bit++) { p.add(mark); p.add(((v >> bit) & 1) == 1 ? one : zero); }
    }


    // --------------------------------------------------------------- Toshiba
    static Signal toshiba(boolean power, int temp, int mode, int fan) {
        int t = Math.max(17, Math.min(30, temp));
        int m;
        switch (mode) { case MODE_DRY: m = 2; break; case MODE_FAN: m = 4; break; case MODE_AUTO: m = 0; break; default: m = 1; }
        if (!power) m = 7;
        int f;
        switch (fan) { case FAN_LOW: f = 2; break; case FAN_MED: f = 4; break; case FAN_HIGH: f = 6; break; default: f = 0; }
        int[] s = {0xF2, 0x0D, 0x03, 0xFC, 0x01, (t - 17) << 4, (f << 5) | m, 0x00, 0};
        int x = 0;
        for (int i = 0; i < 8; i++) x ^= s[i];
        s[8] = x;
        List<Integer> p = new ArrayList<>();
        for (int rep = 0; rep < 2; rep++) {
            p.add(4400); p.add(4300);
            for (int v : s) msbByte(p, v, 543, 1623, 472);
            p.add(543);
            if (rep == 0) p.add(7048);
        }
        return new Signal(38000, toArray(p));
    }

    // ----------------------------------------------------------- Mitsubishi
    static Signal mitsubishi(boolean power, int temp, int mode, int fan, boolean swing) {
        int t = Math.max(16, Math.min(31, temp));
        int m, m2;
        switch (mode) {
            case MODE_DRY: m = 0x10; m2 = 0x32; break;
            case MODE_FAN: m = 0x38; m2 = 0x30; break;
            case MODE_AUTO: m = 0x20; m2 = 0x30; break;
            default: m = 0x18; m2 = 0x36;
        }
        int f;
        switch (fan) { case FAN_LOW: f = 1; break; case FAN_MED: f = 2; break; case FAN_HIGH: f = 3; break; default: f = 0x80; }
        int vane = swing ? (7 << 3) : 0x40;   // swing or auto vane
        int[] s = {0x23, 0xCB, 0x26, 0x01, 0x00, power ? 0x20 : 0x00, m, t - 16, m2, f | vane,
                0, 0, 0, 0, 0, 0, 0, 0};
        int sum = 0;
        for (int i = 0; i < 17; i++) sum += s[i];
        s[17] = sum & 0xFF;
        List<Integer> p = new ArrayList<>();
        for (int rep = 0; rep < 2; rep++) {
            p.add(3400); p.add(1750);
            for (int v : s) lsbByte(p, v, 450, 1300, 420);
            p.add(450);
            if (rep == 0) p.add(17100);
        }
        return new Signal(38000, toArray(p));
    }

    // -------------------------------------------------------------------- LG
    static Signal lg(boolean power, int temp, int mode, int fan) {
        int code;
        if (!power) {
            code = 0x88C0051;
        } else {
            int t = Math.max(16, Math.min(30, temp));
            int m;
            switch (mode) { case MODE_DRY: m = 1; break; case MODE_FAN: m = 2; break; case MODE_AUTO: m = 3; break; default: m = 0; }
            int f;
            switch (fan) { case FAN_LOW: f = 0; break; case FAN_MED: f = 2; break; case FAN_HIGH: f = 4; break; default: f = 5; }
            int n1 = 0, n2 = 0x8 | m, n3 = t - 15, n4 = f;
            int sum = (n1 + n2 + n3 + n4) & 0xF;
            code = (0x88 << 20) | (n1 << 16) | (n2 << 12) | (n3 << 8) | (n4 << 4) | sum;
        }
        List<Integer> p = new ArrayList<>();
        p.add(8500); p.add(4250);
        for (int bit = 27; bit >= 0; bit--) { p.add(550); p.add(((code >> bit) & 1) == 1 ? 1600 : 550); }
        p.add(550);
        return new Signal(38000, toArray(p));
    }

    // ---------------------------------------------------------------- Daikin
    static Signal daikin(boolean power, int temp, int mode, int fan, boolean swing) {
        int t = Math.max(18, Math.min(30, temp));
        int m;
        switch (mode) { case MODE_DRY: m = 2; break; case MODE_FAN: m = 6; break; case MODE_AUTO: m = 0; break; default: m = 3; }
        int f;
        switch (fan) { case FAN_LOW: f = 3; break; case FAN_MED: f = 5; break; case FAN_HIGH: f = 7; break; default: f = 0xA; }
        int[] a = {0x11, 0xDA, 0x27, 0x00, 0xC5, 0x00, 0x00, 0};
        int[] b = {0x11, 0xDA, 0x27, 0x00, 0x00, (m << 4) | 0x08 | (power ? 1 : 0),
                mode == MODE_FAN ? 0x32 : t * 2, 0x00, (f << 4) | (swing ? 0x0F : 0x00), 0x00,
                0x00, 0x06, 0x60, 0x00, 0x00, 0xC1, 0x80, 0x00, 0};
        a[7] = sumOf(a, 7);
        b[18] = sumOf(b, 18);
        List<Integer> p = new ArrayList<>();
        for (int i = 0; i < 5; i++) { p.add(428); p.add(428); }   // leader
        p.set(p.size() - 1, 25000);
        p.add(3650); p.add(1623);
        for (int v : a) lsbByte(p, v, 428, 1280, 428);
        p.add(428); p.add(35000);
        p.add(3650); p.add(1623);
        for (int v : b) lsbByte(p, v, 428, 1280, 428);
        p.add(428);
        return new Signal(38000, toArray(p));
    }

    private static int sumOf(int[] a, int n) { int s = 0; for (int i = 0; i < n; i++) s += a[i]; return s & 0xFF; }

    private static void msbByte(List<Integer> p, int v, int mark, int one, int zero) {
        for (int bit = 7; bit >= 0; bit--) { p.add(mark); p.add(((v >> bit) & 1) == 1 ? one : zero); }
    }

    // ------------------------------------------------------- custom / learned
    /**
     * Parses a learned code. Accepts:
     *  - Pronto hex: "0000 006D 0022 0002 0157 00AC ..."
     *  - raw microseconds: "9000,4500,560,560,..." optionally prefixed "38000:" for the carrier.
     */
    public static Signal parseCustom(String text) {
        String t = text.trim();
        if (t.isEmpty()) throw new IllegalArgumentException("โค้ดว่าง");
        String[] tok = t.split("[\\s,]+");
        if (tok.length > 4 && tok[0].equals("0000") && tok[1].matches("[0-9A-Fa-f]{4}")) {
            int[] w = new int[tok.length];
            for (int i = 0; i < tok.length; i++) w[i] = Integer.parseInt(tok[i], 16);
            double freq = 1000000.0 / (w[1] * 0.241246);
            double period = 1000000.0 / freq;
            int n1 = w[2], n2 = w[3];
            int count = (n1 + n2) * 2;
            if (count == 0 || 4 + count > w.length) throw new IllegalArgumentException("Pronto ไม่ครบ");
            int[] p = new int[count];
            for (int i = 0; i < count; i++) p[i] = (int) Math.round(w[4 + i] * period);
            return new Signal((int) Math.round(freq), p);
        }
        int freq = 38000;
        if (t.contains(":")) {
            String[] parts = t.split(":", 2);
            freq = Integer.parseInt(parts[0].trim().replaceAll("[^0-9]", ""));
            t = parts[1];
            tok = t.trim().split("[\\s,]+");
        }
        List<Integer> p = new ArrayList<>();
        for (String s : tok) {
            if (s.isEmpty()) continue;
            int v = Math.abs((int) Math.round(Double.parseDouble(s)));
            if (v > 0) p.add(v);
        }
        if (p.size() < 4) throw new IllegalArgumentException("ตัวเลขน้อยเกินไป");
        return new Signal(freq, toArray(p));
    }

    private static int[] toArray(List<Integer> l) {
        int[] a = new int[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }
}
