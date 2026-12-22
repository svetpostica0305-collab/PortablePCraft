package it.portablepcraft;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableText;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.registry.RegistryKey;
import net.minecraft.world.World;
import java.util.*;

public class Net {
    public static final Identifier ACT = Pcraft.id("act"), STATE = Pcraft.id("state"), MSG = Pcraft.id("msg");

    static class Session { int local, remote; BlockPos pos; RegistryKey<World> world; }
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(ACT, (server, player, handler, buf, sender) -> {
            String op = buf.readString(32);
            int disk = buf.readInt();
            String path = buf.readString(600), a = buf.readString(8192), b = buf.readString(600);
            server.execute(() -> handle(player, op, disk, path, a, b));
        });
    }

    public static void open(ServerPlayerEntity p, int disk, BlockPos pos) {
        Session s = new Session();
        s.local = disk;
        s.pos = pos;
        s.world = p.world.getRegistryKey();
        SESSIONS.put(p.getUuid(), s);
        send(p, s, true);
    }

    private static List<ItemStack> inventory(ServerPlayerEntity p) {
        List<ItemStack> l = new ArrayList<>();
        for (int i = 0; i < p.inventory.size(); i++) l.add(p.inventory.getStack(i));
        return l;
    }
    private static boolean holdsLocal(ServerPlayerEntity p, Session s) {
        if (s.pos != null) {
            if (!p.world.getRegistryKey().equals(s.world) || p.squaredDistanceTo(s.pos.getX(), s.pos.getY(), s.pos.getZ()) > 64) return false;
            net.minecraft.block.entity.BlockEntity be = p.world.getBlockEntity(s.pos);
            return be instanceof Pcraft.DeviceEntity && ((Pcraft.DeviceEntity) be).disk == s.local;
        }
        for (ItemStack i : inventory(p)) if (i.hasTag() && i.getTag().getInt("disk") == s.local) return true;
        return false;
    }
    /** Dischi che il giocatore puo' toccare adesso: locale, chiavette, remoto. */
    private static List<Integer> allowed(ServerPlayerEntity p, Session s) {
        List<Integer> l = new ArrayList<>();
        l.add(s.local);
        for (ItemStack i : inventory(p)) if (i.getItem() == Pcraft.USB) l.add(Pcraft.diskOf(p, i, "usb"));
        CompoundTag r = Fs.get(p.getServer()).disk(s.remote);
        if (r != null && r.getBoolean("remote")) l.add(s.remote); else s.remote = 0;
        return l;
    }

    private static void send(ServerPlayerEntity p, Session s, boolean open) {
        Fs fs = Fs.get(p.getServer());
        ListTag list = new ListTag();
        for (int id : allowed(p, s)) {
            CompoundTag d = fs.disk(id);
            if (d == null) continue;
            CompoundTag c = d.copy();
            c.putInt("used", Fs.used(d));
            c.putInt("cap", Fs.capacity(d));
            c.putBoolean("isRemote", id == s.remote && id != s.local);
            list.add(c);
        }
        CompoundTag t = new CompoundTag();
        t.putInt("local", s.local);
        t.put("disks", list);
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(open);
        buf.writeCompoundTag(t);
        ServerPlayNetworking.send(p, STATE, buf);
    }
    private static void msg(ServerPlayerEntity p, Text text) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeText(text);
        ServerPlayNetworking.send(p, MSG, buf);
    }
    private static void msg(ServerPlayerEntity p, String key, Object... args) {
        msg(p, new TranslatableText("msg.portablepcraft." + key, args));
    }

    // ---- operazioni ----
    static boolean make(CompoundTag d, String dirPath, String name, boolean dir, String text) {
        CompoundTag parent = Fs.find(d, dirPath);
        name = Fs.clean(name);
        if (parent == null || !parent.getBoolean("dir") || name.isEmpty()) return false;
        if (!dir && !name.toLowerCase().endsWith(".txt")) name += ".txt";
        return put(d, dirPath, Fs.node(name, dir, text));
    }
    static boolean put(CompoundTag d, String dirPath, CompoundTag n) {
        CompoundTag parent = Fs.find(d, dirPath);
        if (parent == null || !parent.getBoolean("dir")) return false;
        if (Fs.used(d) + Fs.size(n) > Fs.capacity(d) || Fs.depth(dirPath) + Fs.height(n) > Fs.MAX_DEPTH) return false;
        n.putString("name", Fs.unique(parent, n.getString("name")));
        Fs.kids(parent).add(n);
        return true;
    }
    static boolean format(CompoundTag d) {
        d.put("root", Fs.node("", true, ""));
        d.put("trash", new ListTag());
        return true;
    }
    static boolean letter(CompoundTag d, String l) {
        l = l.toUpperCase().replace(":", "").replace("\\", "");
        if (!l.matches("[C-F]")) return false;
        d.putString("letter", l);
        return true;
    }

    private static void handle(ServerPlayerEntity p, String op, int diskId, String path, String a, String b) {
        Session s = SESSIONS.get(p.getUuid());
        if (s == null) return;
        if (op.equals("close")) { SESSIONS.remove(p.getUuid()); return; }
        if (!holdsLocal(p, s)) { msg(p, "lost"); return; }
        Fs fs = Fs.get(p.getServer());

        if (op.equals("connect")) {
            int target = Fs.idFromIp(a);
            CompoundTag r = fs.disk(target);
            if (r == null || target == s.local || r.getString("type").equals("usb")) msg(p, "notfound");
            else if (!r.getBoolean("remote")) msg(p, "denied");
            else { s.remote = target; msg(p, "connected", r.getString("name")); }
        } else if (op.equals("disconnect")) {
            s.remote = 0;
        } else {
            List<Integer> ok = allowed(p, s);
            CompoundTag d = fs.disk(diskId);
            if (d == null || !ok.contains(diskId)) { msg(p, "denied"); send(p, s, false); return; }
            if (!apply(p, s, ok, fs, d, op, path, a, b)) msg(p, "error");
            fs.markDirty();
        }
        // sincronizzazione in tempo reale con tutti quelli che vedono questi dischi
        for (ServerPlayerEntity other : p.getServer().getPlayerManager().getPlayerList()) {
            Session o = SESSIONS.get(other.getUuid());
            if (o != null && (other == p || o.local == diskId || o.remote == diskId || o.local == s.local)) send(other, o, false);
        }
    }

    private static boolean apply(ServerPlayerEntity p, Session s, List<Integer> ok, Fs fs, CompoundTag d,
                                 String op, String path, String a, String b) {
        CompoundTag n = Fs.find(d, path);
        CompoundTag parent = Fs.find(d, Fs.parent(path));
        boolean real = n != null && !path.isEmpty();
        boolean free = real && !n.getBoolean("prot");
        boolean isLocal = d.getInt("id") == s.local;
        switch (op) {
            case "mkdir": return make(d, path, a, true, "");
            case "touch": return make(d, path, a, false, "");
            case "save": { // path = cartella, b = nome, a = testo
                CompoundTag dir = Fs.find(d, path);
                String name = Fs.clean(b);
                if (dir == null || !dir.getBoolean("dir") || name.isEmpty() || a.length() > Fs.MAX_TEXT) return false;
                if (!name.toLowerCase().endsWith(".txt")) name += ".txt";
                CompoundTag old = Fs.child(dir, name);
                if (old == null) { if (!make(d, path, name, false, a)) return false; }
                else {
                    if (old.getBoolean("dir") || Fs.used(d) - old.getString("text").length() + a.length() > Fs.capacity(d)) return false;
                    old.putString("text", a);
                }
                msg(p, "saved");
                return true;
            }
            case "rename": {
                String name = Fs.clean(a);
                if (!free || name.isEmpty()) return false;
                if (!n.getBoolean("dir") && !name.toLowerCase().endsWith(".txt")) name += ".txt";
                CompoundTag clash = Fs.child(parent, name);
                if (clash != null && clash != n) return false;
                n.putString("name", name);
                return true;
            }
            case "delete": {
                if (!free) return false;
                CompoundTag e = new CompoundTag();
                e.putString("from", Fs.parent(path));
                e.put("node", n.copy());
                d.getList("trash", 10).add(e);
                if (!d.contains("trash")) d.put("trash", new ListTag());
                Fs.remove(parent, n);
                return true;
            }
            case "restore": {
                ListTag t = d.getList("trash", 10);
                int i = number(a);
                if (i < 0 || i >= t.size()) return false;
                CompoundTag e = t.getCompound(i);
                CompoundTag node = e.getCompound("node");
                String to = Fs.find(d, e.getString("from")) != null ? e.getString("from") : "";
                t.remove(i); // prima si libera lo spazio
                if (put(d, to, node)) return true;
                t.add(e);
                return false;
            }
            case "empty": d.put("trash", new ListTag()); return true;
            case "copy":
            case "move": { // a = id destinazione, b = cartella destinazione
                int to = number(a);
                CompoundTag dst = fs.disk(to);
                if (!real || dst == null || !ok.contains(to)) return false;
                if (op.equals("move") && !free) return false;
                if (dst == d && (b.equals(path) || b.startsWith(path + "/"))) return false;
                if (dst == d && op.equals("move") && b.equals(Fs.parent(path))) return true;
                CompoundTag copy = n.copy();
                copy.remove("prot");
                if (dst == d && op.equals("move")) {
                    Fs.remove(parent, n);
                    if (put(d, b, copy)) return true;
                    Fs.kids(parent).add(n);
                    return false;
                }
                if (!put(dst, b, copy)) return false;
                if (op.equals("move")) Fs.remove(parent, n);
                return true;
            }
            case "export": {
                if (!real) return false;
                ItemStack st = new ItemStack(n.getBoolean("dir") ? Pcraft.FOLDER : Pcraft.TXT);
                CompoundTag copy = n.copy();
                copy.remove("prot");
                st.getOrCreateTag().put("node", copy);
                if (!p.giveItemStack(st)) p.dropItem(st, false);
                return true;
            }
            case "import": {
                for (ItemStack st : inventory(p)) {
                    if ((st.getItem() == Pcraft.FOLDER || st.getItem() == Pcraft.TXT) && st.hasTag() && st.getTag().contains("node")) {
                        if (!put(d, path, st.getTag().getCompound("node").copy())) return false;
                        st.decrement(1);
                        return true;
                    }
                }
                msg(p, "noitem");
                return true;
            }
            case "book": {
                for (ItemStack st : inventory(p)) {
                    if (st.getItem() != Items.WRITTEN_BOOK || !st.hasTag()) continue;
                    ListTag pages = st.getTag().getList("pages", 8);
                    StringBuilder text = new StringBuilder();
                    for (int i = 0; i < pages.size(); i++) {
                        String raw = pages.getString(i);
                        try {
                            Text t = Text.Serializer.fromJson(raw);
                            text.append(t == null ? raw : t.getString());
                        } catch (Exception e) { text.append(raw); }
                        text.append('\n');
                    }
                    if (text.length() > Fs.MAX_TEXT) text.setLength(Fs.MAX_TEXT);
                    String title = st.getTag().getString("title");
                    return make(d, path, title.isEmpty() ? "libro" : title, false, text.toString());
                }
                msg(p, "nobook");
                return true;
            }
            case "format": return d.getString("type").equals("usb") && format(d);
            case "letter": return d.getString("type").equals("usb") && letter(d, a);
            case "devname": if (!isLocal || Fs.clean(a).isEmpty()) return false; d.putString("name", Fs.clean(a)); return true;
            case "toggle": if (!isLocal) return false; d.putBoolean("remote", !d.getBoolean("remote")); return true;
            case "theme": if (!isLocal) return false; d.putInt("theme", (d.getInt("theme") + 1) % 4); return true;
            case "term": terminal(p, s, ok, fs, d, path, a.trim()); return true;
            default: return false;
        }
    }
    private static int number(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return -1; }
    }

    private static void terminal(ServerPlayerEntity p, Session s, List<Integer> ok, Fs fs, CompoundTag d, String dir, String line) {
        String[] w = line.split(" ", 2);
        String cmd = w[0].toLowerCase(), arg = w.length > 1 ? w[1].trim() : "";
        boolean done;
        switch (cmd) {
            case "aiuto": msg(p, "help"); return;
            case "ip": msg(p, "ip", Fs.ip(d.getInt("id")), d.getInt("id")); return;
            case "dir": {
                CompoundTag n = Fs.find(d, dir);
                if (n == null) { msg(p, "error"); return; }
                for (int i = 0; i < Fs.kids(n).size(); i++) {
                    CompoundTag k = Fs.kids(n).getCompound(i);
                    msg(p, new LiteralText((k.getBoolean("dir") ? "<DIR> " : "      ") + k.getString("name")));
                }
                return;
            }
            case "mkdir": done = make(d, dir, arg, true, ""); break;
            case "touch": done = make(d, dir, arg, false, ""); break;
            case "formatta":
            case "lettera": { // formatta D   |   lettera D E
                String[] x = arg.toUpperCase().replace(":", "").split(" ");
                CompoundTag usb = null;
                for (int id : ok) {
                    CompoundTag c = fs.disk(id);
                    if (c != null && c.getString("type").equals("usb") && c.getString("letter").equals(x[0])) { usb = c; break; }
                }
                done = usb != null && (cmd.equals("formatta") ? format(usb) : x.length > 1 && letter(usb, x[1]));
                break;
            }
            default: msg(p, "unknown"); return;
        }
        msg(p, done ? "ok" : "error");
    }
}
