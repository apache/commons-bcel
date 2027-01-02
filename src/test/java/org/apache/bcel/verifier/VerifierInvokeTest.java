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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Serializable;

import org.apache.bcel.Const;
import org.apache.bcel.Repository;
import org.apache.bcel.generic.ArrayType;
import org.apache.bcel.generic.ClassGen;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.InstructionConst;
import org.apache.bcel.generic.InstructionFactory;
import org.apache.bcel.generic.InstructionList;
import org.apache.bcel.generic.MethodGen;
import org.apache.bcel.generic.ObjectType;
import org.apache.bcel.generic.Type;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledForJreRange;
import org.junit.jupiter.api.condition.JRE;

class VerifierInvokeTest extends AbstractVerifierTest {

    /**
     * Target of the generated invokeinterface instructions.
     */
    public interface ArgumentTypes {

        void array(Number[] argument);

        void number(Number argument);

        void runnable(Runnable argument);

        void serializable(Serializable argument);
    }

    private static final String SPECIAL_CALLER = TEST_PACKAGE + "InvokeSpecialCaller";

    private static final String SPECIAL_CALLER_SUBCLASS = TEST_PACKAGE + "InvokeSpecialCallerSubclass";

    /**
     * Verifies a call to an {@link ArgumentTypes} method that declares one parameter type and is passed another.
     */
    private void assertInvokeInterfaceArgument(final String name, final Type declared, final Type passed, final boolean accepted)
        throws ClassNotFoundException {
        final String className = TEST_PACKAGE + "InvokeInterfaceCaller";
        final String owner = ArgumentTypes.class.getName();
        final ClassGen classGen = new ClassGen(className, "java.lang.Object", "InvokeInterfaceCaller.java", Const.ACC_PUBLIC | Const.ACC_SUPER, null);
        final InstructionList instructions = new InstructionList();
        instructions.append(InstructionConst.ALOAD_0);
        instructions.append(passed == Type.NULL ? InstructionConst.ACONST_NULL : InstructionConst.ALOAD_1);
        instructions.append(new InstructionFactory(classGen).createInvoke(owner, name, Type.VOID, new Type[] { declared }, Const.INVOKEINTERFACE));
        instructions.append(InstructionConst.RETURN);
        final Type parameter = passed == Type.NULL ? Type.OBJECT : passed;
        assertPass3b(classGen, instructions, new Type[] { new ObjectType(owner), parameter }, accepted);
    }

    /**
     * Verifies {@code Thread.run()} called with invokespecial from a subclass of {@link Thread}.
     */
    private void assertInvokeSpecialObjectref(final Type objectref, final boolean accepted) throws ClassNotFoundException {
        final ClassGen subclass = new ClassGen(SPECIAL_CALLER_SUBCLASS, SPECIAL_CALLER, "InvokeSpecialCallerSubclass.java",
            Const.ACC_PUBLIC | Const.ACC_SUPER, null);
        Repository.addClass(subclass.getJavaClass());
        final ClassGen classGen = new ClassGen(SPECIAL_CALLER, "java.lang.Thread", "InvokeSpecialCaller.java", Const.ACC_PUBLIC | Const.ACC_SUPER, null);
        final InstructionList instructions = new InstructionList();
        instructions.append(objectref == Type.NULL ? InstructionConst.ACONST_NULL : InstructionConst.ALOAD_0);
        instructions.append(new InstructionFactory(classGen).createInvoke("java.lang.Thread", "run", Type.VOID, Type.NO_ARGS, Const.INVOKESPECIAL));
        instructions.append(InstructionConst.RETURN);
        assertPass3b(classGen, instructions, objectref == Type.NULL ? Type.NO_ARGS : new Type[] { objectref }, accepted);
    }

