package org.globsframework.grpc.doc;

import org.globsframework.core.metamodel.GlobType;
import org.globsframework.core.metamodel.GlobTypeBuilder;
import org.globsframework.core.metamodel.GlobTypeBuilderFactory;
import org.globsframework.core.metamodel.fields.DateField;
import org.globsframework.core.metamodel.fields.DoubleField;
import org.globsframework.core.metamodel.fields.GlobArrayField;
import org.globsframework.core.metamodel.fields.GlobField;
import org.globsframework.core.metamodel.fields.IntegerArrayField;
import org.globsframework.core.metamodel.fields.IntegerField;
import org.globsframework.core.metamodel.fields.LongField;
import org.globsframework.core.metamodel.fields.StringArrayField;
import org.globsframework.core.metamodel.fields.StringField;
import org.globsframework.core.model.Glob;
import org.globsframework.core.model.MutableGlob;
import org.globsframework.grpc.ProtobufField;
import org.globsframework.grpc.reader.ProtobufReader;
import org.globsframework.grpc.reader.SafeHeapReader;
import org.globsframework.grpc.writer.AllocatedBuffer;
import org.globsframework.grpc.writer.BinaryWriter;
import org.globsframework.grpc.writer.BufferAllocator;
import org.globsframework.grpc.writer.ProtobufWriter;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Executes the snippets and claims of {@code doc/cookbook.md}. When one of them changes, change the
 * other.
 */
public class CookbookTest {

