package nx.pingwheel.common.presentation;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import nx.pingwheel.common.network.StrictPacketCodec;
import nx.pingwheel.common.network.InventoryCreationSnapshotCodec;
import nx.pingwheel.common.presentation.inventory.InventoryCreationSnapshot;
import org.jetbrains.annotations.Nullable;
import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * Bounded, independently framed fields. A denied field never enters typed
 * decoding; the opt-in strict preview reader additionally rejects a frame that
 * contains one. Every top-level field value and every addressable record entry is
 * followed by a nullable property annotation; entries inside a sequence carry
 * no annotation because a sequence item has no addressable path.
 *
 * <p>Encoding uses deterministic field-ID and record-key order, never map
 * iteration order. Field, section, metadata, trailing-byte, duplicate and
 * value-type validation all remain part of this single codec.
 */
public final class PresentationCodec {
	private static final nx.pingwheel.common.diagnostics.DiagnosticChannel PREENCODE = nx.pingwheel.common.diagnostics.DiagnosticChannel.interval("presentation-preencode", java.time.Duration.ofSeconds(10));
	public static final int MAX_FIELDS = PresentationLimits.MAX_FIELDS;
	public static final int MAX_ENTRIES = PresentationLimits.MAX_ENTRIES;
	public static final int MAX_DEPTH = PresentationLimits.MAX_DEPTH;
	public static final int MAX_TEXT_BYTES = PresentationLimits.MAX_TEXT_BYTES;
	public static final int MAX_FIELD_BYTES = PresentationLimits.MAX_FIELD_BYTES;
	public static final int MAX_SECTION_BYTES = PresentationLimits.MAX_SECTION_BYTES;
	/** At most one bounded property intent per property reference. */
	public static final int MAX_PROPERTIES = PresentationLimits.MAX_FIELDS;
	public static final int MAX_PING_TYPE_LENGTH = PresentationPropertyPingTypes.MAX_PING_TYPE_LENGTH;
	private static final int MAX_ID_LENGTH = 193;

	private PresentationCodec() {}

	public static void validate(PresentationValue value) { PresentationLimits.validate(value); }

	public static void write(FriendlyByteBuf buf, PresentationSection section) {
		FriendlyByteBuf frame = new FriendlyByteBuf(Unpooled.buffer(256, MAX_SECTION_BYTES));
		try {
			frame.writeUtf(section.adapterId(), MAX_ID_LENGTH);
			frame.writeVarInt(section.schema());
			frame.writeBoolean(section.stale());
			frame.writeVarInt(section.fields().size());
			for (var entry : new TreeMap<>(section.fields()).entrySet()) {
				FriendlyByteBuf field = new FriendlyByteBuf(Unpooled.buffer(64, MAX_FIELD_BYTES));
				try {
					writeAnnotatedValue(field, entry.getValue(), section.adapterId(), entry.getKey(), List.of(),
						section.annotations(), false, true);
					if (field.readableBytes() > MAX_FIELD_BYTES) throw new IllegalArgumentException("field byte limit");
					frame.writeUtf(entry.getKey(), MAX_ID_LENGTH);
					frame.writeVarInt(field.readableBytes());
					frame.writeBytes(field);
				} finally { field.release(); }
			}
			if (frame.readableBytes() > MAX_SECTION_BYTES) throw new IllegalArgumentException("section byte limit");
			buf.writeVarInt(frame.readableBytes());
			buf.writeBytes(frame);
		} finally { frame.release(); }
	}

	/**
	 * Returns a section guaranteed to encode within the existing field and section byte
	 * bounds: the section itself when {@link #write} accepts it, otherwise an empty stale
	 * section for the same adapter and schema. Semantic validation bounds text, entries
	 * and depth but not the encoded field size, so a bounded publication path must
	 * degrade instead of letting the codec exception escape.
	 */
	public static PresentationSection bounded(PresentationSection section) {
		return bounded(section, Diagnostics.server());
	}