    private void assertInvokeVirtual(final String owner, final String name, final Type returnType, final Type[] argumentTypes,
        final boolean accepted) throws ClassNotFoundException {
        final String className = TEST_PACKAGE + "SignaturePolymorphicCaller";
        final ClassGen classGen = new ClassGen(className, "java.lang.Object", "SignaturePolymorphicCaller.java", Const.ACC_PUBLIC | Const.ACC_SUPER, null);
        final ConstantPoolGen constantPool = classGen.getConstantPool();
        final InstructionFactory factory = new InstructionFactory(classGen);
        final InstructionList instructions = new InstructionList();
        final Type[] parameters = new Type[argumentTypes.length + 1];
        parameters[0] = new ObjectType(owner);
        System.arraycopy(argumentTypes, 0, parameters, 1, argumentTypes.length);
        int slot = 0;
        for (final Type parameter : parameters) {
            instructions.append(InstructionFactory.createLoad(parameter, slot));
            slot += parameter.getSize();
        }
        instructions.append(factory.createInvoke(owner, name, returnType, argumentTypes, Const.INVOKEVIRTUAL));
        instructions.append(InstructionFactory.createReturn(returnType));
        final MethodGen method = new MethodGen(Const.ACC_PUBLIC | Const.ACC_STATIC, returnType, parameters, null, "call", className,
            instructions, constantPool);
        method.setMaxStack();
        method.setMaxLocals();
        classGen.addMethod(method.getMethod());
        Repository.addClass(classGen.getJavaClass());
        VerifierFactory.clear();
        try {
            final Verifier verifier = VerifierFactory.getVerifier(className);
            assertEquals(VerificationResult.VR_OK, verifier.doPass1());
            assertEquals(VerificationResult.VR_OK, verifier.doPass2());
            final VerificationResult result = verifier.doPass3a(0);
            assertEquals(accepted ? VerificationResult.VERIFIED_OK : VerificationResult.VERIFIED_REJECTED, result.getStatus(), result::getMessage);
            if (accepted) {
                assertEquals(VerificationResult.VR_OK, verifier.doPass3b(0));
            }
        } finally {
            instructions.dispose();
            Repository.removeClass(className);
            VerifierFactory.clear();
        }
    }

    /**
     * Adds a static method to the class and asserts that it passes all passes up to 3a, and that pass 3b gives the expected result.
     */
    private void assertPass3b(final ClassGen classGen, final InstructionList instructions, final Type[] parameters, final boolean accepted)
        throws ClassNotFoundException {
        final MethodGen method = new MethodGen(Const.ACC_PUBLIC | Const.ACC_STATIC, Type.VOID, parameters, null, "call", classGen.getClassName(),
            instructions, classGen.getConstantPool());
        method.setMaxStack();
        method.setMaxLocals();
        classGen.addMethod(method.getMethod());
        Repository.addClass(classGen.getJavaClass());
        VerifierFactory.clear();
        final Verifier verifier = VerifierFactory.getVerifier(classGen.getClassName());
        assertEquals(VerificationResult.VR_OK, verifier.doPass1());
        assertEquals(VerificationResult.VR_OK, verifier.doPass2());
        assertEquals(VerificationResult.VR_OK, verifier.doPass3a(0));
        final VerificationResult result = verifier.doPass3b(0);
        if (accepted) {
            assertEquals(VerificationResult.VR_OK, result);
        } else {
            assertEquals(VerificationResult.VERIFIED_REJECTED, result.getStatus());
            assertTrue(result.getMessage().contains("not assignment compatible"), result::getMessage);
        }
    }

    @Test
    void testInvokeInterfaceArrayArgument() throws ClassNotFoundException {
        final Type numbers = new ArrayType("java.lang.Number", 1);
        assertInvokeInterfaceArgument("array", numbers, numbers, true);
        assertInvokeInterfaceArgument("array", numbers, new ArrayType("java.lang.Integer", 1), true);
        assertInvokeInterfaceArgument("array", numbers, Type.NULL, true);
        assertInvokeInterfaceArgument("array", numbers, new ArrayType(Type.STRING, 1), false);
        assertInvokeInterfaceArgument("array", numbers, new ArrayType(Type.INT, 1), false);
        assertInvokeInterfaceArgument("array", numbers, Type.OBJECT, false);
    }

    @Test
    void testInvokeInterfaceClassArgument() throws ClassNotFoundException {
        final Type number = new ObjectType("java.lang.Number");
        assertInvokeInterfaceArgument("number", number, number, true);
        assertInvokeInterfaceArgument("number", number, new ObjectType("java.lang.Integer"), true);
        assertInvokeInterfaceArgument("number", number, Type.NULL, true);
        assertInvokeInterfaceArgument("number", number, Type.STRING, false);
        assertInvokeInterfaceArgument("number", number, Type.OBJECT, false);
        assertInvokeInterfaceArgument("number", number, new ArrayType(number, 1), false);
    }

