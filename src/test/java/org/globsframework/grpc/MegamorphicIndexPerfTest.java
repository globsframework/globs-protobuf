package org.globsframework.grpc;

import org.globsframework.core.metamodel.fields.Field;
import org.globsframework.core.metamodel.fields.impl.AbstractField;
import org.globsframework.core.model.MutableGlob;
import org.globsframework.core.model.impl.AbstractDefaultGlob;
import org.openjdk.jmh.annotations.*;

/**
 * {@code Field.getIndex()} at a megamorphic call site — a loop over a {@code Field[]} holding five field classes
 * (Integer, Long, Double, Boolean, String), as generic code walking {@code type.getFields()} sees them — against
 * the same call after a cast to {@code AbstractField}, whose {@code getIndex} is {@code final} and so statically
 * bound whatever the profile says. The array is an instance field, so nothing about it is a JIT constant.
 * <p>
 * Needs a core where the fields still extend {@code AbstractField}.
 * <p>
 * {@code java -cp target/classes:target/test-classes:$(cat cp.txt) org.openjdk.jmh.Main MegamorphicIndexPerfTest}
 */
@BenchmarkMode(Mode.Throughput)
@Warmup(iterations = 3, time = 2)
@Measurement(iterations = 3, time = 2)
@Fork(2)
@State(Scope.Thread)
public class MegamorphicIndexPerfTest {
    private Field[] fields;
    private Object[] values;
    private MutableGlob filled;

    @Setup
    public void setup() {
        GlobFlavour.DEFAULT.build(() -> SetChainingPerfTest.Data.TYPE);
        fields = new Field[]{SetChainingPerfTest.Data.I, SetChainingPerfTest.Data.L, SetChainingPerfTest.Data.D,
                SetChainingPerfTest.Data.B, SetChainingPerfTest.Data.S1, SetChainingPerfTest.Data.S2,
                SetChainingPerfTest.Data.S3, SetChainingPerfTest.Data.S4};
        values = new Object[]{42, 126L, 42.5, true, "a", "b", "c", "d"};
        filled = SetChainingPerfTest.Data.TYPE.instantiate();
        for (int k = 0; k < fields.length; k++) {
            filled.setValue(fields[k], values[k]);
        }
        for (Field field : fields) {
            if (!(field instanceof AbstractField)) {
                throw new IllegalStateException(field.getClass() + " does not extend AbstractField");
            }
        }
    }

    @Benchmark
    public int indexInterface() {
        int sum = 0;
        for (Field field : fields) {
            sum += field.getIndex();
        }
        return sum;
    }

    @Benchmark
    public int indexCast() {
        int sum = 0;
        for (Field field : fields) {
            sum += ((AbstractField) field).getIndex();
        }
        return sum;
    }

    @Benchmark
    public MutableGlob setInterface() {
        final AbstractDefaultGlob glob = (AbstractDefaultGlob) SetChainingPerfTest.Data.TYPE.instantiate();
        final Field[] fields = this.fields;
        final Object[] values = this.values;
        for (int k = 0; k < fields.length; k++) {
            glob.set(fields[k].getIndex(), values[k]);
        }
        return glob;
    }

    /** through core's own API: {@code setValue} → {@code setObject} → the Glob's own index lookup */
    @Benchmark
    public MutableGlob setValueApi() {
        final MutableGlob glob = SetChainingPerfTest.Data.TYPE.instantiate();
        final Field[] fields = this.fields;
        final Object[] values = this.values;
        for (int k = 0; k < fields.length; k++) {
            glob.setValue(fields[k], values[k]);
        }
        return glob;
    }

    @Benchmark
    public void getValueApi(org.openjdk.jmh.infra.Blackhole bh) {
        final MutableGlob glob = filled;
        for (Field field : fields) {
            bh.consume(glob.getValue(field));
        }
    }

    @Benchmark
    public int isSetApi() {
        final MutableGlob glob = filled;
        int count = 0;
        for (Field field : fields) {
            if (glob.isSet(field)) {
                count++;
            }
        }
        return count;
    }

    @Benchmark
    public MutableGlob setCast() {
        final AbstractDefaultGlob glob = (AbstractDefaultGlob) SetChainingPerfTest.Data.TYPE.instantiate();
        final Field[] fields = this.fields;
        final Object[] values = this.values;
        for (int k = 0; k < fields.length; k++) {
            glob.set(((AbstractField) fields[k]).getIndex(), values[k]);
        }
        return glob;
    }
}
