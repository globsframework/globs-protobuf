package org.globsframework.grpc;

import org.globsframework.core.metamodel.GlobType;
import org.globsframework.core.metamodel.GlobTypeBuilder;
import org.globsframework.core.metamodel.GlobTypeBuilderFactory;
import org.globsframework.core.metamodel.fields.*;
import org.globsframework.core.model.MutableGlob;
import org.globsframework.core.model.globaccessor.get.*;
import org.globsframework.core.model.globaccessor.set.*;
import org.globsframework.core.model.impl.AbstractDefaultGlob;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.Blackhole;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.util.Objects;

/**
 * Filling a Glob with {@code MutableGlob.set(field, value)}, and through its typed {@code GlobSet*Accessor}s —
 * resolved once, held in static finals — against a POJO holding the same eight values as objects. {@code GlobSetIntAccessor.set(MutableGlob, Integer)} takes
 * a boxed value, so the POJO's fields are {@code Integer}, {@code Long}, {@code Double} and {@code Boolean}
 * too; the POJO is filled both with void setters and with fluent ones returning {@code this}. The Glob is a
 * single GlobType built by core's DefaultGlob.
 * <p>
 * {@code MutableGlob.set} runs core's field checks on every call ({@code AbstractDefaultGlob.setObject}), the
 * accessors only once, when they are resolved. They are off by default here; pass
 * {@code -jvmArgsAppend -Dglobsframework.field.no.check=false} to measure with them.
 * <p>
 * One field of each primitive kind plus four Strings. The Strings are taken from a precomputed table rather
 * than built per call, so that no arm measures string concatenation.
 * <p>
 * {@code java -cp target/classes:target/test-classes:$(cat cp.txt) org.openjdk.jmh.Main SetChainingPerfTest -f 2}
 */
@BenchmarkMode(Mode.Throughput)
@Warmup(iterations = 3, time = 3)
@Measurement(iterations = 3, time = 3)
@Fork(2)
@State(Scope.Thread)
public class SetChainingPerfTest {
    private static final int STRING_MASK = 15;
    private static final String[] STRINGS = new String[STRING_MASK + 1];

    static {
        // -Dglobsframework.field.no.check=false on the command line runs with the field checks on
        if (System.getProperty("globsframework.field.no.check") == null) {
            System.setProperty("globsframework.field.no.check", "true");
        }
        for (int i = 0; i < STRINGS.length; i++) {
            STRINGS[i] = "value" + i;
        }
    }

    private int seed;

    /** filled once in setup, read by the get arms; instance fields, so nothing about them is a JIT constant */
    private MutableGlob filledGlob;
    private Pojo filledPojo;
    /** created once in setup and overwritten by the set-only arms: the eight sets, without the allocation */
    private MutableGlob targetGlob;
    private Pojo targetPojo;

    /**
     * Which Glob implementation {@code Data.TYPE} gets: core's DefaultGlob, or one of globs-generate's two
     * flavours. One fork per value, so each JVM sees a single implementation. {@code globRawIndex} and
     * {@code globSetLightCheck} cast to {@code AbstractDefaultGlob}, so they only run with DEFAULT; pass
     * {@code -p flavour=OBJECT,PRIMITIVE} only with the other arms.
     */
    @Param({"DEFAULT"})
    public GlobFlavour flavour;

    public static class Data {
        public static final GlobType TYPE;
        public static final IntegerField I;
        public static final LongField L;
        public static final DoubleField D;
        public static final BooleanField B;
        public static final StringField S1;
        public static final StringField S2;
        public static final StringField S3;
        public static final StringField S4;
        public static final GlobSetIntAccessor SET_I;
        public static final GlobSetLongAccessor SET_L;
        public static final GlobSetDoubleAccessor SET_D;
        public static final GlobSetBooleanAccessor SET_B;
        public static final GlobSetStringAccessor SET_S1;
        public static final GlobSetStringAccessor SET_S2;
        public static final GlobSetStringAccessor SET_S3;
        public static final GlobSetStringAccessor SET_S4;
        public static final GlobGetIntAccessor GET_I;
        public static final GlobGetLongAccessor GET_L;
        public static final GlobGetDoubleAccessor GET_D;
        public static final GlobGetBooleanAccessor GET_B;
        public static final GlobGetStringAccessor GET_S1;
        public static final GlobGetStringAccessor GET_S2;
        public static final GlobGetStringAccessor GET_S3;
        public static final GlobGetStringAccessor GET_S4;

