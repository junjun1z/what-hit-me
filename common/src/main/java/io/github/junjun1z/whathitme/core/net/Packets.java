package io.github.junjun1z.whathitme.core.net;

import java.util.ArrayList;
import java.util.List;

import io.github.junjun1z.whathitme.core.data.Entry;
import io.github.junjun1z.whathitme.core.data.Snapshot;

/**
 * The network protocol, independent of the loader. Each packet has a type id (also the 1.12.2 SimpleNetworkWrapper
 * discriminator, so the 1.0.x wire format is unchanged) and a body. Loaders move the bytes: one channel with
 * {@link #encode} / {@link #decode} (type byte + body), or one message per type with {@link #body} / {@link #read}.
 * Packets are only sent on death, totem / heavy hit and commands, never per hit.
 */
public final class Packets {

    /** 1 = What Hit Me? 1.0 / 1.1, 2 = 1.2 (extra record fields, armor break lines, equipment, pack data), 3 = 1.3 (templates, death messages), 4 = 2.0 (rules only on the server, pack settings and locks) */
    public static final int PROTOCOL = 4;
    /** Channel name for loaders with namespaced channels ("whathitme:main") */
    public static final String CHANNEL_PATH = "main";
    /**
     * Version the loader channels announce (Forge / NeoForge handshakes). Stays 3 (the 1.3 value) so clients and servers of 1.3
     * still connect; the real protocol is the one in Hello / ServerInfo, and every version is accepted.
     */
    public static final int CHANNEL_VERSION = 3;

    public static final int HELLO = 0;
    public static final int REQUEST = 1;
    public static final int SERVER_INFO = 2;
    public static final int RECAP = 3;
    public static final int ENTRIES = 4;
    public static final int MESSAGE = 5;

    private Packets() {}

    /** A packet of the protocol */
    public interface Packet {
        int type();

        void write(WireOut out);
    }

    public static byte[] body(Packet p) {
        WireOut o = new WireOut();
        p.write(o);
        return o.toByteArray();
    }

    /** Type byte + body */
    public static byte[] encode(Packet p) {
        WireOut o = new WireOut();
        o.writeByte(p.type());
        p.write(o);
        return o.toByteArray();
    }

    public static Packet decode(byte[] data) {
        WireIn in = new WireIn(data);
        int type = in.readUnsignedByte();
        return read(type, in);
    }

    public static Packet read(int type, byte[] body) {
        return read(type, new WireIn(body));
    }

    public static Packet read(int type, WireIn in) {
        switch (type) {
            case HELLO:
                return Hello.read(in);
            case REQUEST:
                return Request.read(in);
            case SERVER_INFO:
                return ServerInfo.readAny(in);
            case RECAP:
                return Recap.read(in);
            case ENTRIES:
                return Entries.read(in);
            case MESSAGE:
                return Message.read(in);
            default:
                throw new IllegalStateException("Unknown What Hit Me? packet " + type);
        }
    }

    /** Is this a packet the client sends (the server receives it)? */
    public static boolean serverbound(int type) {
        return type == HELLO || type == REQUEST;
    }

    // ================================================================== payload limits

    /** Server packets (type byte + body) larger than this go to protocol 3 clients as {@link InfoPart}s */
    public static final int SPLIT_AT = InfoPart.BYTES;
    /** Room kept for the loader's framing (channel name, discriminator, lengths) */
    private static final int FRAMING = 64;

