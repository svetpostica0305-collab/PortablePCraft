package it.portablepcraft;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;
import java.util.UUID;

/** Tutti i dischi sono salvati nel mondo; gli oggetti conservano solo l'ID. */
public class Fs extends PersistentState {
    public static final String KEY = "portablepcraft_disks";
    public static final int MAX_DEPTH = 16, MAX_TEXT = 4000;
    private CompoundTag disks = new CompoundTag();
    private int next = 1;

    public Fs() { super(KEY); }
    public static Fs get(MinecraftServer s) {
        return s.getOverworld().getPersistentStateManager().getOrCreate(Fs::new, KEY);
    }
    @Override public void fromTag(CompoundTag t) { disks = t.getCompound("disks"); next = Math.max(1, t.getInt("next")); }
    @Override public CompoundTag toTag(CompoundTag t) { t.put("disks", disks); t.putInt("next", next); return t; }

    public CompoundTag disk(int id) {
        String k = String.valueOf(id);
        return disks.contains(k) ? disks.getCompound(k) : null;
    }
    public int create(String type, UUID owner) {
        int id = next++;
        CompoundTag d = new CompoundTag();
        d.putInt("id", id);
        d.putString("type", type);
        d.putString("name", (type.equals("usb") ? "USB-" : "PC-") + id);
        d.putString("owner", owner.toString());
        d.putString("letter", type.equals("usb") ? "D" : "C");
        d.put("root", node("", true, ""));
        d.put("trash", new ListTag());
        if (type.equals("pc")) {
            CompoundTag sys = node("System32", true, "");
            sys.putBoolean("prot", true);
            kids(d.getCompound("root")).add(sys);
        }
        disks.put(String.valueOf(id), d);
        markDirty();
        return id;
    }
    public static String ip(int id) { return "192.168." + (1 + id / 254) + "." + (id % 254); }
    public static int idFromIp(String ip) {
        String[] p = ip.trim().split("\\.");
        try {
            if (p.length == 4 && p[0].equals("192") && p[1].equals("168"))
                return (Integer.parseInt(p[2]) - 1) * 254 + Integer.parseInt(p[3]);
        } catch (NumberFormatException ignored) { }
        return -1;
    }

    public static CompoundTag node(String name, boolean dir, String text) {
        CompoundTag n = new CompoundTag();
        n.putString("name", name);
        n.putBoolean("dir", dir);
        if (dir) n.put("kids", new ListTag()); else n.putString("text", text);
        return n;
    }
    public static ListTag kids(CompoundTag n) {
        if (!n.contains("kids")) n.put("kids", new ListTag());
        return n.getList("kids", 10);
    }
    public static CompoundTag child(CompoundTag dir, String name) {
        ListTag l = kids(dir);
        for (int i = 0; i < l.size(); i++)
            if (l.getCompound(i).getString("name").equalsIgnoreCase(name)) return l.getCompound(i);
        return null;
    }
    /** "" e' la radice. */
    public static CompoundTag find(CompoundTag disk, String path) {
        CompoundTag n = disk.getCompound("root");
        for (String part : path.split("/")) {
            if (part.isEmpty()) continue;
            if (!n.getBoolean("dir")) return null;
            n = child(n, part);
            if (n == null) return null;
        }
        return n;
    }
    public static String parent(String p) { int i = p.lastIndexOf('/'); return i < 0 ? "" : p.substring(0, i); }
    public static int depth(String p) { return p.isEmpty() ? 0 : p.split("/").length; }
    public static int height(CompoundTag n) {
        int h = 0;
        if (n.getBoolean("dir")) for (int i = 0; i < kids(n).size(); i++) h = Math.max(h, height(kids(n).getCompound(i)));
        return h + 1;
    }
    public static void remove(CompoundTag dir, CompoundTag n) {
        ListTag l = kids(dir);
        for (int i = 0; i < l.size(); i++)
            if (l.getCompound(i).getString("name").equals(n.getString("name"))) { l.remove(i); return; }
    }
    public static String clean(String s) {
        s = s.replace("/", "").replace("\\", "").trim();
        return s.length() > 24 ? s.substring(0, 24) : s;
    }
    public static String unique(CompoundTag dir, String name) {
        if (child(dir, name) == null) return name;
        int dot = name.lastIndexOf('.');
        String a = dot > 0 ? name.substring(0, dot) : name, b = dot > 0 ? name.substring(dot) : "";
        int i = 2;
        while (child(dir, a + " (" + i + ")" + b) != null) i++;
        return a + " (" + i + ")" + b;
    }
    public static int size(CompoundTag n) {
        int s = 64 + n.getString("text").length();
        if (n.getBoolean("dir")) for (int i = 0; i < kids(n).size(); i++) s += size(kids(n).getCompound(i));
        return s;
    }
    public static int used(CompoundTag d) {
        int s = size(d.getCompound("root")) - 64;
        ListTag t = d.getList("trash", 10);
        for (int i = 0; i < t.size(); i++) s += size(t.getCompound(i).getCompound("node"));
        return s;
    }
    public static int capacity(CompoundTag d) {
        String t = d.getString("type");
        return t.equals("pc") ? 65536 : t.equals("laptop") ? 32768 : t.equals("phone") ? 16384 : 8192;
    }
}