        static {
            final GlobTypeBuilder builder = GlobTypeBuilderFactory.create("Data");
            I = builder.declareIntegerField("i");
            L = builder.declareLongField("l");
            D = builder.declareDoubleField("d");
            B = builder.declareBooleanField("b");
            S1 = builder.declareStringField("s1");
            S2 = builder.declareStringField("s2");
            S3 = builder.declareStringField("s3");
            S4 = builder.declareStringField("s4");
            TYPE = builder.build();
            SET_I = TYPE.getSetAccessor(I);
            SET_L = TYPE.getSetAccessor(L);
            SET_D = TYPE.getSetAccessor(D);
            SET_B = TYPE.getSetAccessor(B);
            SET_S1 = TYPE.getSetAccessor(S1);
            SET_S2 = TYPE.getSetAccessor(S2);
            SET_S3 = TYPE.getSetAccessor(S3);
            SET_S4 = TYPE.getSetAccessor(S4);
            GET_I = TYPE.getGetAccessor(I);
            GET_L = TYPE.getGetAccessor(L);
            GET_D = TYPE.getGetAccessor(D);
            GET_B = TYPE.getGetAccessor(B);
            GET_S1 = TYPE.getGetAccessor(S1);
            GET_S2 = TYPE.getGetAccessor(S2);
            GET_S3 = TYPE.getGetAccessor(S3);
            GET_S4 = TYPE.getGetAccessor(S4);
        }
    }

    public static final class Pojo {
        private Integer i;
        private Long l;
        private Double d;
        private Boolean b;
        private String s1, s2, s3, s4;

        public void setI(Integer i) { this.i = i; }
        public void setL(Long l) { this.l = l; }
        public void setD(Double d) { this.d = d; }
        public void setB(Boolean b) { this.b = b; }
        public void setS1(String s1) { this.s1 = s1; }
        public void setS2(String s2) { this.s2 = s2; }
        public void setS3(String s3) { this.s3 = s3; }
        public void setS4(String s4) { this.s4 = s4; }

        public Integer getI() { return i; }
        public Long getL() { return l; }
        public Double getD() { return d; }
        public Boolean getB() { return b; }
        public String getS1() { return s1; }
        public String getS2() { return s2; }
        public String getS3() { return s3; }
        public String getS4() { return s4; }

        public Pojo withI(Integer i) { this.i = i; return this; }
        public Pojo withL(Long l) { this.l = l; return this; }
        public Pojo withD(Double d) { this.d = d; return this; }
        public Pojo withB(Boolean b) { this.b = b; return this; }
        public Pojo withS1(String s1) { this.s1 = s1; return this; }
        public Pojo withS2(String s2) { this.s2 = s2; return this; }
        public Pojo withS3(String s3) { this.s3 = s3; return this; }
        public Pojo withS4(String s4) { this.s4 = s4; return this; }
    }

    @Setup
    public void setup() {
        // Data is initialised here, under the flavour's globs.builder
        flavour.build(() -> Data.TYPE);
        checkSameValues();
        filledGlob = set(Data.TYPE.instantiate(), 42);
        filledPojo = pojoSetters(new Pojo(), 42);
        targetGlob = Data.TYPE.instantiate();
        targetPojo = new Pojo();
    }

    /** the arms must do the same work: same values in every field, whichever way they were set */
    private static void checkSameValues() {
        final MutableGlob glob = accessor(Data.TYPE.instantiate(), 42);
        final MutableGlob viaSet = set(Data.TYPE.instantiate(), 42);
        final Pojo pojo = pojoSetters(new Pojo(), 42);
        final Object[] expected = {pojo.i, pojo.l, pojo.d, pojo.b, pojo.s1, pojo.s2, pojo.s3, pojo.s4};
        final Field[] fields = {Data.I, Data.L, Data.D, Data.B, Data.S1, Data.S2, Data.S3, Data.S4};
        for (int k = 0; k < fields.length; k++) {
            if (!Objects.equals(glob.getValue(fields[k]), expected[k])
                || !Objects.equals(viaSet.getValue(fields[k]), expected[k])) {
                throw new IllegalStateException(fields[k].getName() + " differs");
            }
        }
    }

    /** allocation alone, Glob side: the Glob and its Object[] */
    @Benchmark
    public MutableGlob globInstantiate() {
        return Data.TYPE.instantiate();
    }

    /** allocation alone, POJO side */
    @Benchmark
    public Pojo pojoNew() {
        return new Pojo();
    }

    /**
     * The floor for DefaultGlob's layout: no Field, no check, constant indices — what is left is the Object[]
     * store and the set mask.
     */
    @Benchmark
    public MutableGlob globRawIndex() {
        final AbstractDefaultGlob glob = (AbstractDefaultGlob) Data.TYPE.instantiate();
        final int v = seed++;
        glob.set(0, v);
        glob.set(1, v * 3L);
        glob.set(2, v + 0.5);
        glob.set(3, (v & 1) == 0);
        glob.set(4, str(v));
        glob.set(5, str(v + 1));
        glob.set(6, str(v + 2));
        glob.set(7, str(v + 3));
        return glob;
    }

    /**
     * Prototype of a lighter checked typed setter for core: the Java signature of {@code set(IntegerField, int)}
     * already guarantees the value's class, so {@code checkValue} is dropped, and the type check and the
     * key-field test are folded into one rarely taken branch (a key field goes to the slow path, which is where
     * the hashCode test would live).
     */
    @Benchmark
    public MutableGlob globSetLightCheck() {
        final AbstractDefaultGlob glob = (AbstractDefaultGlob) Data.TYPE.instantiate();
        final int v = seed++;
        lightSet(glob, Data.I, v);
        lightSet(glob, Data.L, v * 3L);
        lightSet(glob, Data.D, v + 0.5);
        lightSet(glob, Data.B, (v & 1) == 0);
        lightSet(glob, Data.S1, str(v));
        lightSet(glob, Data.S2, str(v + 1));
        lightSet(glob, Data.S3, str(v + 2));
        lightSet(glob, Data.S4, str(v + 3));
        return glob;
    }

