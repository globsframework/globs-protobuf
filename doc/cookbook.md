# globs-grpc cookbook

`org.globsframework:globs-protobuf` — Globs read and written **directly in the protobuf wire format**: no
`protobuf-java` messages, no `CodedOutputStream`, no descriptors, no generated classes at runtime (`protobuf-java`
and `io.grpc:*` are test-scoped only, used to prove byte-for-byte interoperability). Java 21. Read the core cookbook
first (declaring a type, set/unset). Every snippet is executed by
`src/test/java/org/globsframework/grpc/doc/CookbookTest.java`: keep the two in sync.

```java
import org.globsframework.grpc.ProtobufField;                     // the annotation, and GrpcType
import org.globsframework.grpc.reader.ProtobufReader;
import org.globsframework.grpc.reader.SafeHeapReader;
import org.globsframework.grpc.writer.AllocatedBuffer;
import org.globsframework.grpc.writer.BinaryWriter;
import org.globsframework.grpc.writer.BufferAllocator;
import org.globsframework.grpc.writer.ProtobufWriter;
```

## Declare a message type: annotate each field with `ProtobufField`

The mapping lives on the fields, as an annotation (itself a Glob, looked up by `ProtobufField.KEY`):

```java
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
    public static final GlobArrayField<Line> LINES;      // repeated submessage
    public static final StringField NOTE;                 // google.protobuf.StringValue
    public static final LongField UPDATED;                // google.protobuf.Timestamp, epoch millis
    public static final IntegerArrayField SCORES;
    public static final StringField INTERNAL;             // no annotation: not on the wire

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
```

- `ProtobufField.create(n)` / `create(n, grpcType)`: **`number`** is the proto field number, **`type`** a `GrpcType`
  (`NA` = the natural encoding for the Java field kind).
- `ProtobufField.createValue(n[, grpcType])` also sets **`isValue`**: the field is wrapped in a
  `google.protobuf.{String,Int32,Int64,UInt32,UInt64,Bool,Double}Value` message (field `1` inside). That is also how
  proto3 `optional` is expressed — an unset wrapper field emits nothing.
- A field with no `ProtobufField` is **skipped** (a warning is logged when the codec is built), not an error.
- `GlobField` / `GlobArrayField` become (repeated) submessages; a self-recursive type (`Node children = 2`) works.

| Annotation | Attached to | Glob fields | Meaning |
| --- | --- | --- | --- |
| `ProtobufField` | a field | `number` (IntegerField), `type` (IntegerField, a `GrpcType.typeID`), `isValue` (BooleanField) | proto field number, wire encoding, wrapper flag |

## `GrpcType`: picking the wire encoding

| Glob field kind | `NA` (`create(n)`) means | explicit `GrpcType` accepted |
| --- | --- | --- |
| `IntegerField` | `int32` (varint) | `uint32`, `sint32` (zigzag), `enum_`, `fixed32`, `sfixed32` |
| `LongField` | `int64` (varint) | `uint64`, `sint64`, `fixed64`, `sfixed64`, `timestamp` |
| `BooleanField` | `bool` | `bool` |
| `StringField` | string (length-delimited) | — |
| `DoubleField` | `double_` | `float_` |
| `IntegerArrayField` | **not accepted** (the writer throws) | `int32`/`uint32`, `sint32`, `fixed32`, `sfixed32` |
| `LongArrayField` | **not accepted** (the writer throws) | `int64`/`uint64`, `sint64`, `fixed64`, `sfixed64` |
| `DoubleArrayField` | `double_` | `float_` |
| `BooleanArrayField` | `bool` | `bool` |
| `StringArrayField` | string, repeated | (any) |
| `GlobField` / `GlobArrayField` | submessage | (any — ignored) |

`GrpcType`'s numeric ids are part of the wire contract: `NA(0), int32(1), int64(2), uint32(3), uint64(4), sint32(5),
sint64(6), bool(7), enum_(8), fixed64(9), sfixed64(10), double_(11), fixed32(12), sfixed32(13), float_(14),
timestamp(15)`. Repeated numeric fields are always written **packed**; the reader accepts both packed and unpacked.

## Write a Glob

```java
ProtobufWriter writer = ProtobufWriter.Builder.init().add(Order.TYPE).build();   // resolve types up front
BinaryWriter binaryWriter = BinaryWriter.newHeapInstance(BufferAllocator.create());
writer.write(order, binaryWriter);
AllocatedBuffer out = binaryWriter.complete();     // head of a chain: array()/position()/limit(), getNext()
byte[] bytes = toBytes(out);
```

```java
static byte[] toBytes(AllocatedBuffer head) {       // concat [position(), limit()) of head and every getNext()
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    for (AllocatedBuffer b = head; b != null; b = b.getNext()) {
        out.write(b.array(), b.position(), b.limit() - b.position());
    }
    return out.toByteArray();
}
```

## Read bytes back into a Glob

```java
ProtobufReader reader = ProtobufReader.Builder.init(GlobType::instantiate).add(Order.TYPE).build();
Glob back = reader.read(Order.TYPE, new SafeHeapReader(ByteBuffer.wrap(bytes)));
// or, straight from the writer's buffer: new SafeHeapReader(out.array(), out.position(), out.limit())
```

- The reader takes a `GlobInstantiator` (`GlobType::instantiate`) — it allocates the nested Globs, so an alternative
  Glob implementation plugs in there.
- `ProtobufWriter.create()` / `ProtobufReader.create(GlobType::instantiate)` are the **lazy** variants: the same
  codecs, resolved on first use through a `ConcurrentHashMap`. `getWriter(type)` / `getReader(type)` hand back the
  per-type codec when the type is known at the call site.
- Unknown field numbers on the wire are **skipped** on read.
- `GrpcType.timestamp` maps a `LongField` holding **epoch millis** to `google.protobuf.Timestamp`:
  `seconds = v / 1000`, `nanos = (v % 1000) * 1_000_000` (read back as `seconds * 1000 + nanos / 1_000_000`).

## Pitfalls

- **Unset ≠ null on the wire.** An unset field is not written, and protobuf has no "explicitly null": a set-but-null
  field is not written either and comes back **unset** (`isSet` false). Only a field that was unset to begin with
  keeps `isSet` false across a round trip.
- **Unsupported field kinds throw** `IllegalStateException` when the codec is built (not per record):
  `BytesField`, `DateField`, `DateTimeField`, `BigDecimal*Field`, `GlobUnionField`, `GlobArrayUnionField`.
- **Arrays need an explicit `GrpcType`**: `ProtobufField.create(n)` (`NA`) on an `*ArrayField` throws in the writer
  (the reader would silently read `NA` as fixed — asymmetric).
- **Duplicate field numbers** are detected on the **reader** side only (a `RuntimeException` "duplicate grpc id");
  the writer silently emits both.
- **Fields land on the wire in reverse declaration order** (`BinaryWriter` writes backwards, tag after the payload) —
  legal protobuf, surprising when eyeballing bytes.
- **`complete()` returns the last-allocated chunk, which holds the *start* of the message**; a message bigger than one
  chunk (4096 bytes by default) continues through `getNext()`. Reading only `complete().array()` assumes the message
  fit in one chunk — concatenate the chain (`toBytes` above).
- The `BinaryWriter` is single-use per `complete()` and not thread-safe; the `ProtobufWriter` / `ProtobufReader`
  are, once built. Create one `BinaryWriter` per message.
