/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package org.apache.bcel.verifier;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.BufferedInputStream;
import java.io.FilterInputStream;
import java.io.InputStream;
import java.math.BigInteger;

import org.apache.bcel.Const;
import org.apache.bcel.Repository;
import org.apache.bcel.classfile.BootstrapMethod;
import org.apache.bcel.classfile.BootstrapMethods;
import org.apache.bcel.classfile.Constant;
import org.apache.bcel.classfile.ConstantDynamic;
import org.apache.bcel.classfile.ConstantMethodHandle;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.generic.ClassGen;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.InstructionConst;
import org.apache.bcel.generic.InstructionFactory;
import org.apache.bcel.generic.InstructionList;
import org.apache.bcel.generic.LDC;
import org.apache.bcel.generic.MethodGen;
import org.apache.bcel.generic.Type;
import org.apache.bcel.util.ClassLoaderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests verification of legal reference arguments to {@code invokeinterface}.
 */
class VerifierInvokeInterfaceTest extends AbstractVerifierTest {

    /**
     * Compiled callers exercise the verifier's handling of ordinary Java control flow.
     */
    static class Calls {

        static void bufferedStream(final Sink sink, final BufferedInputStream stream) {
            sink.accept(stream);
        }

        static void differentDimensions(final Sink sink, final boolean flag, final String[] first, final String[][] second) {
            sink.accept(flag ? first : second);
        }

        static void mergedLocal(final Sink sink, final boolean flag, final String[] first, final String[][] second) {
            final Object[] values;
            if (flag) {
                values = first;
            } else {
                values = second;
            }
            sink.accept(values);
        }

        static void primitiveArrays(final Sink sink, final boolean flag, final int[][] first, final long[][] second) {
            sink.accept(flag ? first : second);
        }
    }

    /**
     * Target of the compiled and generated calls.
     */
    public interface Sink {

        void accept(InputStream stream);

        void accept(Number number);

        void accept(Object[] values);
    }

    /**
     * Generates a Java 11 method that loads {@link BigInteger#ZERO} as a dynamic constant and passes it to {@link Sink#accept(Number)}.
     */
    private static JavaClass createDynamicConstantCaller() {
        // Reserve two slots because ConstantPoolGen has no add methods for method handles or dynamic constants.
        final int handleIndex = 1;
        final int constantIndex = 2;
        final ConstantPoolGen pool = new ConstantPoolGen(new Constant[constantIndex + 1]);
        final ClassGen caller = new ClassGen(TEST_PACKAGE + "DynamicConstantCaller", "java.lang.Object", null, Const.ACC_PUBLIC | Const.ACC_SUPER, null, pool);
        caller.setMajor(Const.MAJOR_11);
        caller.setMinor(Const.MINOR_11);
        final int bootstrap = pool.addMethodref("java.lang.invoke.ConstantBootstraps", "getStaticFinal",
            "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/Object;");
        pool.setConstant(handleIndex, new ConstantMethodHandle(Const.REF_invokeStatic, bootstrap));
        pool.setConstant(constantIndex, new ConstantDynamic(0, pool.addNameAndType("ZERO", Type.getType(BigInteger.class).getSignature())));
        final BootstrapMethod[] methods = { new BootstrapMethod(handleIndex, new int[0]) };
        // The attribute contains three u2 fields: method count, method handle index and argument count.
        caller.addAttribute(new BootstrapMethods(pool.addUtf8("BootstrapMethods"), 3 * Short.BYTES, methods, pool.getConstantPool()));

        final InstructionList instructions = new InstructionList();
        instructions.append(InstructionConst.ALOAD_0);
        instructions.append(new LDC(constantIndex));
        instructions.append(new InstructionFactory(caller).createInvoke(Sink.class.getName(), "accept", Type.VOID,
            new Type[] { Type.getType(Number.class) }, Const.INVOKEINTERFACE));
        instructions.append(InstructionConst.RETURN);
        final MethodGen method = new MethodGen(Const.ACC_PUBLIC | Const.ACC_STATIC, Type.VOID, new Type[] { Type.getType(Sink.class) }, null, "call",
            caller.getClassName(), instructions, pool);
        method.setMaxStack();
        method.setMaxLocals();
        caller.addMethod(method.getMethod());
        instructions.dispose();
        return caller.getJavaClass();
    }