	/** The caller selects the encoding consumer explicitly when sharing this codec. */
	public static PresentationSection bounded(PresentationSection section, nx.pingwheel.common.diagnostics.DiagnosticLogger consumer) {
		FriendlyByteBuf probe = new FriendlyByteBuf(Unpooled.buffer(256, MAX_SECTION_BYTES + 5));
		try {
			write(probe, section);
			return section;
		} catch (RuntimeException notEncodable) {
			consumer.atNormal().rateLimited(PREENCODE).report(Level.WARN, "presentation/preencode", "empty-stale-fallback",
				"The presentation section could not be encoded within its bounds, so an empty stale section was returned by the bounded codec for the same adapter.",
				() -> "adapter=" + section.adapterId() + " schema=" + section.schema() + " fields=" + section.fields().keySet() + " stale=" + section.stale(),
				notEncodable);
			return new PresentationSection(section.adapterId(), section.schema(), Map.of(), true);
		} finally { probe.release(); }
	}

	public static PresentationSection read(FriendlyByteBuf buf, Predicate<String> receive) {
		return read(buf, receive, false);
	}

	/**
	 * Opt-in canonical metadata and whole-frame acceptance for preview frames: a
	 * field outside {@code receive} is skipped by its framed byte length without
	 * typed decoding, then rejects the whole frame. Legacy SECTION and intent
	 * readers stay unchanged.
	 */
	public static PresentationSection readStrict(FriendlyByteBuf buf, Predicate<String> receive) {
		return read(buf, receive, true);
	}

	private static PresentationSection read(FriendlyByteBuf buf, Predicate<String> receive, boolean strict) {
		int size = readInt(buf, strict);
		if (size < 0 || size > MAX_SECTION_BYTES || size > buf.readableBytes()) throw new IllegalArgumentException("section frame");
		FriendlyByteBuf frame = new FriendlyByteBuf(buf.readSlice(size));
		String adapter = readUtf(frame, MAX_ID_LENGTH, strict);
		int schema = readInt(frame, strict);
		if (strict && (schema < 1 || schema > 255)) throw new IllegalArgumentException("section schema");
		boolean stale = readBoolean(frame, strict);
		int count = readInt(frame, strict);
		if (count < 0 || count > MAX_FIELDS) throw new IllegalArgumentException("field count");
		Map<String, PresentationValue> fields = new LinkedHashMap<>();
		Map<PresentationPropertyRef, String> annotations = new LinkedHashMap<>();
		java.util.Set<String> seen = new java.util.HashSet<>();
		boolean unaccepted = false;
		for (int i = 0; i < count; i++) {
			String id = readUtf(frame, MAX_ID_LENGTH, strict);
			PresentationIds.validate(id);
			if (!seen.add(id)) throw new IllegalArgumentException("duplicate field");
			int bytes = readInt(frame, strict);
			if (bytes < 0 || bytes > MAX_FIELD_BYTES || bytes > frame.readableBytes())
				throw new IllegalArgumentException("field frame");
			if (!receive.test(id)) {
				// Skip before typed decoding: an unaccepted payload is never parsed,
				// even though the strict preview reader rejects the whole frame.
				frame.skipBytes(bytes);
				unaccepted = true;
				continue;
			}
			FriendlyByteBuf field = new FriendlyByteBuf(frame.readSlice(bytes));
			PresentationValue value = readAnnotatedValue(field, 0, adapter, id, List.of(), annotations, false, true, strict);
			if (field.isReadable()) throw new IllegalArgumentException("field trailing bytes");
			fields.put(id, value);
		}
		if (strict && unaccepted) throw new IllegalArgumentException("unaccepted preview field");
		if (frame.isReadable()) throw new IllegalArgumentException("section trailing bytes");
		return new PresentationSection(adapter, schema, fields, stale, annotations);
	}

	/** Bounded value encoding without property annotations, shared with intents. */
	public static void writeValue(FriendlyByteBuf buf, PresentationValue value) {
		writeAnnotatedValue(buf, value, null, null, List.of(), null, true, true);
	}

	/** Bounded value decoding without property annotations, shared with intents. */
	public static PresentationValue readValue(FriendlyByteBuf buf) {
		return readAnnotatedValue(buf, 0, null, null, List.of(), null, true, true, false);
	}

	public static void writePropertyRef(FriendlyByteBuf buf, PresentationPropertyRef ref) {
		buf.writeUtf(ref.adapterId(), MAX_ID_LENGTH);
		buf.writeUtf(ref.fieldId(), MAX_ID_LENGTH);
		buf.writeVarInt(ref.recordPath().size());
		for (String key : ref.recordPath()) buf.writeUtf(key, PresentationPropertyRef.MAX_KEY_BYTES);
	}

