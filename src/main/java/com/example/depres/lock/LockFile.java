package com.example.depres.lock;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import com.example.depres.model.Coordinate;
import com.example.depres.util.ByteOrder;
import com.example.depres.util.Digests;

/**
 * An immutable parsed or freshly built {@code # depres-lock v1} lock file.
 *
 * <p>Format (all lines end with {@code \n} in the canonical rendering):
 * <pre>
 * # depres-lock v1
 * group:name:version sha256=&lt;lowercase hex&gt;
 * ... (one row per resolved coordinate, sorted by coordinate UTF-8 byte order)
 * # digest &lt;sha256 of the header+rows prefix, every line including its newline&gt;
 * </pre>
 * The digest line itself is not part of the digested prefix.
 */
public final class LockFile {

    public static final int CURRENT_VERSION = 1;
    public static final String HEADER_PREFIX = "# depres-lock v";
    public static final String DIGEST_PREFIX = "# digest ";

    private final int version;
    private final List<LockEntry> entries;
    private final Map<Coordinate, LockEntry> byCoordinate;
    private final String digest;

    private LockFile(int version, List<LockEntry> entries, String digest) {
        this.version = version;
        List<LockEntry> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparing(LockEntry::coordinate,
                (a, b) -> ByteOrder.compareUtf8Bytes(a.key(), b.key())));
        this.entries = List.copyOf(sorted);
        Map<Coordinate, LockEntry> map = new LinkedHashMap<>();
        for (LockEntry entry : this.entries) {
            map.put(entry.coordinate(), entry);
        }
        this.byCoordinate = Map.copyOf(map);
        this.digest = digest;
    }

    /**
     * Builds a canonical v1 lock from entries: rows are sorted by coordinate byte order
     * and the trailing digest is computed over the header plus rows (each with newline).
     */
    public static LockFile create(List<LockEntry> entries) {
        Objects.requireNonNull(entries, "entries");
        LockFile preliminary = new LockFile(CURRENT_VERSION, entries, null);
        String body = preliminary.digestedBody();
        String digest = Digests.sha256Hex(body.getBytes(StandardCharsets.UTF_8));
        return new LockFile(CURRENT_VERSION, entries, digest);
    }

    /** Creates a lock from the resolved result nodes (selected version + descriptor bytes). */
    public static LockFile fromResult(com.example.depres.resolve.ResolveResult result) {
        List<LockEntry> entries = new ArrayList<>();
        for (com.example.depres.resolve.ResolvedNode node : result.nodes()) {
            String hash = Digests.sha256Hex(node.descriptor().rawBytes());
            entries.add(new LockEntry(node.coordinate(), node.selectedVersion().raw(), hash));
        }
        return create(entries);
    }

    /** Reconstructs a lock after verified parsing (digest was checked by {@link LockIO}). */
    static LockFile parsed(int version, List<LockEntry> entries, String recordedDigest) {
        return new LockFile(version, entries, recordedDigest.toLowerCase(Locale.ROOT));
    }

    public int version() {
        return version;
    }

    /** Entries sorted by coordinate byte order. */
    public List<LockEntry> entries() {
        return entries;
    }

    public LockEntry entry(Coordinate coordinate) {
        return byCoordinate.get(coordinate);
    }

    public boolean contains(Coordinate coordinate) {
        return byCoordinate.containsKey(coordinate);
    }

    /** The exact prefix covered by the digest: header line + every row line, each with {@code \n}. */
    public String digestedBody() {
        StringBuilder sb = new StringBuilder();
        sb.append(HEADER_PREFIX).append(version).append('\n');
        for (LockEntry entry : entries) {
            sb.append(entry.line()).append('\n');
        }
        return sb.toString();
    }

    /** The digest recorded in (or computed for) this lock. */
    public String digest() {
        return digest;
    }

    /** The complete canonical file text, including the final digest line and its newline. */
    public String render() {
        return digestedBody() + DIGEST_PREFIX + digest + '\n';
    }

    public byte[] renderBytes() {
        return render().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String toString() {
        return render();
    }
}