    private static void lightSet(AbstractDefaultGlob glob, Field field, Object value) {
        if (field.getGlobType() != glob.getType() || field.isKeyField()) {
            glob.setValue(field, value);  // slow path: full checks
            return;
        }
        glob.set(field.getIndex(), value);
    }

    @Benchmark
    public MutableGlob globSet() {
        return set(Data.TYPE.instantiate(), seed++);
    }

    @Benchmark
    public MutableGlob globAccessor() {
        return accessor(Data.TYPE.instantiate(), seed++);
    }

    @Benchmark
    public Pojo pojoSetters() {
        return pojoSetters(new Pojo(), seed++);
    }

    @Benchmark
    public Pojo pojoChained() {
        return pojoChained(new Pojo(), seed++);
    }

    /** the eight sets alone, on a Glob created once */
    @Benchmark
    public MutableGlob globSetOnly() {
        return set(targetGlob, seed++);
    }

    @Benchmark
    public MutableGlob globAccessorSetOnly() {
        return accessor(targetGlob, seed++);
    }

    @Benchmark
    public Pojo pojoSetOnly() {
        return pojoSetters(targetPojo, seed++);
    }

    /** the eight values read back through {@code glob.get(field)}: field check, array load, cast */
    @Benchmark
    public void globGet(Blackhole bh) {
        final MutableGlob glob = filledGlob;
        bh.consume(glob.get(Data.I));
        bh.consume(glob.get(Data.L));
        bh.consume(glob.get(Data.D));
        bh.consume(glob.get(Data.B));
        bh.consume(glob.get(Data.S1));
        bh.consume(glob.get(Data.S2));
        bh.consume(glob.get(Data.S3));
        bh.consume(glob.get(Data.S4));
    }

    /** the same eight reads through the typed {@code GlobGet*Accessor}s, resolved once: no per-call field check */
    @Benchmark
    public void globGetAccessor(Blackhole bh) {
        final MutableGlob glob = filledGlob;
        bh.consume(Data.GET_I.get(glob));
        bh.consume(Data.GET_L.get(glob));
        bh.consume(Data.GET_D.get(glob));
        bh.consume(Data.GET_B.get(glob));
        bh.consume(Data.GET_S1.get(glob));
        bh.consume(Data.GET_S2.get(glob));
        bh.consume(Data.GET_S3.get(glob));
        bh.consume(Data.GET_S4.get(glob));
    }

    @Benchmark
    public void pojoGet(Blackhole bh) {
        final Pojo pojo = filledPojo;
        bh.consume(pojo.getI());
        bh.consume(pojo.getL());
        bh.consume(pojo.getD());
        bh.consume(pojo.getB());
        bh.consume(pojo.getS1());
        bh.consume(pojo.getS2());
        bh.consume(pojo.getS3());
        bh.consume(pojo.getS4());
    }

    private static String str(int v) {
        return STRINGS[v & STRING_MASK];
    }

    private static MutableGlob set(MutableGlob glob, int v) {
        glob.set(Data.I, v);
        glob.set(Data.L, v * 3L);
        glob.set(Data.D, v + 0.5);
        glob.set(Data.B, (v & 1) == 0);
        glob.set(Data.S1, str(v));
        glob.set(Data.S2, str(v + 1));
        glob.set(Data.S3, str(v + 2));
        glob.set(Data.S4, str(v + 3));
        return glob;
    }

    private static MutableGlob accessor(MutableGlob glob, int v) {
        Data.SET_I.set(glob, v);
        Data.SET_L.set(glob, v * 3L);
        Data.SET_D.set(glob, v + 0.5);
        Data.SET_B.set(glob, (v & 1) == 0);
        Data.SET_S1.set(glob, str(v));
        Data.SET_S2.set(glob, str(v + 1));
        Data.SET_S3.set(glob, str(v + 2));
        Data.SET_S4.set(glob, str(v + 3));
        return glob;
    }

    private static Pojo pojoSetters(Pojo pojo, int v) {
        pojo.setI(v);
        pojo.setL(v * 3L);
        pojo.setD(v + 0.5);
        pojo.setB((v & 1) == 0);
        pojo.setS1(str(v));
        pojo.setS2(str(v + 1));
        pojo.setS3(str(v + 2));
        pojo.setS4(str(v + 3));
        return pojo;
    }

    private static Pojo pojoChained(Pojo pojo, int v) {
        return pojo.withI(v)
                .withL(v * 3L)
                .withD(v + 0.5)
                .withB((v & 1) == 0)
                .withS1(str(v))
                .withS2(str(v + 1))
                .withS3(str(v + 2))
                .withS4(str(v + 3));
    }

    public static void main(String[] args) throws RunnerException {
        new Runner(new OptionsBuilder()
                .include(SetChainingPerfTest.class.getSimpleName())
                .build())
                .run();
    }
}