	public static PresentationPropertyRef readPropertyRef(FriendlyByteBuf buf) {
		return readPropertyRef(buf, false);
	}

	/** Canonical metadata with malformed UTF-8 rejected, shared by child policy frames. */
	public static PresentationPropertyRef readPropertyRefStrict(FriendlyByteBuf buf) {
		return readPropertyRef(buf, true);
	}

	/**
	 * Receipt metadata: one kind tag followed by explicit property references, and
	 * exactly one bounded creation snapshot for INVENTORY. The reader is strict
	 * and canonical: an unknown kind, an over-capacity or malformed list, a duplicate or out-of-order ref, a
	 * non-canonical number, and an invalid id or path all reject the frame.
	 */
	public static void writeReceiptContent(FriendlyByteBuf buf, PresentationReceiptContent content) {
		buf.writeVarInt(content.kind().ordinal());
		buf.writeVarInt(content.selectedRefs().size());
		for (PresentationPropertyRef ref : content.selectedRefs()) writePropertyRef(buf, ref);
		if (content.inventorySnapshot() != null) InventoryCreationSnapshotCodec.write(buf, content.inventorySnapshot());
	}

	public static PresentationReceiptContent readReceiptContent(FriendlyByteBuf buf) {
		PresentationReceiptContent.Kind[] kinds = PresentationReceiptContent.Kind.values();
		int kindTag = StrictPacketCodec.readVarInt(buf);
		if (kindTag < 0 || kindTag >= kinds.length) throw new IllegalArgumentException("receipt content kind");
		int count = StrictPacketCodec.readVarInt(buf);
		if (count < 0 || count > MAX_PROPERTIES) throw new IllegalArgumentException("receipt content ref count");
		if ((kinds[kindTag] == PresentationReceiptContent.Kind.PROPERTIES) == (count == 0))
			throw new IllegalArgumentException("receipt content ref shape");
		List<PresentationPropertyRef> refs = new ArrayList<>(count);
		@Nullable PresentationPropertyRef previous = null;
		for (int i = 0; i < count; i++) {
			PresentationPropertyRef ref = readPropertyRef(buf, true);
			if (previous != null && previous.compareTo(ref) >= 0)
				throw new IllegalArgumentException("receipt content ref order");
			refs.add(ref);
			previous = ref;
		}
		@Nullable InventoryCreationSnapshot inventory = kinds[kindTag] == PresentationReceiptContent.Kind.INVENTORY
			? InventoryCreationSnapshotCodec.read(buf) : null;
		return new PresentationReceiptContent(kinds[kindTag], refs, inventory);
	}

	/** Exact receipt bytes without serializing display JSON or allocating payload buffers. */
	public static int receiptContentEncodedSize(PresentationReceiptContent content) {
		int size = 1 + varIntBytes(content.selectedRefs().size());
		for (int i = 0; i < content.selectedRefs().size(); i++) {
			PresentationPropertyRef ref = content.selectedRefs().get(i);
			size += utfBytes(ref.adapterId(), MAX_ID_LENGTH) + utfBytes(ref.fieldId(), MAX_ID_LENGTH) + varIntBytes(ref.recordPath().size());
			for (int k = 0; k < ref.recordPath().size(); k++)
				size += utfBytes(ref.recordPath().get(k), PresentationPropertyRef.MAX_KEY_BYTES);
		}
		return size + (content.inventorySnapshot() == null ? 0 : InventoryCreationSnapshotCodec.encodedSize(content.inventorySnapshot()));
	}
	private static int utfBytes(String value, int maxChars) {
		if (value.length() > maxChars) throw new IllegalArgumentException("receipt UTF size");
		int bytes = io.netty.buffer.ByteBufUtil.utf8Bytes(value);
		return varIntBytes(bytes) + bytes;
	}
	private static int varIntBytes(int value) {
		int size = 1;
		while ((value & ~0x7f) != 0) { value >>>= 7; size++; }
		return size;
	}