    /**
     * {@code p} shortened to what a client of this protocol accepts: protocol 3 up to {@link InfoPart#MAX_TOTAL} (sent in
     * parts), older clients one packet of {@link ServerInfo#oldMaxBytes}. Server payload limits: 1 MiB on 1.13+ / Fabric /
     * NeoForge, 2097050 bytes on Forge 1.7.10 (a bigger one disconnects the player).
     * Recaps lose their oldest records (never the killing blow), entry lists their last entries, messages the end of
     * long texts. Returns {@code p} itself when it fits, null when nothing useful fits.
     */
    public static Packet fitFor(Packet p, int protocol) {
        if (p instanceof InfoPart || p instanceof ServerInfo) return p;
        int max = (protocol >= 3 ? InfoPart.MAX_TOTAL : ServerInfo.oldMaxBytes) - FRAMING;
        if (encode(p).length <= max) return p;
        if (p instanceof Recap) return fitRecap((Recap) p, max);
        if (p instanceof Entries) return fitEntries((Entries) p, max);
        if (p instanceof Message) return fitMessage((Message) p, max);
        return null;
    }

    /** The packets that carry {@code p} (already fitted) to a client of this protocol */
    public static List<Packet> wire(Packet p, int protocol) {
        List<Packet> one = new ArrayList<>(1);
        one.add(p);
        if (protocol < 3 || p instanceof InfoPart || p instanceof ServerInfo) return one;
        byte[] b = encode(p);
        return b.length <= SPLIT_AT ? one : InfoPart.cut(b, true);
    }

    /** Records of a recap / entries of a list (what {@link #fitFor} may leave out) */
    public static int items(Packet p) {
        if (p instanceof Recap) return ((Recap) p).snapshot == null ? 0 : ((Recap) p).snapshot.records.size();
        if (p instanceof Entries) return ((Entries) p).entries.size();
        return 0;
    }

    private static Recap recapWithout(Recap r, int drop) {
        Snapshot s = r.snapshot;
        List<io.github.junjun1z.whathitme.core.data.DamageRecord> list = new ArrayList<>(s.records.size());
        int key = -1;
        int skipped = 0;
        for (int i = 0; i < s.records.size(); i++) {
            if (i != s.keyIndex && skipped < drop) {
                skipped++;
                continue;
            }
            if (i == s.keyIndex) key = list.size();
            list.add(s.records.get(i));
        }
        return new Recap(r.kind, r.who, r.index, r.count, new Snapshot(s.kind, s.time, list, key, s.deathMessage, s.gear), r.protocol);
    }

