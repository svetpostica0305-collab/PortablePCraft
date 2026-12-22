package it.portablepcraft.client;

import it.portablepcraft.Fs;
import it.portablepcraft.Net;
import it.portablepcraft.Pcraft;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.LiteralText;
import net.minecraft.text.TranslatableText;
import java.util.*;

public class OsScreen extends Screen {
    private static final String[] APPS = {"files", "trash", "remote", "notes", "browser", "terminal", "calc", "settings"};
    private static final int[] THEMES = {0xFF1F5FBF, 0xFF2E7D32, 0xFF7B1FA2, 0xFF303030};

    private CompoundTag state;
    private String app = "desktop", path = "", status = "";
    private int disk, scroll, x, y, w, h;
    private String selected;          // percorso selezionato
    private int trashSel = -1;
    // appunti
    private int clipDisk;
    private String clipPath, clipOp;
    // blocco note
    private int noteDisk, cursor;
    private String noteDir = "", noteName = "nuovo.txt";
    private final StringBuilder note = new StringBuilder();
    private final List<String> log = new ArrayList<>();
    private String calc = "", ip = "";
    private TextFieldWidget field;

    public OsScreen(CompoundTag state) {
        super(new TranslatableText("gui.portablepcraft.title"));
        this.state = state;
        this.disk = state.getInt("local");
    }

