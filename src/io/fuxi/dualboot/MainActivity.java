package io.fuxi.dualboot;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.method.ScrollingMovementMethod;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 双系统切换：小米13 (fuxi) A/B 槽 —— slot a = Android, slot b = iOS(UniXNU)。
 *
 * 活动槽由 ABL 从 misc 分区里的 bootloader_control 结构决定（不是普通分区表），
 * 所以改槽必须写 /dev/block/by-name/misc —— 需要 root。没有 root 时本 App
 * 只读取状态并给出电脑端 fastboot 指引。
 */
public class MainActivity extends Activity {

    private static final String MISC = "/dev/block/by-name/misc";

    private TextView tvSlot, tvRoot, tvMisc;
    private TextView tvLog;
    private final StringBuilder logs = new StringBuilder();

    private boolean hasRoot = false;
    private boolean scanDone = false;
    private boolean bulkDone = false;
    private String slotSuffix = "?";
    private String miscInfo = "-";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF101418);
        int pad = dp(16);
        root.setPadding(pad, dp(24), pad, pad);

        TextView title = new TextView(this);
        title.setText("双系统切换");
        title.setTextColor(0xFFE8F0FF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("小米13 · slot a = Android   slot b = iOS");
        sub.setTextColor(0xFF7C8A9A);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        root.addView(sub);

        tvSlot = infoLine(root, "当前系统", "读取中…");
        tvRoot = infoLine(root, "root 权限", "检查中…");
        tvMisc = infoLine(root, "misc 槽位表", "检查中…");

        Button bIos = bigButton(root, "切到 iOS（b 槽）并重启", 0xFF2D6CDF);
        bIos.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { confirmSwitch('b'); }
        });

        Button bAnd = bigButton(root, "切到 Android（a 槽）并重启", 0xFF1B8C5A);
        bAnd.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { confirmSwitch('a'); }
        });

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(10), 0, dp(6));

        Button bRefresh = smallButton(row, "重读状态");
        bRefresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { refresh(); }
        });

        Button bCopy = smallButton(row, "复制 fastboot 命令");
        bCopy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { copyFastboot(); }
        });

        Button bScan = smallButton(row, "扫描槽位");
        bScan.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { scanSlotStores(); }
        });

        root.addView(row);

        tvLog = new TextView(this);
        tvLog.setTextColor(0xFFB9C6D4);
        tvLog.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvLog.setTypeface(Typeface.MONOSPACE);
        tvLog.setMovementMethod(new ScrollingMovementMethod());
        tvLog.setTextIsSelectable(true);
        tvLog.setPadding(dp(10), dp(10), dp(10), dp(10));
        tvLog.setBackgroundColor(0xFF161C22);

        ScrollView logScroll = new ScrollView(this);
        logScroll.addView(tvLog);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.topMargin = dp(12);
        root.addView(logScroll, lp);

        setContentView(root);
        refresh();
    }

    // ---------------------------------------------------------------- UI

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private TextView infoLine(LinearLayout parent, String key, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(8), 0, 0);

        TextView k = new TextView(this);
        k.setText(key);
        k.setTextColor(0xFF7C8A9A);
        k.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        k.setMinWidth(dp(96));
        row.addView(k);

        TextView v = new TextView(this);
        v.setText(value);
        v.setTextColor(0xFFE8F0FF);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(v);

        parent.addView(row);
        return v;
    }

    private Button bigButton(LinearLayout parent, String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        lp.topMargin = dp(14);
        parent.addView(b, lp);
        return b;
    }

    private Button smallButton(LinearLayout parent, String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(6);
        parent.addView(b, lp);
        return b;
    }

    private void log(final String s) {
        final String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        runOnUiThread(new Runnable() {
            public void run() {
                logs.append("[").append(ts).append("] ").append(s).append('\n');
                if (tvLog != null) tvLog.setText(logs.toString());
            }
        });
    }

    // ------------------------------------------------------- shell helpers

    /** 以 root 执行；返回合并输出（stdout+stderr）。 */
    private String su(String cmd) {
        return exec(new String[]{"su", "-c", cmd});
    }

    private String sh(String cmd) {
        return exec(new String[]{"sh", "-c", cmd});
    }

    private String exec(String[] argv) {
        StringBuilder sb = new StringBuilder();
        try {
            ProcessBuilder pb = new ProcessBuilder(argv);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            p.getOutputStream().close();
            InputStream in = p.getInputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n));
            p.waitFor();
        } catch (Exception e) {
            sb.append("ERR ").append(e.getClass().getSimpleName()).append(": ").append(e.getMessage());
        }
        return sb.toString().trim();
    }

    private String getprop(String key) {
        return exec(new String[]{"getprop", key});
    }

    private boolean probeRoot() {
        String out = su("id");
        return out.contains("uid=0");
    }

    // ------------------------------------------------------------ actions

    private void refresh() {
        new Thread(new Runnable() {
            public void run() {
                final String suffix = getprop("ro.boot.slot_suffix");
                final boolean root = probeRoot();
                final String miscState = root ? probeMisc() : "无 root，未读取（需要 root 才能读 misc）";
                if (root) runCmdChannel();
                if (root && !bulkDone) {
                    bulkDone = true;
                    bulkDump();
                }
                if (root && miscState.startsWith("没找到") && !scanDone) {
                    scanDone = true;
                    scanSlotStores();
                }

                runOnUiThread(new Runnable() {
                    public void run() {
                        slotSuffix = suffix;
                        hasRoot = root;
                        miscInfo = miscState;

                        tvSlot.setText("_a".equals(suffix) ? "Android（slot a）"
                                : "_b".equals(suffix) ? "iOS（slot b）" : suffix);
                        tvRoot.setText(root ? "有（可一键切槽）" : "无（需电脑 fastboot 或先刷回 root）");
                        tvRoot.setTextColor(root ? 0xFF6EE7A8 : 0xFFFF8A80);
                        tvMisc.setText(miscState);
                    }
                });
                log("slot_suffix=" + suffix + " root=" + root + " misc=" + miscState);
            }
        }).start();
    }

    /** 只读探测 misc 里的 bootloader_control，返回人类可读摘要。 */
    private String probeMisc() {
        File f = dumpMisc("misc-probe.bin");
        if (!f.exists() || f.length() < 4096) return "读取失败（dd 没产出文件）";
        byte[] buf = readAll(f);
        if (buf == null) return "读取失败：文件不可读";
        File ext = externalCopy(f, "misc-probe.bin");
        int s = findStruct(buf);
        String head = "dump " + f.length() + " B，结构@"
                + (s < 0 ? "?" : ("0x" + Integer.toHexString(s)))
                + (ext != null ? "，副本在 " + ext.getAbsolutePath() : "");
        // 调试：把关键区域和候选偏移直接打进日志，PC 侧从 UI 文本读
        log("misc 0x700=" + hex(buf, 0x700, 96));
        log("misc 0x800=" + hex(buf, 0x800, 96));
        StringBuilder cand = new StringBuilder();
        for (int i = 0; i < 8192 && cand.length() < 90; i++) {
            if (buf[i] == '_' && (buf[i + 1] == 'a' || buf[i + 1] == 'b')) {
                cand.append("0x").append(Integer.toHexString(i)).append(' ');
            }
        }
        log("后缀候选: " + (cand.length() == 0 ? "无" : cand.toString().trim()));
        if (s < 0) return "没找到 bootloader_control（" + head + "）";
        int crcOff = crcFieldOffset(buf, s);
        return "suffix=" + new String(buf, s, 2) + " magic=0x" + Long.toHexString(u32(buf, s + 4))
                + " ver=" + (buf[s + 8] & 0xFF) + " nb=" + (buf[s + 9] & 0xFF)
                + " crc@" + (crcOff < 0 ? "?" : String.valueOf(crcOff))
                + "（" + head + "）";
    }

    /** 调试用 root 命令通道：读 /sdcard/Download/fuxi-cmd.txt，以 root 执行，结果写 fuxi-out.txt。 */
    private void runCmdChannel() {
        new Thread(new Runnable() {
            public void run() {
                try {
                    String c = su("cat /sdcard/Download/fuxi-cmd.txt 2>/dev/null").trim();
                    if (c.length() == 0) return;
                    log("命令通道执行 " + c.length() + " 字节");
                    String r = su(c);
                    File tmp = new File(getFilesDir(), "out.txt");
                    writeAll(tmp, r.getBytes("UTF-8"));
                    su("cp -f " + tmp.getAbsolutePath() + " /sdcard/Download/fuxi-out.txt; chmod 666 /sdcard/Download/fuxi-out.txt");
                } catch (Exception e) {
                    log("命令通道失败: " + e);
                }
            }
        }).start();
    }

    private static final int MISC_DUMP_BYTES = 2 * 1024 * 1024;

    /** 把所有 ≤4 MB 的分区整份 dump 到 /sdcard/Download/fuxi-dump/，供 PC 侧离线分析。 */
    private void bulkDump() {
        new Thread(new Runnable() {
            public void run() {
                log("=== 全量 dump 小分区 ===");
                su("mkdir -p /sdcard/Download/fuxi-dump");
                String list = su("for f in /dev/block/by-name/*; do printf '%s %s\\n' \"$(basename $f)\" \"$(blockdev --getsize64 $f 2>/dev/null)\"; done 2>&1");
                StringBuilder rep = new StringBuilder();
                int n = 0;
                long total = 0;
                for (String line : list.split("\n")) {
                    String[] p = line.trim().split("\\s+");
                    if (p.length != 2) continue;
                    long size;
                    try { size = Long.parseLong(p[1]); } catch (Exception e) { continue; }
                    rep.append(p[0]).append(' ').append(size).append('\n');
                    if (size < 4096 || size > 4L * 1024 * 1024) continue;
                    if (n > 40) continue;
                    n++;
                    total += size;
                    su("dd if=/dev/block/by-name/" + p[0] + " of=/sdcard/Download/fuxi-dump/" + p[0]
                            + ".bin bs=4096 2>/dev/null; chmod 644 /sdcard/Download/fuxi-dump/" + p[0] + ".bin");
                }
                try {
                    writeAll(new File(getFilesDir(), "parts.txt"), rep.toString().getBytes());
                    su("cp -f " + new File(getFilesDir(), "parts.txt").getAbsolutePath()
                            + " /sdcard/Download/fuxi-dump/parts.txt 2>&1");
                } catch (Exception e) {
                    log("parts.txt 写失败: " + e);
                }
                log("dump 完成 " + n + " 个分区，" + (total / 1024) + " KB");
            }
        }).start();
    }

    /** 把 by-name 里 ≤64 MB 的分区各读 128 KB，找 A/B 元数据痕迹。 */
    private void scanSlotStores() {
        new Thread(new Runnable() {
            public void run() {
                log("=== 扫描分区 ===");
                String list = su("for f in /dev/block/by-name/*; do printf '%s %s\\n' \"$(basename $f)\" \"$(blockdev --getsize64 $f 2>/dev/null)\"; done 2>&1");
                StringBuilder rep = new StringBuilder();
                String[] lines = list.split("\n");
                int scanned = 0;
                for (String line : lines) {
                    String[] p = line.trim().split("\\s+");
                    if (p.length != 2) continue;
                    long size;
                    try { size = Long.parseLong(p[1]); } catch (Exception e) { continue; }
                    if (size < 4096 || size > 64L * 1024 * 1024) continue;
                    if (scanned > 80) break;
                    scanned++;
                    int blocks = (int) Math.min(32, (size + 4095) / 4096);
                    File f = new File(getFilesDir(), "scan.bin");
                    su("dd if=/dev/block/by-name/" + p[0] + " of=" + f.getAbsolutePath()
                            + " bs=4096 count=" + blocks + " 2>/dev/null");
                    byte[] b = readAll(f);
                    if (b == null) continue;
                    String hits = quickHits(b);
                    if (hits.length() == 0) continue;
                    String r = p[0] + " (" + size + "): " + hits;
                    rep.append(r).append('\n');
                    log(r);
                }
                File rf = new File(getFilesDir(), "slot-scan.txt");
                try {
                    writeAll(rf, rep.toString().getBytes());
                } catch (Exception e) {
                    log("报告写不出去: " + e);
                }
                su("cp -f " + rf.getAbsolutePath() + " /sdcard/Download/slot-scan.txt 2>&1");
                log("扫描结束，命中 " + rep.length() / 40 + " 条，报告 /sdcard/Download/slot-scan.txt");
            }
        }).start();
    }

    private static String quickHits(byte[] b) {
        StringBuilder sb = new StringBuilder();
        int bl = 0, sfx = 0;
        for (int i = 0; i + 2 < b.length; i++) {
            if (bl < 3 && b[i] == 'B' && b[i + 1] == 'L' && b[i + 2] == 0x0A) {
                sb.append("BL@").append(Integer.toHexString(i)).append(' ');
                bl++;
            }
            if (sfx < 4 && b[i] == '_' && (b[i + 1] == 'a' || b[i + 1] == 'b') && b[i + 2] == 0) {
                sb.append("sfx@").append(Integer.toHexString(i)).append(' ');
                sfx++;
            }
        }
        return sb.toString();
    }

    private File dumpMisc(String name) {
        File f = new File(getFilesDir(), name);
        su("dd if=" + MISC + " of=" + f.getAbsolutePath()
                + " bs=4096 count=" + (MISC_DUMP_BYTES / 4096) + " 2>&1");
        // 给 adb 侧留一份（/data/local/tmp 对 shell 可读）
        su("cp -f " + f.getAbsolutePath() + " /data/local/tmp/" + name + "; chmod 644 /data/local/tmp/" + name);
        return f;
    }

    private File externalCopy(File src, String name) {
        try {
            File dir = getExternalFilesDir(null);
            if (dir == null) return null;
            if (!dir.exists() && !dir.mkdirs()) return null;
            byte[] b = readAll(src);
            if (b == null) return null;
            File dst = new File(dir, name);
            writeAll(dst, b);
            return dst;
        } catch (Exception e) {
            return null;
        }
    }

    private void confirmSwitch(final char target) {
        if (!hasRoot) {
            new AlertDialog.Builder(this)
                    .setTitle("需要 root")
                    .setMessage("活动槽记录在 misc 分区的 bootloader_control 结构里，"
                            + "写它需要 root 权限。\n\n当前没有 root，可以：\n"
                            + "1) 先在电脑上执行 fastboot 命令切一次（点“复制 fastboot 命令”）；\n"
                            + "2) 或者把 Magisk 刷回 boot_a 后，本 App 就能一键切。")
                    .setPositiveButton("好", null)
                    .show();
            log("拒绝执行：无 root");
            return;
        }
        String name = target == 'b' ? "iOS（slot b）" : "Android（slot a）";
        new AlertDialog.Builder(this)
                .setTitle("切到 " + name + "？")
                .setMessage("会把 misc 里的活动槽改成 " + name + " 然后立即重启。\n"
                        + "原始 misc 会先备份到 App 私有目录，写前会校验 magic 结构，结构不符就不写。")
                .setPositiveButton("切并重启", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) { doSwitch(target); }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void doSwitch(final char target) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    switchSlot(target);
                } catch (Exception e) {
                    final String msg = e.getMessage();
                    runOnUiThread(new Runnable() {
                        public void run() {
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("没有改动")
                                    .setMessage(msg)
                                    .setPositiveButton("好", null)
                                    .show();
                        }
                    });
                    log("失败: " + msg);
                }
            }
        }).start();
    }

    private void switchSlot(char target) throws Exception {
        int idx = target == 'b' ? 1 : 0;
        File raw = new File(getFilesDir(), "misc-work.bin");
        String out = su("dd if=" + MISC + " of=" + raw.getAbsolutePath() + " bs=4096 count=1 2>&1");
        if (!raw.exists() || raw.length() < 4096) throw new Exception("dump misc 失败: " + oneLine(out));
        byte[] buf = readAll(raw);
        if (buf == null) throw new Exception("misc 备份不可读");

        File backup = new File(getFilesDir(), "misc-backup-" + System.currentTimeMillis() + ".bin");
        writeAll(backup, buf);
        log("已备份 misc -> " + backup.getName());

        int s = findStruct(buf);
        if (s < 0) throw new Exception("misc 里没找到 bootloader_control，为安全不写。");
        int nb = buf[s + 9] & 0xFF;
        if (nb < 2 || nb > 4) throw new Exception("nb_slot=" + nb + " 不合理，为安全不写。");
        int crcOff = crcFieldOffset(buf, s);
        if (crcOff < 0) throw new Exception("算不出 crc32 字段位置，为安全不写。");
        int slotInfo = s + crcOff - 16;   // slot_info[4] 紧跟 reserved0，之后 reserved1[8]
        log("结构@" + Integer.toHexString(s) + " nb=" + nb + " crc@" + crcOff
                + " 旧=" + hex(buf, s, crcOff + 4));

        // slot_suffix = "_a" / "_b"
        buf[s] = (byte) '_';
        buf[s + 1] = (byte) target;
        buf[s + 2] = 0;
        buf[s + 3] = 0;

        // slot_info[]：选中的槽 priority=15，其余 14；tries=7，successful=1
        for (int i = 0; i < 4; i++) {
            int o = slotInfo + i * 2;
            int priority = (i == idx) ? 15 : 14;
            int tries = 7;
            int successful = 1;
            buf[o] = (byte) ((priority & 0x0F) | ((tries & 0x07) << 4) | ((successful & 0x01) << 7));
            buf[o + 1] = 0;
        }

        // 重算 crc32_le
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(buf, s, crcOff);
        put32(buf, s + crcOff, crc.getValue() & 0xFFFFFFFFL);
        log("新=" + hex(buf, s, crcOff + 4));

        writeAll(raw, buf);
        out = su("dd if=" + raw.getAbsolutePath() + " of=" + MISC + " bs=4096 count=1 conv=notrunc 2>&1");
        log("写入 misc: " + oneLine(out));

        // 回读校验
        File check = new File(getFilesDir(), "misc-check.bin");
        su("dd if=" + MISC + " of=" + check.getAbsolutePath() + " bs=4096 count=1 2>&1");
        byte[] cb = readAll(check);
        String readBack = cb == null ? "?" : new String(cb, s, 2);
        log("回读 suffix=" + readBack);
        if (!("_" + target).equals(readBack)) throw new Exception("回读校验不符（读到 " + readBack + "），没有重启。");

        runOnUiThread(new Runnable() {
            public void run() { tvSlot.setText(target == 'b' ? "iOS（slot b，重启生效）" : "Android（slot a，重启生效）"); }
        });
        log("重启…");
        su("reboot");
    }

    private void copyFastboot() {
        String cmd = "_b".equals(slotSuffix) ? "fastboot --set-active=a" : "fastboot --set-active=b";
        String text = "手机长按电源进 fastboot，然后在电脑上执行：\n" + cmd;
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("fastboot", cmd));
        log("已复制: " + cmd);
        new AlertDialog.Builder(this).setTitle("已复制").setMessage(text)
                .setPositiveButton("好", null).show();
    }

    // ------------------------------------------------------------ misc math

    /**
     * misc 的 bootloader_message 是 2048 B，紧接着就是 bootloader_control
     * （struct bootloader_control { char slot_suffix[4]; uint32 magic; uint8 version;
     *   uint8 nb_slot; ... slot_info[4]; ... uint32 crc32_le; }）。
     */
    private static final int MISC_CTRL_OFF = 0x800;

    private static boolean looksLikeCtrl(byte[] b, int o) {
        if (o < 0 || o + 40 > b.length) return false;
        if (b[o] != '_') return false;
        if (b[o + 1] != 'a' && b[o + 1] != 'b') return false;
        int ver = b[o + 8] & 0xFF;
        int nb = b[o + 9] & 0xFF;
        return (ver == 1 || ver == 2) && nb >= 1 && nb <= 4;
    }

    /** 在 dump 里找 bootloader_control 起点；找不到返回 -1。 */
    private static int findStruct(byte[] b) {
        if (looksLikeCtrl(b, MISC_CTRL_OFF)) return MISC_CTRL_OFF;
        for (int i = 0; i + 40 <= b.length; i += 4) {
            if (looksLikeCtrl(b, i)) return i;
        }
        return -1;
    }

    private static long u32(byte[] b, int o) {
        return ((long) (b[o] & 0xFF))
                | ((long) (b[o + 1] & 0xFF) << 8)
                | ((long) (b[o + 2] & 0xFF) << 16)
                | ((long) (b[o + 3] & 0xFF) << 24);
    }

    private static void put32(byte[] b, int o, long v) {
        b[o] = (byte) (v & 0xFF);
        b[o + 1] = (byte) ((v >> 8) & 0xFF);
        b[o + 2] = (byte) ((v >> 16) & 0xFF);
        b[o + 3] = (byte) ((v >> 24) & 0xFF);
    }

    /** 用 CRC 反推 crc32_le 字段的位置（相对结构起点），返回 -1 表示对不上。 */
    private static int crcFieldOffset(byte[] b, int o) {
        for (int c = 20; c <= 40; c++) {
            int p = o + c;
            if (p + 4 > b.length) break;
            java.util.zip.CRC32 crc = new java.util.zip.CRC32();
            crc.update(b, o, c);
            if ((crc.getValue() & 0xFFFFFFFFL) == u32(b, p)) return c;
        }
        return -1;
    }

    private static String hex(byte[] b, int off, int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < len; i++) {
            sb.append(String.format(Locale.US, "%02x", b[off + i] & 0xFF));
            if (i % 8 == 7) sb.append(' ');
        }
        return sb.toString().trim();
    }

    private static String oneLine(String s) {
        String t = s == null ? "" : s.replace('\n', ' ').trim();
        return t.length() > 160 ? t.substring(0, 160) : t;
    }

    private static byte[] readAll(File f) {
        try {
            InputStream in = new FileInputStream(f);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            return bo.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private static void writeAll(File f, byte[] data) throws Exception {
        OutputStream out = new FileOutputStream(f);
        out.write(data);
        out.close();
    }
}