    private static Recap fitRecap(Recap r, int max) {
        if (r.snapshot == null) return null;
        Snapshot s = r.snapshot;
        int lo = 1;
        int hi = s.records.size() - (s.keyIndex >= 0 && s.keyIndex < s.records.size() ? 1 : 0);
        if (encode(recapWithout(r, hi)).length > max) return null;
        // smallest number of oldest records to drop
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (encode(recapWithout(r, mid)).length <= max) hi = mid;
            else lo = mid + 1;
        }
        return recapWithout(r, hi);
    }

    private static Entries fitEntries(Entries e, int max) {
        int lo = 0;
        int hi = e.entries.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (encode(new Entries(e.kind, e.query, e.total, e.entries.subList(0, mid))).length <= max) lo = mid;
            else hi = mid - 1;
        }
        Entries out = new Entries(e.kind, e.query, e.total, new ArrayList<>(e.entries.subList(0, Math.max(0, lo))));
        return encode(out).length <= max ? out : null;
    }

    private static Message fitMessage(Message m, int max) {
        // UTF-8 takes at most 3 bytes per char (a surrogate pair: 4 bytes for 2 chars)
        int each = (max - 16 - m.key.length() * 3) / Math.max(1, m.args.length) / 3 - 8;
        if (each < 1) return null;
        String[] a = new String[m.args.length];
        for (int i = 0; i < a.length; i++) {
            String x = m.args[i] == null ? "" : m.args[i];
            if (x.length() > each) {
                int end = Character.isHighSurrogate(x.charAt(each - 1)) ? each - 1 : each;
                x = x.substring(0, end) + "...";
            }
            a[i] = x;
        }
        return new Message(m.error, m.key, a);
    }

    // ================================================================== client -> server

    /** Once per connection: "this client has What Hit Me?" */
    public static final class Hello implements Packet {
        public final int protocol;

        public Hello() {
            this(PROTOCOL);
        }

        public Hello(int protocol) {
            this.protocol = protocol;
        }

        @Override
        public int type() {
            return HELLO;
        }

        @Override
        public void write(WireOut o) {
            o.writeInt(protocol);
        }

        static Hello read(WireIn in) {
            return new Hello(in.readInt());
        }
    }

    /** Data for a /whm command */
    public static final class Request implements Packet {
        public static final int HISTORY = 0;
        public static final int LAST = 1;
        public static final int SNAPSHOT = 2;
        public static final int INSPECT = 3;
        public static final int EFFECTS = 4;
        public static final int SEARCH = 5;
        /** 6 was /whm dump (removed in 2.0; the number stays unused) */
        public static final int RELOAD = 7;
        /** Run the server /whm with these arguments ("/whm server ..." on 1.13+; 1.12 sends a chat command instead) */
        public static final int COMMAND = 8;
        /** 1.3: a pack editor message chunk ({@code PackProto}); not cut to 256 characters */
        public static final int PACK = 9;
        /** 2.0: the client's personal ignore keys, one per line, so server-side counts (/whm stats) leave them out too */
        public static final int IGNORE = 10;
        /** Longest IGNORE argument sent */
        public static final int MAX_IGNORE = 8000;
        /** Most IGNORE keys the server keeps */
        public static final int MAX_IGNORE_KEYS = 500;

        /** The IGNORE argument as sent: cut to MAX_IGNORE, ending at a whole key ("*@mod:boss" cut to "*" would ignore everything) */
        public static String ignoreArg(String arg) {
            String a = arg == null ? "" : arg;
            if (a.length() <= MAX_IGNORE) return a;
            String cut = a.substring(0, MAX_IGNORE);
            // the key at the cut ends exactly there when the next character is a line break
            if (a.charAt(MAX_IGNORE) == 10) return cut;
            return cut.substring(0, Math.max(0, cut.lastIndexOf(10)));
        }

        /** How many keys of a list the server uses (after the cut and its key limit) */
        public static int ignoreKept(List<String> keys) {
            String sent = ignoreArg(String.join("\n", keys));
            int n = 0;
            for (String k : sent.split("\n")) if (!k.trim().isEmpty()) n++;
            return Math.min(n, MAX_IGNORE_KEYS);
        }

        public final int kind;
        public final String arg;

        public Request(int kind, String arg) {
            this.kind = kind;
            this.arg = arg == null ? "" : arg;
        }

        @Override
        public int type() {
            return REQUEST;
        }

        @Override
        public void write(WireOut o) {
            o.writeByte(kind);
            String a;
            if (kind == IGNORE) a = ignoreArg(arg);
            else if (kind == PACK || arg.length() <= 256) a = arg;
            else a = arg.substring(0, 256);
            o.writeString(a);
        }

        static Request read(WireIn in) {
            return new Request(in.readByte(), in.readString());
        }
    }

    // ================================================================== server -> client

    /** The server has the mod, plus its common display limits and filters */
    public static final class ServerInfo implements Packet {
        public int mask;
        public int summarySeconds;
        /** Protocol of the server (1 when it sent no extension) */
        public int protocol = 1;
        /** Pack templates: "output\nline\nline..." */
        public List<String> templates = new ArrayList<>();
        /** Script variables for the template editor: "name\ndescription" */
        public List<String> scriptVars = new ArrayList<>();
        /** Pack settings, locks and switched-off variables as JSON (PackSettings.toJson) */
        public String settings = "";

        @Override
        public int type() {
            return SERVER_INFO;
        }

        /**
         * Largest single packet body for clients before 1.3 (kept for the fitting of other packets): below the 1 MiB custom
         * payload limit (Forge 1.7.10: 2097050 bytes).
         */
        public static int oldMaxBytes = 1000000;

        /** Single packet form: only the header (2.0 sends the info in parts, see {@link #full()}) */
        @Override
        public void write(WireOut o) {
            o.writeInt(mask);
            o.writeInt(summarySeconds);
            for (int i = 0; i < 3; i++) o.writeShort(0);
            o.writeInt(PROTOCOL);
        }

        /** Body of the parts: header (mask, summary seconds, protocol) like 1.3, then the 2.0 data */
        public byte[] full() {
            WireOut o = new WireOut();
            o.writeInt(mask);
            o.writeInt(summarySeconds);
            o.writeInt(PROTOCOL);
            for (List<String> l : java.util.Arrays.asList(templates, scriptVars)) {
                o.writeInt(l.size());
                for (String x : l) o.writeString(x);
            }
            o.writeString(settings);
            return o.toByteArray();
        }

        /** Parts from a server; an older server (protocol &lt; {@link #PROTOCOL}) gives only the header */
        public static ServerInfo readFull(byte[] b) {
            WireIn in = new WireIn(b);
            ServerInfo i = new ServerInfo();
            i.mask = in.readInt();
            i.summarySeconds = in.readInt();
            i.protocol = in.readInt();
            if (i.protocol < PROTOCOL) return i;
            for (List<String> l : java.util.Arrays.asList(i.templates, i.scriptVars)) {
                int n = in.readInt();
                // every entry takes at least one byte
                if (n < 0 || n > in.remaining()) throw new IllegalStateException("bad list size");
                for (int k = 0; k < n; k++) l.add(in.readString());
            }
            i.settings = in.readString();
            return i;
        }

        static Packet readAny(WireIn in) {
            int mask = in.readInt();
            if (mask == InfoPart.MARK || mask == InfoPart.WHOLE) return InfoPart.readRest(in, mask == InfoPart.WHOLE);
            return read(in, mask);
        }

        /** The single packet of a server before 1.3: header only, its lists are skipped (such a server counts as without the mod) */
        static ServerInfo read(WireIn in, int mask) {
            ServerInfo i = new ServerInfo();
            i.mask = mask;
            i.summarySeconds = in.readInt();
            for (int k = 0; k < 3 && in.remaining() >= 2; k++) {
                int n = in.readShort();
                for (int j = 0; j < n; j++) in.readString();
            }
            if (in.remaining() >= 4) i.protocol = in.readInt();
            return i;
        }
    }

    /**
     * Protocol 3: one part of a {@link ServerInfo} or of any other server packet (same packet type; the first int is
     * {@link #MARK} or {@link #WHOLE}, never a real mask). The client uses the data once all parts of one sequence number
     * have arrived ({@link InfoAssembler}).
     */
    public static final class InfoPart implements Packet {
        static final int MARK = 0x8057484D;
        /** A part of a whole packet (type byte + body), see {@link Packets#forPeer} */
        static final int WHOLE = 0x8057484E;
        /** Body bytes per part: far below every payload limit */
        public static final int BYTES = 24000;
        /** Largest assembled info or packet */
        public static final int MAX_TOTAL = 32 * 1024 * 1024;

        private static int lastSeq;

        static synchronized int nextSeq() {
            lastSeq = (lastSeq + 1) & 0x3FFFFFFF;
            return lastSeq;
        }

        public final int seq;
        public final int index;
        public final int count;
        public final byte[] data;
        /** Part of a whole packet, not of a server info */
        public final boolean whole;

        public InfoPart(int seq, int index, int count, byte[] data) {
            this(seq, index, count, data, false);
        }

        public InfoPart(int seq, int index, int count, byte[] data, boolean whole) {
            this.seq = seq;
            this.index = index;
            this.count = count;
            this.data = data;
            this.whole = whole;
        }

        @Override
        public int type() {
            return SERVER_INFO;
        }

        @Override
        public void write(WireOut o) {
            o.writeInt(whole ? WHOLE : MARK);
            o.writeInt(seq);
            o.writeInt(index);
            o.writeInt(count);
            o.writeVarInt(data.length);
            o.writeBytes(data);
        }

        static InfoPart readRest(WireIn in, boolean whole) {
            int seq = in.readInt();
            int index = in.readInt();
            int count = in.readInt();
            int n = in.readVarInt();
            if (n < 0 || n > BYTES || n > in.remaining()) throw new IllegalStateException("bad info part");
            byte[] b = new byte[n];
            for (int k = 0; k < n; k++) b[k] = (byte) in.readByte();
            return new InfoPart(seq, index, count, b, whole);
        }

        /** Cuts bytes into parts of one new sequence */
        public static List<Packet> cut(byte[] b, boolean whole) {
            int n = Math.max(1, (b.length + BYTES - 1) / BYTES);
            int seq = nextSeq();
            List<Packet> out = new ArrayList<>(n);
            for (int k = 0; k < n; k++) {
                int from = k * BYTES;
                out.add(new InfoPart(seq, k, n, java.util.Arrays.copyOfRange(b, from, Math.min(b.length, from + BYTES)), whole));
            }
            return out;
        }
    }

    /**
     * Collects {@link InfoPart}s (client thread); only a complete set of the newest sequence is returned. Use one
     * assembler for info parts and another for whole packet parts.
     */
    public static final class InfoAssembler {
        private int seq = -1;
        private byte[][] parts;
        private int have;
        private int size;

        public void reset() {
            seq = -1;
            parts = null;
        }

        /** @return the info when its last part arrived, else null; parts of an older sequence are dropped */
        public ServerInfo add(InfoPart p) {
            byte[] all = collect(p);
            return all == null ? null : ServerInfo.readFull(all);
        }

        /** @return the packet when its last part arrived, else null */
        public Packet addPacket(InfoPart p) {
            byte[] all = collect(p);
            if (all == null) return null;
            Packet out = decode(all);
            if (out instanceof InfoPart) throw new IllegalStateException("nested part");
            return out;
        }

        private byte[] collect(InfoPart p) {
            if (p.count < 1 || p.count > InfoPart.MAX_TOTAL / InfoPart.BYTES + 1 || p.index < 0 || p.index >= p.count) throw new IllegalStateException("bad info part");
            if (seq >= 0 && p.seq < seq) return null;
            if (p.seq != seq) {
                seq = p.seq;
                parts = new byte[p.count][];
                have = 0;
                size = 0;
            }
            if (parts == null) return null; // this sequence is done or was refused
            if (parts.length != p.count) {
                parts = null;
                throw new IllegalStateException("bad info part count");
            }
            if (parts[p.index] == null) {
                parts[p.index] = p.data;
                have++;
                size += p.data.length;
                if (size > InfoPart.MAX_TOTAL) {
                    parts = null;
                    throw new IllegalStateException("server info too large");
                }
            }
            if (have < parts.length) return null;
            byte[] all = new byte[size];
            int at = 0;
            for (byte[] b : parts) {
                System.arraycopy(b, 0, all, at, b.length);
                at += b.length;
            }
            parts = null;
            return all;
        }
    }

    /** A history / death recap / snapshot (sent only on death, totem, heavy hit or a command) */
    public static final class Recap implements Packet {
        public static final int HISTORY = 0;
        public static final int LAST = 1;
        public static final int DEATH = 2;
        public static final int ALERT = 3;
        public static final int SNAPSHOT = 4;
        public static final int INSPECT_DEATH = 5;
        public static final int INSPECT_HISTORY = 6;
        /** Protocol 3: a custom death message of player "who" (snapshot: the killing blow, deathMessage = the vanilla message) */
        public static final int DEATH_MESSAGE = 7;


        public final int kind;
        public final String who;
        /** Snapshot number (1 = newest) */
        public final int index;
        /** Number of saved snapshots */
        public final int count;
        /** null = nothing */
        public final Snapshot snapshot;
        /** Protocol of the receiver: 2+ gets the full snapshot */
        public final int protocol;

        public Recap(int kind, String who, int index, int count, Snapshot snapshot) {
            this(kind, who, index, count, snapshot, 1);
        }

        public Recap(int kind, String who, int index, int count, Snapshot snapshot, int protocol) {
            this.protocol = protocol;
            this.kind = kind;
            this.who = who == null ? "" : who;
            this.index = index;
            this.count = count;
            this.snapshot = snapshot;
        }

        @Override
        public int type() {
            return RECAP;
        }

        @Override
        public void write(WireOut o) {
            long now = System.currentTimeMillis();
            boolean v2 = protocol >= 2;
            boolean v3 = protocol >= 3;
            o.writeByte(v3 ? kind | V2 | V3 : v2 ? kind | V2 : kind);
            o.writeString(who);
            o.writeInt(index);
            o.writeInt(count);
            o.writeBoolean(snapshot != null);
            if (snapshot != null) {
                if (v2) snapshot.write2(o, now, v3);
                else snapshot.write(o, now);
            }
        }

        /** Marks the protocol 2 body in the kind byte (old clients never receive it) */
        private static final int V2 = 0x40;
        /** Protocol 3 body: rule results of the records */
        private static final int V3 = 0x20;

        static Recap read(WireIn in) {
            long now = System.currentTimeMillis();
            int raw = in.readByte();
            boolean v2 = (raw & V2) != 0;
            boolean v3 = (raw & V3) != 0;
            int kind = raw & ~(V2 | V3);
            String who = in.readString();
            int index = in.readInt();
            int count = in.readInt();
            Snapshot s = in.readBoolean() ? (v2 ? Snapshot.read2(in, now, v3) : Snapshot.read(in, now)) : null;
            return new Recap(kind, who, index, count, s, v3 ? 3 : v2 ? 2 : 1);
        }
    }

    /** Search results or active effects (kind 2 was the /whm dump catalog, unused since 2.0) */
    public static final class Entries implements Packet {
        public static final int SEARCH = 0;
        public static final int EFFECTS = 1;

        public final int kind;
        public final String query;
        public final int total;
        public final List<Entry> entries;

        public Entries(int kind, String query, int total, List<Entry> entries) {
            this.kind = kind;
            this.query = query == null ? "" : query;
            this.total = total;
            this.entries = entries;
        }

        @Override
        public int type() {
            return ENTRIES;
        }

        @Override
        public void write(WireOut o) {
            o.writeByte(kind);
            o.writeString(query);
            o.writeInt(total);
            o.writeInt(entries.size());
            for (Entry e : entries) e.write(o);
        }

        static Entries read(WireIn in) {
            int kind = in.readByte();
            String q = in.readString();
            int total = in.readInt();
            int n = in.readInt();
            if (n < 0 || n > 100000) throw new IllegalStateException("bad entry count");
            List<Entry> l = new ArrayList<>(n);
            for (int i = 0; i < n; i++) l.add(Entry.read(in));
            return new Entries(kind, q, total, l);
        }
    }

    /** A short translated reply (errors, confirmations) */
    public static final class Message implements Packet {
        /** Key of a message that runs a client-only /whm subcommand (args = the command) on a client with the mod */
        public static final String CLIENT_RUN = "whathitme.client.run";
        public final boolean error;
        public final String key;
        public final String[] args;

        public Message(boolean error, String key, String... args) {
            this.error = error;
            this.key = key;
            this.args = args;
        }

        @Override
        public int type() {
            return MESSAGE;
        }

        @Override
        public void write(WireOut o) {
            o.writeBoolean(error);
            o.writeString(key);
            o.writeByte(args.length);
            for (String a : args) o.writeString(a);
        }

        static Message read(WireIn in) {
            boolean err = in.readBoolean();
            String key = in.readString();
            int n = in.readByte();
            String[] a = new String[Math.max(0, n)];
            for (int i = 0; i < a.length; i++) a[i] = in.readString();
            return new Message(err, key, a);
        }
    }
}