	private static PresentationPropertyRef readPropertyRef(FriendlyByteBuf buf, boolean strict) {
		String adapter = strict ? readReceiptUtf(buf, MAX_ID_LENGTH) : buf.readUtf(MAX_ID_LENGTH);
		String field = strict ? readReceiptUtf(buf, MAX_ID_LENGTH) : buf.readUtf(MAX_ID_LENGTH);
		int depth = strict ? StrictPacketCodec.readVarInt(buf) : buf.readVarInt();
		if (depth < 0 || depth > MAX_DEPTH) throw new IllegalArgumentException("property record path depth");
		List<String> path = new ArrayList<>(depth);
		for (int i = 0; i < depth; i++)
			path.add(strict ? readReceiptUtf(buf, PresentationPropertyRef.MAX_KEY_BYTES)
				: buf.readUtf(PresentationPropertyRef.MAX_KEY_BYTES));
		return new PresentationPropertyRef(adapter, field, path);
	}

	/**
	 * Receipt strings reject malformed UTF-8 instead of decoding replacement
	 * characters: a replace-on-malformed byte decode would turn an invalid byte
	 * into an addressable non-blank key, accepting malformed metadata and
	 * changing the canonical receipt identity. The canonical varint, byte bound
	 * and character bound stay the legacy strict reader's bounds; valid canonical
	 * UTF-8, including a literal U+FFFD and supplementary code points, decodes
	 * exactly.
	 */
	private static String readReceiptUtf(FriendlyByteBuf buf, int maxChars) {
		int length = StrictPacketCodec.readVarInt(buf);
		if (length < 0 || length > maxChars * 3 || length > buf.readableBytes())
			throw new IllegalArgumentException("invalid receipt UTF length");
		byte[] bytes = new byte[length];
		buf.readBytes(bytes);
		final String value;
		try {
			value = StandardCharsets.UTF_8.newDecoder()
				.onMalformedInput(CodingErrorAction.REPORT)
				.onUnmappableCharacter(CodingErrorAction.REPORT)
				.decode(ByteBuffer.wrap(bytes)).toString();
		} catch (CharacterCodingException malformed) {
			throw new IllegalArgumentException("invalid receipt UTF bytes", malformed);
		}
		if (value.length() > maxChars) throw new IllegalArgumentException("invalid receipt UTF size");
		return value;
	}

	public static void writePropertyIntent(FriendlyByteBuf buf, PresentationPropertyIntent intent) {
		FriendlyByteBuf frame = new FriendlyByteBuf(Unpooled.buffer(64, MAX_FIELD_BYTES));
		try {
			writePropertyRef(frame, intent.ref());
			writeValue(frame, intent.observedValue());
			frame.writeBoolean(intent.pingTypeId() != null);
			if (intent.pingTypeId() != null) frame.writeUtf(intent.pingTypeId(), MAX_PING_TYPE_LENGTH);
			if (frame.readableBytes() > MAX_FIELD_BYTES) throw new IllegalArgumentException("property intent byte limit");
			buf.writeVarInt(frame.readableBytes());
			buf.writeBytes(frame);
		} finally { frame.release(); }
	}

	public static PresentationPropertyIntent readPropertyIntent(FriendlyByteBuf buf) {
		int bytes = buf.readVarInt();
		if (bytes < 0 || bytes > MAX_FIELD_BYTES || bytes > buf.readableBytes())
			throw new IllegalArgumentException("property intent frame");
		FriendlyByteBuf frame = new FriendlyByteBuf(buf.readSlice(bytes));
		PresentationPropertyRef ref = readPropertyRef(frame);
		PresentationValue value = readValue(frame);
		if (!frame.isReadable()) throw new IllegalArgumentException("property intent missing annotation flag");
		String pingType = frame.readBoolean() ? frame.readUtf(MAX_PING_TYPE_LENGTH) : null;
		if (frame.isReadable()) throw new IllegalArgumentException("property intent trailing bytes");
		return new PresentationPropertyIntent(ref, value, pingType);
	}

