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

    public static final int PROTO_COOLIX = 0, PROTO_GREE = 1;
    public static final String[] PROTOCOL_NAMES = {
            "แบบที่ 1 — Coolix (Midea/OEM)",
            "แบบที่ 2 — Gree (YAW1F)"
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
            case PROTO_GREE: return gree(power, temp, mode, fan, swing);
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
    static byte[] greeState(boolean power, int temp, int mode, int fan, boolean swing) {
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
        s[5] = 0x20;
        s[6] = 0x00;
        s[7] = 0x00;
        int sum = 10;
        for (int i = 0; i < 4; i++) sum += s[i] & 0x0F;
        for (int i = 4; i < 7; i++) sum += (s[i] >> 4) & 0x0F;
        s[7] = ((sum & 0x0F) << 4) | (s[7] & 0x0F);
        byte[] out = new byte[8];
        for (int i = 0; i < 8; i++) out[i] = (byte) s[i];
        return out;
    }

    static Signal gree(boolean power, int temp, int mode, int fan, boolean swing) {
        byte[] s = greeState(power, temp, mode, fan, swing);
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
