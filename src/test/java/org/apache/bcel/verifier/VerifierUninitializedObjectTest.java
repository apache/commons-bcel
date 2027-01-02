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

import org.apache.bcel.Const;
import org.apache.bcel.Repository;
import org.apache.bcel.generic.ArrayType;
import org.apache.bcel.generic.ClassGen;
import org.apache.bcel.generic.InstructionConst;
import org.apache.bcel.generic.InstructionFactory;
import org.apache.bcel.generic.InstructionList;
import org.apache.bcel.generic.MethodGen;
import org.apache.bcel.generic.Type;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Tests the reference operands of {@code aastore}, {@code checkcast}, and {@code instanceof} in Pass 3b.
 */
class VerifierUninitializedObjectTest extends AbstractVerifierTest {

    /**
     * The reference placed on top of the operand stack immediately before the instruction under test.
     */
    private enum Operand {
        INITIALIZED, NULL, UNINITIALIZED
    }

    /**
     * Generates a method that uses the result of {@code new} before or after invoking the constructor, or uses {@code aconst_null}.
     * Checks that passes 1, 2, and 3a succeed and that only the uninitialized reference fails Pass 3b.
     */
    private static void assertOperand(final short opcode, final Operand operand) {
        final String className = TEST_PACKAGE + "UninitializedObject";
        final ClassGen caller = new ClassGen(className, "java.lang.Object", null, Const.ACC_PUBLIC | Const.ACC_SUPER, null);
        caller.setMajor(Const.MAJOR_1_8);
        caller.setMinor(Const.MINOR_1_8);
        final InstructionFactory factory = new InstructionFactory(caller);
        final InstructionList instructions = new InstructionList();
        final Type[] parameters;
        if (opcode == Const.AASTORE) {
            parameters = new Type[] { new ArrayType(Type.OBJECT, 1) };
            instructions.append(InstructionConst.ALOAD_0);
            instructions.append(InstructionConst.ICONST_0);
        } else {
            parameters = Type.NO_ARGS;
        }
        if (operand == Operand.NULL) {
            instructions.append(InstructionConst.ACONST_NULL);
        } else {
            instructions.append(factory.createNew(Type.OBJECT));
            if (operand == Operand.INITIALIZED) {
                instructions.append(InstructionConst.DUP);
                instructions.append(factory.createInvoke("java.lang.Object", Const.CONSTRUCTOR_NAME, Type.VOID, Type.NO_ARGS, Const.INVOKESPECIAL));
            }
        }
        switch (opcode) {
        case Const.AASTORE:
            instructions.append(InstructionConst.AASTORE);
            break;
        case Const.CHECKCAST:
            instructions.append(factory.createCheckCast(Type.OBJECT));
            instructions.append(InstructionConst.POP);
            break;
        case Const.INSTANCEOF:
            instructions.append(factory.createInstanceOf(Type.OBJECT));
            instructions.append(InstructionConst.POP);
            break;
        default:
            throw new IllegalArgumentException(Const.getOpcodeName(opcode));
        }
        instructions.append(InstructionConst.RETURN);
        final MethodGen method = new MethodGen(Const.ACC_PUBLIC | Const.ACC_STATIC, Type.VOID, parameters, null, "test", className, instructions,
            caller.getConstantPool());
        method.setMaxStack();
        method.setMaxLocals();
        caller.addMethod(method.getMethod());
        instructions.dispose();
        Repository.addClass(caller.getJavaClass());
        final Verifier verifier = VerifierFactory.getVerifier(className);
        assertEquals(VerificationResult.VR_OK, verifier.doPass1());
        assertEquals(VerificationResult.VR_OK, verifier.doPass2());
        assertEquals(VerificationResult.VR_OK, verifier.doPass3a(0));
        final VerificationResult result = verifier.doPass3b(0);
        if (operand == Operand.UNINITIALIZED) {
            assertEquals(VerificationResult.VERIFIED_REJECTED, result.getStatus(), result::getMessage);
            assertTrue(result.getMessage().contains("Working on an uninitialized object"), result::getMessage);
        } else {
            assertEquals(VerificationResult.VR_OK, result);
        }
    }

    /**
     * Tests that storing a value at index zero of an {@code Object[]} accepts an initialized object or {@code null} and rejects an uninitialized object.
     *
     * @param operand The value to store.
     */
    @ParameterizedTest
    @EnumSource(Operand.class)
    void testAASTORE(final Operand operand) {
        assertOperand(Const.AASTORE, operand);
    }

    /**
     * Tests that a cast to {@link Object} accepts an initialized object or {@code null} and rejects an uninitialized object.
     *
     * @param operand The reference to cast.
     */
    @ParameterizedTest
    @EnumSource(Operand.class)
    void testCHECKCAST(final Operand operand) {
        assertOperand(Const.CHECKCAST, operand);
    }

    /**
     * Tests that {@code instanceof} with target type {@link Object} accepts an initialized object or {@code null} and rejects an uninitialized object.
     *
     * @param operand The reference to test.
     */
    @ParameterizedTest
    @EnumSource(Operand.class)
    void testINSTANCEOF(final Operand operand) {
        assertOperand(Const.INSTANCEOF, operand);
    }
}