    public static class Line {
        public static final GlobType TYPE;
        public static final StringField ITEM;
        public static final IntegerField QUANTITY;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Line");
            ITEM = builder.declareStringField("item", ProtobufField.create(1));
            QUANTITY = builder.declareIntegerField("quantity", ProtobufField.create(2, ProtobufField.GrpcType.int32));
            TYPE = builder.build();
        }
    }

    public static class Order {
        public static final GlobType TYPE;
        public static final IntegerField ID;
        public static final DoubleField TOTAL;
        public static final StringArrayField TAGS;
        public static final GlobArrayField<Line> LINES;
        public static final StringField NOTE;
        public static final LongField UPDATED;
        public static final IntegerArrayField SCORES;
        public static final StringField INTERNAL;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Order");
            ID = builder.declareIntegerField("id", ProtobufField.create(1, ProtobufField.GrpcType.int32));
            TOTAL = builder.declareDoubleField("total", ProtobufField.create(2, ProtobufField.GrpcType.double_));
            TAGS = builder.declareStringArrayField("tags", ProtobufField.create(3));
            LINES = builder.declareGlobArrayField("lines", () -> Line.TYPE, ProtobufField.create(4));
            NOTE = builder.declareStringField("note", ProtobufField.createValue(5));
            UPDATED = builder.declareLongField("updated", ProtobufField.create(6, ProtobufField.GrpcType.timestamp));
            SCORES = builder.declareIntegerArrayField("scores", ProtobufField.create(7, ProtobufField.GrpcType.int32));
            INTERNAL = builder.declareStringField("internal");
            TYPE = builder.build();
        }
    }

    /** self-recursive type: Node children = 2 */
    public static class Node {
        public static final GlobType TYPE;
        public static final IntegerField VALUE;
        public static final GlobArrayField<Node> CHILDREN;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Node");
            VALUE = builder.declareIntegerField("value", ProtobufField.create(1, ProtobufField.GrpcType.int32));
            CHILDREN = builder.declareGlobArrayField("children", () -> Node.TYPE, ProtobufField.create(2));
            TYPE = builder.build();
        }
    }

    /** reads the same bytes as Order.updated, as a plain submessage */
    public static class TimestampView {
        public static final GlobType TYPE;
        public static final LongField SECONDS;
        public static final IntegerField NANOS;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("TimestampView");
            SECONDS = builder.declareLongField("seconds", ProtobufField.create(1));
            NANOS = builder.declareIntegerField("nanos", ProtobufField.create(2));
            TYPE = builder.build();
        }
    }

    public static class WithTimestampView {
        public static final GlobType TYPE;
        public static final GlobField<TimestampView> TS;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("WithTimestampView");
            TS = builder.declareGlobField("ts", () -> TimestampView.TYPE, ProtobufField.create(6));
            TYPE = builder.build();
        }
    }

    /** has a field number Order does not know: skipped on read */
    public static class Wide {
        public static final GlobType TYPE;
        public static final IntegerField ID;
        public static final StringField EXTRA;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Wide");
            ID = builder.declareIntegerField("id", ProtobufField.create(1, ProtobufField.GrpcType.int32));
            EXTRA = builder.declareStringField("extra", ProtobufField.create(99));
            TYPE = builder.build();
        }
    }

    /** the subset of Wide that Order-shaped readers know */
    public static class Narrow {
        public static final GlobType TYPE;
        public static final IntegerField ID;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Narrow");
            ID = builder.declareIntegerField("id", ProtobufField.create(1, ProtobufField.GrpcType.int32));
            TYPE = builder.build();
        }
    }

    /** a DateField carries no protobuf encoding: the codec refuses to build */
    public static class Bad {
        public static final GlobType TYPE;
        public static final DateField DAY;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Bad");
            DAY = builder.declareDateField("day", ProtobufField.create(1));
            TYPE = builder.build();
        }
    }

    /** two fields with the same proto number */
    public static class Dup {
        public static final GlobType TYPE;
        public static final IntegerField A;
        public static final IntegerField B;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Dup");
            A = builder.declareIntegerField("a", ProtobufField.create(1, ProtobufField.GrpcType.int32));
            B = builder.declareIntegerField("b", ProtobufField.create(1, ProtobufField.GrpcType.int32));
            TYPE = builder.build();
        }
    }

    /** two mapped fields, to observe the order they land on the wire */
    public static class Simple {
        public static final GlobType TYPE;
        public static final IntegerField A;
        public static final StringField B;

        static {
            GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Simple");
            A = builder.declareIntegerField("a", ProtobufField.create(1, ProtobufField.GrpcType.int32));
            B = builder.declareStringField("b", ProtobufField.create(2));
            TYPE = builder.build();
        }
    }

    static MutableGlob order() {
        return Order.TYPE.instantiate()
                .set(Order.ID, 7)
                .set(Order.TOTAL, 12.5)
                .set(Order.TAGS, new String[]{"a", "b"})
                .set(Order.LINES, new Glob[]{Line.TYPE.instantiate().set(Line.ITEM, "bolt").set(Line.QUANTITY, 3),
                        Line.TYPE.instantiate().set(Line.ITEM, "nut").set(Line.QUANTITY, 1)})
                .set(Order.NOTE, "gift")
                .set(Order.UPDATED, 1_766_249_026_440L)
                .set(Order.SCORES, new int[]{1, 2, 4})
                .set(Order.INTERNAL, "not on the wire");
    }

    static byte[] toBytes(AllocatedBuffer head) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (AllocatedBuffer b = head; b != null; b = b.getNext()) {
            out.write(b.array(), b.position(), b.limit() - b.position());
        }
        return out.toByteArray();
    }

    static byte[] write(ProtobufWriter writer, Glob glob) throws Exception {
        BinaryWriter binaryWriter = BinaryWriter.newHeapInstance(BufferAllocator.create());
        writer.write(glob, binaryWriter);
        return toBytes(binaryWriter.complete());
    }

    static byte[] write(ProtobufWriter writer, Glob glob, int chunkSize) throws Exception {
        BinaryWriter binaryWriter = BinaryWriter.newHeapInstance(BufferAllocator.create(), chunkSize);
        writer.write(glob, binaryWriter);
        return toBytes(binaryWriter.complete());
    }

    @Test
    public void annotationCarriesNumberTypeAndIsValue() {
        Glob annotation = Order.ID.findAnnotation(ProtobufField.KEY);
        assertNotNull(annotation);
        assertEquals(1, annotation.get(ProtobufField.number).intValue());
        assertEquals(ProtobufField.GrpcType.int32.typeID, annotation.get(ProtobufField.type).intValue());
        assertFalse(annotation.isTrue(ProtobufField.isValue));

        Glob valueAnnotation = Order.NOTE.findAnnotation(ProtobufField.KEY);
        assertTrue(valueAnnotation.isTrue(ProtobufField.isValue));
        assertEquals(ProtobufField.GrpcType.NA.typeID, valueAnnotation.get(ProtobufField.type).intValue());

        Glob timestampAnnotation = Order.UPDATED.findAnnotation(ProtobufField.KEY);
        assertEquals(ProtobufField.GrpcType.timestamp.typeID, timestampAnnotation.get(ProtobufField.type).intValue());

        assertNull(Order.INTERNAL.findAnnotation(ProtobufField.KEY));   // skipped, not an error
    }

    @Test
    public void writeThenReadRoundTrip() throws Exception {
        ProtobufWriter writer = ProtobufWriter.Builder.init().add(Order.TYPE).add(Line.TYPE).build();
        ProtobufReader reader = ProtobufReader.Builder.init(GlobType::instantiate).add(Order.TYPE).add(Line.TYPE).build();

        byte[] bytes = write(writer, order());
        assertTrue(bytes.length > 0);

        Glob back = reader.read(Order.TYPE, new SafeHeapReader(ByteBuffer.wrap(bytes)));
        assertEquals(7, back.get(Order.ID).intValue());
        assertEquals(12.5, back.get(Order.TOTAL), 0.0000001);
        assertArrayEquals(new String[]{"a", "b"}, back.get(Order.TAGS));
        assertArrayEquals(new int[]{1, 2, 4}, back.get(Order.SCORES));
        assertEquals("gift", back.get(Order.NOTE));
        assertEquals(1_766_249_026_440L, back.get(Order.UPDATED).longValue());
        Glob[] lines = back.get(Order.LINES);
        assertEquals(2, lines.length);
        assertEquals("bolt", lines[0].get(Line.ITEM));
        assertEquals(3, lines[0].get(Line.QUANTITY).intValue());
        assertEquals("nut", lines[1].get(Line.ITEM));
        assertFalse(back.isSet(Order.INTERNAL));            // never written, comes back unset

        // reading straight from the writer's buffer works too
        BinaryWriter binaryWriter = BinaryWriter.newHeapInstance(BufferAllocator.create());
        writer.write(order(), binaryWriter);
        AllocatedBuffer out = binaryWriter.complete();
        Glob direct = reader.read(Order.TYPE, new SafeHeapReader(out.array(), out.position(), out.limit()));
        assertEquals(7, direct.get(Order.ID).intValue());
    }

    @Test
    public void unsetAndNullFieldsAreNotWritten() throws Exception {
        ProtobufWriter writer = ProtobufWriter.create();
        ProtobufReader reader = ProtobufReader.create(GlobType::instantiate);

        byte[] empty = write(writer, Order.TYPE.instantiate());          // everything unset
        assertEquals(0, empty.length);

        MutableGlob nullNote = Order.TYPE.instantiate().set(Order.NOTE, null);   // set, but null
        byte[] bytes = write(writer, nullNote);
        assertEquals(0, bytes.length);                                        // not written either
        Glob back = reader.read(Order.TYPE, new SafeHeapReader(ByteBuffer.wrap(bytes)));
        assertFalse(back.isSet(Order.NOTE));                                  // protobuf cannot say "null"
        assertFalse(back.isSet(Order.ID));
    }

    @Test
    public void lazyCreateAndPerTypeCodecs() throws Exception {
        ProtobufWriter writer = ProtobufWriter.create();                      // lazy, ConcurrentHashMap
        ProtobufReader reader = ProtobufReader.create(GlobType::instantiate);

        byte[] bytes = write(writer, order());
        Glob back = reader.read(Order.TYPE, new SafeHeapReader(ByteBuffer.wrap(bytes)));
        assertEquals(7, back.get(Order.ID).intValue());
        assertEquals("bolt", back.get(Order.LINES)[0].get(Line.ITEM));

        // the per-type codec, when the type is known at the call site
        BinaryWriter binaryWriter = BinaryWriter.newHeapInstance(BufferAllocator.create());
        writer.getWriter(Order.TYPE).write(order(), binaryWriter);
        Glob viaCodec = reader.getReader(Order.TYPE)
                .read(Order.TYPE, new SafeHeapReader(ByteBuffer.wrap(toBytes(binaryWriter.complete()))));
        assertEquals(1_766_249_026_440L, viaCodec.get(Order.UPDATED).longValue());
    }

    @Test
    public void recursiveTypesRoundTrip() throws Exception {
        ProtobufWriter writer = ProtobufWriter.Builder.init().add(Node.TYPE).build();
        ProtobufReader reader = ProtobufReader.Builder.init(GlobType::instantiate).add(Node.TYPE).build();

        MutableGlob leaf = Node.TYPE.instantiate().set(Node.VALUE, 3);
        MutableGlob middle = Node.TYPE.instantiate().set(Node.VALUE, 2).set(Node.CHILDREN, new Glob[]{leaf});
        MutableGlob root = Node.TYPE.instantiate().set(Node.VALUE, 1).set(Node.CHILDREN, new Glob[]{middle});
        Glob back = reader.read(Node.TYPE,
                new SafeHeapReader(ByteBuffer.wrap(write(writer, root))));
        assertEquals(1, back.get(Node.VALUE).intValue());
        assertEquals(2, back.get(Node.CHILDREN)[0].get(Node.VALUE).intValue());
        assertEquals(3, back.get(Node.CHILDREN)[0].get(Node.CHILDREN)[0].get(Node.VALUE).intValue());
    }

    @Test
    public void repeatedNumericFieldsAreWrittenPacked() throws Exception {
        ProtobufWriter writer = ProtobufWriter.Builder.init().add(Order.TYPE).build();
        // only scores = {1, 2, 4} set: one tag (7 << 3 | 2), one length byte, then the three varints
        byte[] bytes = write(writer, Order.TYPE.instantiate().set(Order.SCORES, new int[]{1, 2, 4}));
        assertArrayEquals(new byte[]{0x3A, 0x03, 0x01, 0x02, 0x04}, bytes);

        ProtobufReader reader = ProtobufReader.Builder.init(GlobType::instantiate).add(Order.TYPE).build();
        assertArrayEquals(new int[]{1, 2, 4},
                reader.read(Order.TYPE, new SafeHeapReader(ByteBuffer.wrap(bytes))).get(Order.SCORES));
    }

    @Test
    public void unknownFieldNumbersAreSkippedOnRead() throws Exception {
        ProtobufWriter writer = ProtobufWriter.Builder.init().add(Wide.TYPE).build();
        ProtobufReader reader = ProtobufReader.Builder.init(GlobType::instantiate).add(Narrow.TYPE).build();

        byte[] bytes = write(writer, Wide.TYPE.instantiate().set(Wide.ID, 42).set(Wide.EXTRA, "ignored"));
        Glob back = reader.read(Narrow.TYPE, new SafeHeapReader(ByteBuffer.wrap(bytes)));
        assertEquals(42, back.get(Narrow.ID).intValue());       // field 99 had no deserializer: skipped
    }

    @Test
    public void timestampIsEpochMillis() throws Exception {
        ProtobufWriter writer = ProtobufWriter.Builder.init().add(Order.TYPE).build();
        ProtobufReader reader = ProtobufReader.Builder.init(GlobType::instantiate)
                .add(WithTimestampView.TYPE).add(TimestampView.TYPE).build();

        long millis = 1_766_249_026_440L;
        byte[] bytes = write(writer, Order.TYPE.instantiate().set(Order.UPDATED, millis));

        // google.protobuf.Timestamp: seconds = millis / 1000, nanos = (millis % 1000) * 1_000_000
        Glob view = reader.read(WithTimestampView.TYPE, new SafeHeapReader(ByteBuffer.wrap(bytes)));
        assertEquals(millis / 1000, view.get(WithTimestampView.TS).get(TimestampView.SECONDS).longValue());
        assertEquals((millis % 1000) * 1_000_000, view.get(WithTimestampView.TS).get(TimestampView.NANOS).intValue());

        // and the timestamp reader maps it back to epoch millis
        ProtobufReader orderReader = ProtobufReader.Builder.init(GlobType::instantiate).add(Order.TYPE).build();
        assertEquals(millis, orderReader.read(Order.TYPE, new SafeHeapReader(ByteBuffer.wrap(bytes)))
                .get(Order.UPDATED).longValue());
    }

    @Test
    public void unsupportedFieldKindsThrowWhenTheCodecIsBuilt() {
        assertThrows(IllegalStateException.class, () -> ProtobufWriter.Builder.init().add(Bad.TYPE));
        assertThrows(IllegalStateException.class,
                () -> ProtobufReader.Builder.init(GlobType::instantiate).add(Bad.TYPE));
    }

    @Test
    public void duplicateFieldNumbersThrowOnTheReaderOnly() {
        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> ProtobufReader.Builder.init(GlobType::instantiate).add(Dup.TYPE));
        assertTrue(thrown.getMessage().contains("duplicate grpc id"), thrown.getMessage());
        assertDoesNotThrow(() -> ProtobufWriter.Builder.init().add(Dup.TYPE));   // the writer emits both, silently
    }

    @Test
    public void fieldsLandOnTheWireInReverseDeclarationOrder() throws Exception {
        ProtobufWriter writer = ProtobufWriter.Builder.init().add(Simple.TYPE).build();
        // b is declared after a, so b's tag comes first: (2 << 3) | 2 = 0x12
        byte[] bytes = write(writer, Simple.TYPE.instantiate().set(Simple.A, 1).set(Simple.B, "x"));
        assertEquals(0x12, bytes[0] & 0xFF);
    }

    @Test
    public void aMessageBiggerThanOneChunkIsReadThroughTheBufferChain() throws Exception {
        ProtobufWriter writer = ProtobufWriter.Builder.init().add(Simple.TYPE).build();
        ProtobufReader reader = ProtobufReader.Builder.init(GlobType::instantiate).add(Simple.TYPE).build();

        String big = "x".repeat(100);
        BinaryWriter binaryWriter = BinaryWriter.newHeapInstance(BufferAllocator.create(), 16);   // tiny chunks
        writer.write(Simple.TYPE.instantiate().set(Simple.A, 1).set(Simple.B, big), binaryWriter);
        AllocatedBuffer out = binaryWriter.complete();       // last-allocated chunk holds the START of the message
        assertNotNull(out.getNext());                        // the message spans several chunks

        byte[] bytes = toBytes(out);                         // walk the chain
        assertTrue(bytes.length > 16);
        Glob back = reader.read(Simple.TYPE, new SafeHeapReader(ByteBuffer.wrap(bytes)));
        assertEquals(1, back.get(Simple.A).intValue());
        assertEquals(big, back.get(Simple.B));
        assertTrue(Arrays.equals(bytes, toBytes(out)));       // deterministic
    }
}