    /**
     * The verifier treats interfaces like {@link Object}, except that an array only implements {@link Cloneable} and {@link Serializable}.
     */
    @Test
    void testInvokeInterfaceInterfaceArgument() throws ClassNotFoundException {
        final Type runnable = new ObjectType("java.lang.Runnable");
        assertInvokeInterfaceArgument("runnable", runnable, new ObjectType("java.lang.Thread"), true);
        assertInvokeInterfaceArgument("runnable", runnable, Type.STRING, true);
        assertInvokeInterfaceArgument("runnable", runnable, Type.NULL, true);
        assertInvokeInterfaceArgument("runnable", runnable, new ArrayType(Type.INT, 1), false);
        assertInvokeInterfaceArgument("serializable", new ObjectType("java.io.Serializable"), new ArrayType(Type.INT, 1), true);
    }

    @Test
    void testInvokeSpecialObjectref() throws ClassNotFoundException {
        assertInvokeSpecialObjectref(new ObjectType(SPECIAL_CALLER), true);
        assertInvokeSpecialObjectref(new ObjectType(SPECIAL_CALLER_SUBCLASS), true);
        assertInvokeSpecialObjectref(Type.NULL, true);
        assertInvokeSpecialObjectref(new ObjectType("java.lang.Thread"), false);
    }

    @Test
    void testLegalInvokeInterface() throws ClassNotFoundException {
        assertVerifyOK("TestLegalInvokeInterface01", "Verification of invokeinterface on a method defined in a superinterface must pass.");
    }

    @Test
    void testLegalInvokeSpecial() throws ClassNotFoundException {
        assertVerifyOK("TestLegalInvokeSpecial01", "Verification of invokespecial on a method defined in a superclass must pass.");
        assertVerifyOK("TestLegalInvokeSpecial02", "Verification of invokespecial on a method defined in a superclass must pass.");
    }

    @Test
    void testLegalInvokeStatic() throws ClassNotFoundException {
        assertVerifyOK("TestLegalInvokeStatic01", "Verification of invokestatic on a method defined in a superclass must pass.");
    }

    @Test
    void testLegalInvokeVirtual() throws ClassNotFoundException {
        assertVerifyOK("TestLegalInvokeVirtual01", "Verification of invokevirtual on a method defined in a superclass must pass.");
        assertVerifyOK("TestLegalInvokeVirtual02", "Verification of invokevirtual on a method defined in a superinterface must pass.");
    }

    @Test
    void testMethodHandleSignatures() throws ClassNotFoundException {
        for (final String name : new String[] { "invoke", "invokeExact" }) {
            assertInvokeVirtual("java.lang.invoke.MethodHandle", name, Type.OBJECT,
                new Type[] { new ArrayType(Type.BYTE, 1), new ArrayType(Type.OBJECT, 1) }, true);
            assertInvokeVirtual("java.lang.invoke.MethodHandle", name, Type.LONG, new Type[] { Type.LONG, Type.DOUBLE }, true);
            assertInvokeVirtual("java.lang.invoke.MethodHandle", name, Type.VOID, Type.NO_ARGS, true);
        }
    }

    @Test
    void testOrdinaryMethodSignatures() throws ClassNotFoundException {
        assertInvokeVirtual("java.lang.invoke.MethodHandle", "invokeWithArguments", Type.OBJECT, new Type[] { Type.INT }, false);
        assertInvokeVirtual("java.lang.invoke.MethodHandle", "missingMethod", Type.OBJECT, Type.NO_ARGS, false);
        assertInvokeVirtual("java.lang.Object", "toString", Type.INT, Type.NO_ARGS, false);
    }

    @Test
    @DisabledForJreRange(max = JRE.JAVA_8)
    void testVarHandleSignatures() throws ClassNotFoundException {
        assertInvokeVirtual("java.lang.invoke.VarHandle", "get", Type.INT, new Type[] { Type.OBJECT }, true);
        assertInvokeVirtual("java.lang.invoke.VarHandle", "set", Type.VOID, new Type[] { Type.OBJECT, Type.INT }, true);
        assertInvokeVirtual("java.lang.invoke.VarHandle", "compareAndSet", Type.BOOLEAN, new Type[] { Type.OBJECT, Type.INT, Type.INT }, true);
        assertInvokeVirtual("java.lang.invoke.VarHandle", "toString", Type.INT, Type.NO_ARGS, false);
    }
}