    private static String tr(String k, Object... a) { return I18n.translate("gui.portablepcraft." + k, a); }
    private CompoundTag disk(int id) {
        ListTag l = state.getList("disks", 10);
        for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getInt("id") == id) return l.getCompound(i);
        return null;
    }
    private CompoundTag local() { return disk(state.getInt("local")); }
    private boolean phone() { return local() != null && local().getString("type").equals("phone"); }

    private void send(String op, int d, String p, String a, String b) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(op);
        buf.writeInt(d);
        buf.writeString(p);
        buf.writeString(a);
        buf.writeString(b);
        ClientPlayNetworking.send(Net.ACT, buf);
    }
    private void act(String op, String p, String a) { send(op, disk, p, a, ""); }

    public void update(CompoundTag t) {
        state = t;
        if (disk(disk) == null) { disk = t.getInt("local"); path = ""; }
        if (Fs.find(disk(disk), path) == null) path = "";
        selected = null;
        trashSel = -1;
        rebuild();
    }
    public void message(String m) {
        status = m;
        for (String line : m.split("\n")) log.add(line);
    }
    private void rebuild() { if (client != null) init(client, width, height); }
    private void show(String a) { app = a; scroll = 0; status = ""; rebuild(); }

    private void button(int bx, int by, int bw, String label, Runnable r) {
        addButton(new ButtonWidget(bx, by, bw, 18, new LiteralText(label), b -> r.run()));
    }
    /** Fila di pulsanti che va a capo; restituisce la y successiva. */
    private int toolbar(int by, Object... pairs) {
        int cols = phone() ? 4 : 6, bw = (w - 8) / cols, i = 0;
        for (; i * 2 < pairs.length; i++)
            button(x + 4 + (i % cols) * bw, by + (i / cols) * 20, bw - 2, tr((String) pairs[i * 2]), (Runnable) pairs[i * 2 + 1]);
        return by + ((i + cols - 1) / cols) * 20;
    }
    private TextFieldWidget input(int by, String value, int max) {
        TextFieldWidget f = new TextFieldWidget(textRenderer, x + 6, by, w - 12, 16, new LiteralText(""));
        f.setMaxLength(max);
        f.setText(value);
        children.add(f);
        return f;
    }

    private int listTop;

    @Override protected void init() {
        client.keyboard.setRepeatEvents(true);
        w = Math.min(phone() ? 180 : 310, width - 8);
        h = Math.min(230, height - 8);
        x = (width - w) / 2;
        y = (height - h) / 2;
        field = null;
        if (!app.equals("desktop")) button(x + w - 20, y + 1, 18, "X", () -> show("desktop"));
        int top = y + 22;
        switch (app) {
            case "desktop": {
                int cols = phone() ? 3 : 4, cw = w / cols;
                for (int i = 0; i < APPS.length; i++) {
                    String a = APPS[i];
                    button(x + (i % cols) * cw + 2, top + 24 + (i / cols) * 48, cw - 4, tr(a), () -> show(a));
                }
                break;
            }
            case "files": {
                ListTag l = state.getList("disks", 10);
                int bw = (w - 8) / Math.max(1, l.size());
                for (int i = 0; i < l.size(); i++) {
                    CompoundTag d = l.getCompound(i);
                    int id = d.getInt("id");
                    String label = (d.getBoolean("isRemote") ? "R" : d.getString("letter")) + ":\\";
                    button(x + 4 + i * bw, top, bw - 2, label, () -> { disk = id; path = ""; selected = null; scroll = 0; rebuild(); });
                }
                field = input(top + 22, "", 24);
                listTop = toolbar(top + 42,
                    "up", (Runnable) () -> { path = Fs.parent(path); selected = null; scroll = 0; rebuild(); },
                    "open", (Runnable) () -> { if (selected != null) open(selected); },
                    "newdir", (Runnable) () -> act("mkdir", path, field.getText()),
                    "newtxt", (Runnable) () -> act("touch", path, field.getText()),
                    "rename", (Runnable) () -> { if (selected != null) act("rename", selected, field.getText()); },
                    "delete", (Runnable) () -> { if (selected != null) act("delete", selected, ""); },
                    "copy", (Runnable) () -> clip("copy"),
                    "cut", (Runnable) () -> clip("move"),
                    "paste", (Runnable) () -> { if (clipPath != null) send(clipOp, clipDisk, clipPath, String.valueOf(disk), path); },
                    "export", (Runnable) () -> { if (selected != null) act("export", selected, ""); },
                    "import", (Runnable) () -> act("import", path, ""),
                    "book", (Runnable) () -> act("book", path, "")) + 12;
                if (disk(disk) != null && disk(disk).getString("type").equals("usb")) {
                    listTop = toolbar(listTop - 10,
                        "format", (Runnable) () -> act("format", "", ""),
                        "letter", (Runnable) () -> act("letter", "", field.getText())) + 12;
                }
                break;
            }
            case "trash":
                listTop = toolbar(top,
                    "restore", (Runnable) () -> { if (trashSel >= 0) act("restore", "", String.valueOf(trashSel)); },
                    "emptytrash", (Runnable) () -> act("empty", "", "")) + 4;
                break;
            case "remote":
                field = input(top + 14, ip, 20);
                toolbar(top + 36,
                    "connect", (Runnable) () -> { ip = field.getText(); send("connect", disk, "", ip, ""); },
                    "disconnect", (Runnable) () -> send("disconnect", disk, "", "", ""),
                    "files", (Runnable) () -> {
                        ListTag l = state.getList("disks", 10);
                        for (int i = 0; i < l.size(); i++)
                            if (l.getCompound(i).getBoolean("isRemote")) { disk = l.getCompound(i).getInt("id"); path = ""; show("files"); }
                    });
                break;
            case "notes":
                field = input(top, noteName, 24);
                field.setChangedListener(t -> noteName = t);
                toolbar(top + 20,
                    "save", (Runnable) () -> send("save", noteDisk == 0 ? disk : noteDisk, noteDir, note.toString(), noteName),
                    "new", (Runnable) () -> { note.setLength(0); cursor = 0; noteName = "nuovo.txt"; noteDir = path; noteDisk = disk; rebuild(); },
                    "book", (Runnable) () -> act("book", path, ""));
                break;
            case "terminal":
                field = input(y + h - 34, "", 60);
                setInitialFocus(field);
                if (!field.isFocused()) field.changeFocus(true);
                break;
            case "calc": {
                String keys = "789/456*123-C0=+.";
                int bw = (w - 8) / 4;
                for (int i = 0; i < keys.length(); i++) {
                    char c = keys.charAt(i);
                    button(x + 4 + (i % 4) * bw, top + 26 + (i / 4) * 22, bw - 2, String.valueOf(c), () -> press(c));
                }
                break;
            }
            case "settings":
                field = input(top + 14, local().getString("name"), 24);
                button(x + 4, top + 36, w - 8, tr("setname"), () -> send("devname", state.getInt("local"), "", field.getText(), ""));
                button(x + 4, top + 58, w - 8, tr(local().getBoolean("remote") ? "remote_on" : "remote_off"),
                    () -> send("toggle", state.getInt("local"), "", "", ""));
                button(x + 4, top + 80, w - 8, tr("theme"), () -> send("theme", state.getInt("local"), "", "", ""));
                break;
            default:
        }
    }

    private void clip(String op) {
        if (selected == null) return;
        clipDisk = disk;
        clipPath = selected;
        clipOp = op;
        message(tr("copied"));
    }
    private void open(String p) {
        CompoundTag n = Fs.find(disk(disk), p);
        if (n == null) return;
        if (n.getBoolean("dir")) { path = p; selected = null; scroll = 0; rebuild(); return; }
        noteDisk = disk;
        noteDir = Fs.parent(p);
        noteName = n.getString("name");
        note.setLength(0);
        note.append(n.getString("text"));
        cursor = note.length();
        show("notes");
    }

    // ---- calcolatrice: valuta da sinistra a destra ----
    private void press(char c) {
        if (c == 'C') calc = "";
        else if (c == '=') calc = solve(calc);
        else if (calc.length() < 24) {
            if (calc.startsWith("E")) calc = "";
            calc += c;
        }
    }
    private static String solve(String e) {
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("([+\\-*/]?)(-?[0-9.]+)").matcher(e);
            double r = 0;
            int end = 0;
            while (m.find()) {
                if (m.start() != end || (end > 0 && m.group(1).isEmpty())) return "Errore";
                double v = Double.parseDouble(m.group(2));
                String o = m.group(1);
                r = end == 0 ? (o.equals("-") ? -v : v) : o.equals("+") ? r + v : o.equals("-") ? r - v : o.equals("*") ? r * v : r / v;
                end = m.end();
            }
            if (end != e.length() || Double.isInfinite(r) || Double.isNaN(r)) return "Errore";
            return r == Math.rint(r) && Math.abs(r) < 1e15 ? String.valueOf((long) r) : String.valueOf(r);
        } catch (NumberFormatException ex) { return "Errore"; }
    }

    // ---- input ----
    private ListTag rows() {
        CompoundTag d = disk(disk);
        if (app.equals("trash")) return d.getList("trash", 10);
        CompoundTag n = Fs.find(d, path);
        return n == null ? new ListTag() : Fs.kids(n);
    }
    private boolean editing() { return app.equals("notes") && (field == null || !field.isFocused()); }
    private void type(String s) {
        if (note.length() + s.length() > Fs.MAX_TEXT) return;
        note.insert(cursor, s);
        cursor += s.length();
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (field != null && field.isFocused()) field.changeFocus(true);
        setFocused(null);
        if (super.mouseClicked(mx, my, button)) return true;
        if ((app.equals("files") || app.equals("trash")) && mx >= x && mx < x + w && my >= listTop && my < y + h - 20) {
            int i = scroll + (int) (my - listTop) / 12;
            if (i < rows().size()) {
                if (app.equals("trash")) trashSel = i;
                else {
                    String name = rows().getCompound(i).getString("name");
                    String p = path.isEmpty() ? name : path + "/" + name;
                    if (p.equals(selected)) open(p);
                    else { selected = p; field.setText(name); }
                }
            }
            return true;
        }
        return false;
    }
    @Override public boolean mouseScrolled(double mx, double my, double amount) {
        scroll = Math.max(0, Math.min(scroll - (int) Math.signum(amount), Math.max(0, rows().size() - 1)));
        return true;
    }
    @Override public boolean charTyped(char c, int mods) {
        if (editing()) { type(String.valueOf(c)); return true; }
        return super.charTyped(c, mods);
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256) return super.keyPressed(key, scan, mods); // Esc
        if (app.equals("terminal") && (key == 257 || key == 335) && field != null) {
            String line = field.getText();
            field.setText("");
            log.add("> " + line);
            act("term", path, line);
            return true;
        }
        if (editing()) {
            if (isPaste(key)) type(client.keyboard.getClipboard().replace("\r", ""));
            else if (key == 257 || key == 335) type("\n");
            else if (key == 259 && cursor > 0) note.deleteCharAt(--cursor);
            else if (key == 261 && cursor < note.length()) note.deleteCharAt(cursor);
            else if (key == 263 && cursor > 0) cursor--;
            else if (key == 262 && cursor < note.length()) cursor++;
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    // ---- disegno ----
    private void text(MatrixStack m, String s, int tx, int ty, int color) {
        textRenderer.draw(m, textRenderer.trimToWidth(s, x + w - 4 - tx), tx, ty, color);
    }
    private void icon(MatrixStack m, String name, int ix, int iy) {
        client.getTextureManager().bindTexture(Pcraft.id("textures/gui/" + name + ".png"));
        drawTexture(m, ix, iy, 0, 0, 16, 16, 16, 16);
    }

    @Override public void render(MatrixStack m, int mx, int my, float delta) {
        renderBackground(m);
        CompoundTag d = disk(disk);
        if (d == null || local() == null) return;
        fill(m, x - 2, y - 2, x + w + 2, y + h + 2, 0xFF101010);
        fill(m, x, y, x + w, y + h, 0xFFE8E8E8);
        fill(m, x, y, x + w, y + 20, THEMES[local().getInt("theme") % THEMES.length]);
        text(m, app.equals("desktop") ? title.getString() : tr(app), x + 6, y + 6, 0xFFFFFF);
        fill(m, x, y + h - 16, x + w, y + h, THEMES[local().getInt("theme") % THEMES.length]);
        text(m, status.isEmpty() ? local().getString("name") + "  " + Fs.ip(local().getInt("id")) : status, x + 4, y + h - 12, 0xFFFFFF);
        int top = y + 22;
        switch (app) {
            case "desktop": {
                int cols = phone() ? 3 : 4, cw = w / cols;
                for (int i = 0; i < APPS.length; i++)
                    icon(m, APPS[i], x + (i % cols) * cw + cw / 2 - 8, top + 6 + (i / cols) * 48);
                break;
            }
            case "files":
            case "trash": {
                int used = d.getInt("used"), cap = d.getInt("cap");
                if (app.equals("files")) {
                    text(m, d.getString("letter") + ":\\" + path.replace('/', '\\'), x + 6, listTop - 10, 0x202020);
                    fill(m, x + 6, y + h - 19, x + w - 6, y + h - 17, 0xFFAAAAAA);
                    fill(m, x + 6, y + h - 19, x + 6 + (w - 12) * Math.min(used, cap) / cap, y + h - 17, used * 10 > cap * 9 ? 0xFFD32F2F : 0xFF1E88E5);
                }
                ListTag l = rows();
                for (int i = scroll, row = listTop; i < l.size() && row + 12 <= y + h - 20; i++, row += 12) {
                    CompoundTag n = app.equals("trash") ? l.getCompound(i).getCompound("node") : l.getCompound(i);
                    String p = path.isEmpty() ? n.getString("name") : path + "/" + n.getString("name");
                    boolean sel = app.equals("trash") ? i == trashSel : p.equals(selected);
                    if (sel) fill(m, x + 2, row, x + w - 2, row + 12, 0xFFB3D4FC);
                    fill(m, x + 6, row + 2, x + 14, row + 10, n.getBoolean("dir") ? 0xFFFFC928 : 0xFF90A4AE);
                    text(m, n.getString("name"), x + 18, row + 2, 0x101010);
                }
                if (l.isEmpty()) text(m, tr("nothing"), x + 6, listTop + 2, 0x707070);
                break;
            }
            case "remote":
                text(m, tr("iphint"), x + 6, top + 3, 0x202020);
                break;
            case "notes": {
                int ty = top + 44, max = y + h - 20;
                List<String> lines = new ArrayList<>();
                StringBuilder line = new StringBuilder();
                String shown = new StringBuilder(note).insert(cursor, '_').toString();
                for (char c : shown.toCharArray()) {
                    if (c == '\n' || textRenderer.getWidth(line.toString() + c) > w - 16) { lines.add(line.toString()); line.setLength(0); }
                    if (c != '\n') line.append(c);
                }
                lines.add(line.toString());
                int visible = Math.max(1, (max - ty) / 10);
                int cursorLine = 0;
                for (int i = 0; i < lines.size(); i++) {
                    if (lines.get(i).indexOf('_') >= 0) cursorLine = i;
                }
                int first = Math.max(0, cursorLine - visible + 1);
                for (int i = first; i < lines.size() && i < first + visible; i++) text(m, lines.get(i), x + 8, ty + (i - first) * 10, 0x101010);
                break;
            }
            case "browser":
                text(m, "http://", x + 8, top + 6, 0x606060);
                text(m, tr("e404"), x + 8, top + 40, 0xB71C1C);
                text(m, tr("e404b"), x + 8, top + 52, 0xB71C1C);
                break;
            case "terminal": {
                fill(m, x + 2, top, x + w - 2, y + h - 36, 0xFF000000);
                int visible = (y + h - 40 - top) / 10, first = Math.max(0, log.size() - visible);
                for (int i = first; i < log.size(); i++) text(m, log.get(i), x + 6, top + 4 + (i - first) * 10, 0x33FF33);
                break;
            }
            case "calc":
                fill(m, x + 4, top + 4, x + w - 4, top + 22, 0xFFFFFFFF);
                text(m, calc.isEmpty() ? "0" : calc, x + 8, top + 9, 0x000000);
                break;
            case "settings":
                text(m, tr("devname"), x + 6, top + 3, 0x202020);
                break;
            default:
        }
        if (field != null) field.render(m, mx, my, delta);
        super.render(m, mx, my, delta);
    }

    @Override public void onClose() {
        send("close", 0, "", "", "");
        super.onClose();
    }
    @Override public void removed() { client.keyboard.setRepeatEvents(false); }
    @Override public boolean isPauseScreen() { return false; }
}