	private static void writeAnnotatedValue(FriendlyByteBuf buf, PresentationValue value, String adapterId,
		String fieldId, List<String> path, Map<PresentationPropertyRef, String> annotations, boolean insideSequence,
		boolean addressable) {
		validate(value);
		switch (value) {
			case PresentationValue.Text text -> { buf.writeByte(1); buf.writeUtf(text.value(), MAX_TEXT_BYTES); }
			case PresentationValue.NumberValue number -> { buf.writeByte(2); buf.writeDouble(number.value()); }
			case PresentationValue.Flag flag -> { buf.writeByte(3); buf.writeBoolean(flag.value()); }
			case PresentationValue.Sequence list -> {
				buf.writeByte(4); buf.writeVarInt(list.values().size());
				for (PresentationValue child : list.values())
					writeAnnotatedValue(buf, child, adapterId, fieldId, path, annotations, true, addressable);
			}
			case PresentationValue.RecordValue record -> {
				buf.writeByte(5); buf.writeVarInt(record.values().size());
				for (var entry : new TreeMap<>(record.values()).entrySet()) {
					buf.writeUtf(entry.getKey(), PresentationPropertyRef.MAX_KEY_BYTES);
					boolean childAddressable = addressable && PresentationPropertyRef.isAddressableKey(entry.getKey());
					writeAnnotatedValue(buf, entry.getValue(), adapterId, fieldId, appended(path, entry.getKey()),
						annotations, insideSequence, childAddressable);
				}
			}
		}
		if (annotations != null && !insideSequence) {
			// A blank, oversized, or sequence-only path is never addressable: the
			// nullable annotation stays false and no property ref is constructed.
			String annotation = addressable
				? annotations.get(new PresentationPropertyRef(adapterId, fieldId, path))
				: null;
			buf.writeBoolean(annotation != null);
			if (annotation != null) buf.writeUtf(annotation, MAX_PING_TYPE_LENGTH);
		}
	}

	private static PresentationValue readAnnotatedValue(FriendlyByteBuf buf, int depth, String adapterId,
		String fieldId, List<String> path, Map<PresentationPropertyRef, String> annotations, boolean insideSequence,
		boolean addressable, boolean strict) {
		if (depth > MAX_DEPTH) throw new IllegalArgumentException("presentation depth");
		PresentationValue value = switch (buf.readUnsignedByte()) {
			case 1 -> new PresentationValue.Text(readUtf(buf, MAX_TEXT_BYTES, strict));
			case 2 -> new PresentationValue.NumberValue(buf.readDouble());
			case 3 -> new PresentationValue.Flag(readBoolean(buf, strict));
			case 4 -> {
				int count = count(buf, strict);
				var values = new ArrayList<PresentationValue>(count);
				for (int i = 0; i < count; i++)
					values.add(readAnnotatedValue(buf, depth + 1, adapterId, fieldId, path, annotations, true, addressable, strict));
				yield new PresentationValue.Sequence(values);
			}
			case 5 -> {
				int count = count(buf, strict);
				var values = new LinkedHashMap<String, PresentationValue>();
				for (int i = 0; i < count; i++) {
					String key = readUtf(buf, PresentationPropertyRef.MAX_KEY_BYTES, strict);
					boolean childAddressable = addressable && PresentationPropertyRef.isAddressableKey(key);
					if (values.putIfAbsent(key, readAnnotatedValue(buf, depth + 1, adapterId, fieldId,
						appended(path, key), annotations, insideSequence, childAddressable, strict)) != null)
						throw new IllegalArgumentException("duplicate map key");
				}
				yield new PresentationValue.RecordValue(values);
			}
			default -> throw new IllegalArgumentException("unknown presentation value tag");
		};
		if (annotations != null && !insideSequence && readBoolean(buf, strict)) {
			if (!addressable) throw new IllegalArgumentException("annotation on an unaddressable path");
			annotations.put(new PresentationPropertyRef(adapterId, fieldId, path),
				readUtf(buf, MAX_PING_TYPE_LENGTH, strict));
		}
		return value;
	}

	private static List<String> appended(List<String> path, String key) {
		List<String> next = new ArrayList<>(path.size() + 1);
		next.addAll(path);
		next.add(key);
		return next;
	}

	private static int count(FriendlyByteBuf buf, boolean strict) {
		int count = readInt(buf, strict);
		if (count < 0 || count > MAX_ENTRIES) throw new IllegalArgumentException("entry count");
		return count;
	}

	private static int readInt(FriendlyByteBuf buf, boolean strict) {
		return strict ? StrictPacketCodec.readVarInt(buf) : buf.readVarInt();
	}
	private static String readUtf(FriendlyByteBuf buf, int maxChars, boolean strict) {
		return strict ? StrictPacketCodec.readUtf(buf, maxChars) : buf.readUtf(maxChars);
	}
	private static boolean readBoolean(FriendlyByteBuf buf, boolean strict) {
		return strict ? StrictPacketCodec.readBoolean(buf) : buf.readBoolean();
	}
}