    /**
     * Verifies the named method, checking that all passes preceding Pass 3b succeed.
     */
    private static VerificationResult verify(final JavaClass caller, final String methodName) {
        final Verifier verifier = VerifierFactory.getVerifier(caller.getClassName());
        assertEquals(VerificationResult.VR_OK, verifier.doPass1());
        assertEquals(VerificationResult.VR_OK, verifier.doPass2());
        final Method[] methods = caller.getMethods();
        for (int i = 0; i < methods.length; i++) {
            if (methodName.equals(methods[i].getName())) {
                assertEquals(VerificationResult.VR_OK, verifier.doPass3a(i));
                return verifier.doPass3b(i);
            }
        }
        return fail("Missing method " + methodName);
    }

    /**
     * Tests that Pass 3b accepts a dynamically computed {@link BigInteger} as the argument to {@link Sink#accept(Number)}.
     *
     * <p>
     * The generated method uses {@code ldc} to load {@link BigInteger#ZERO}. The {@code CONSTANT_Dynamic} descriptor declares the value as
     * {@link BigInteger}, which is assignable to {@link Number} even though the bootstrap method declares {@link Object} as its return type.
     * </p>
     */
    @Test
    void testDynamicConstantArgument() {
        final JavaClass caller = createDynamicConstantCaller();
        Repository.addClass(caller);
        assertEquals(VerificationResult.VR_OK, verify(caller, "call"));
    }

    /**
     * Tests that Pass 3b accepts an array argument to {@link Sink#accept(Object[])} when two control flow paths merge.
     *
     * <ul>
     * <li>{@code differentDimensions} merges {@code String[]} and {@code String[][]} on the operand stack.</li>
     * <li>{@code mergedLocal} merges the same types in a local variable before loading it onto the operand stack.</li>
     * <li>{@code primitiveArrays} merges {@code int[][]} and {@code long[][]} on the operand stack. Both are assignable to {@code Object[]} because
     * their elements are themselves arrays.</li>
     * </ul>
     *
     * @param methodName Name of the method in {@link Calls} to verify.
     * @throws ClassNotFoundException Thrown if the repository cannot load {@link Calls}.
     */
    @ParameterizedTest
    @ValueSource(strings = { "differentDimensions", "mergedLocal", "primitiveArrays" })
    void testMergedArrayArgument(final String methodName) throws ClassNotFoundException {
        assertEquals(VerificationResult.VR_OK, verify(Repository.lookupClass(Calls.class), methodName));
    }

    /**
     * Tests how Pass 3b handles a missing {@link FilterInputStream} when checking a {@link BufferedInputStream} argument.
     *
     * <p>
     * The call to {@link Sink#accept(InputStream)} must pass verification with the full class path. When the repository hides the intermediate superclass,
     * passes 1, 2, and 3a must still succeed. Pass 3b must return either {@link VerificationResult#VERIFIED_OK} or {@link VerificationResult#VERIFIED_REJECTED}
     * with a message naming {@code java.io.FilterInputStream}.
     * </p>
     *
     * @throws ClassNotFoundException Thrown if the original repository cannot load {@link Calls}.
     */
    @Test
    void testMissingIntermediateSuperclass() throws ClassNotFoundException {
        assertEquals(VerificationResult.VR_OK, verify(Repository.lookupClass(Calls.class), "bufferedStream"));
        final org.apache.bcel.util.Repository original = Repository.getRepository();
        try {
            Repository.setRepository(new ClassLoaderRepository(getClass().getClassLoader()) {
                @Override
                public JavaClass loadClass(final String className) throws ClassNotFoundException {
                    if (FilterInputStream.class.getName().equals(className)) {
                        throw new ClassNotFoundException(className);
                    }
                    return super.loadClass(className);
                }
            });
            // The verifier caches results by class name, even when the repository changes.
            VerifierFactory.clear();
            assertThrows(ClassNotFoundException.class, () -> Repository.lookupClass(BufferedInputStream.class).getSuperClass());
            // Verification may require the missing superclass even though the call is legal.
            final VerificationResult result = assertDoesNotThrow(() -> verify(Repository.lookupClass(Calls.class), "bufferedStream"));
            if (result.getStatus() == VerificationResult.VERIFIED_REJECTED) {
                assertTrue(result.getMessage().contains(FilterInputStream.class.getName()), result::getMessage);
            } else {
                assertEquals(VerificationResult.VR_OK, result);
            }
        } finally {
            Repository.setRepository(original);
        }
    }
}
