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
import org.apache.bcel.generic.ObjectType;
import org.apache.bcel.generic.Type;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests that the result of {@code new} can't be used as an operand before its constructor was called.
 */
class VerifierUninitializedObjectTest extends AbstractVerifierTest {

    private VerificationResult doPass3b(final short opcode, final boolean initialized) throws ClassNotFoundException {
        final String className = TEST_PACKAGE + "UninitializedObject";
        final ObjectType type = new ObjectType("java.lang.Thread");
        final ClassGen classGen = new ClassGen(className, "java.lang.Object", "UninitializedObject.java", Const.ACC_PUBLIC | Const.ACC_SUPER, null);
        final InstructionFactory factory = new InstructionFactory(classGen);
        final InstructionList instructions = new InstructionList();
        if (opcode == Const.AASTORE) {
            instructions.append(InstructionConst.ALOAD_0);
            instructions.append(InstructionConst.ICONST_0);
        }
        instructions.append(factory.createNew(type));
        if (initialized) {
            instructions.append(InstructionConst.DUP);
            instructions.append(factory.createInvoke(type.getClassName(), Const.CONSTRUCTOR_NAME, Type.VOID, Type.NO_ARGS, Const.INVOKESPECIAL));
        }
        switch (opcode) {
        case Const.AASTORE:
            instructions.append(InstructionConst.AASTORE);
            break;
        case Const.CHECKCAST:
            instructions.append(factory.createCheckCast(type));
            instructions.append(InstructionConst.POP);
            break;
        case Const.INSTANCEOF:
            instructions.append(factory.createInstanceOf(type));
            instructions.append(InstructionConst.POP);
            break;
        default:
            throw new IllegalArgumentException(Const.getOpcodeName(opcode));
        }
        instructions.append(InstructionConst.RETURN);
        final MethodGen method = new MethodGen(Const.ACC_PUBLIC | Const.ACC_STATIC, Type.VOID, new Type[] { new ArrayType(Type.OBJECT, 1) }, null, "test",
            className, instructions, classGen.getConstantPool());
        method.setMaxStack();
        method.setMaxLocals();
        classGen.addMethod(method.getMethod());
        Repository.addClass(classGen.getJavaClass());
        final Verifier verifier = VerifierFactory.getVerifier(className);
        assertEquals(VerificationResult.VR_OK, verifier.doPass1());
        assertEquals(VerificationResult.VR_OK, verifier.doPass2());
        assertEquals(VerificationResult.VR_OK, verifier.doPass3a(0));
        return verifier.doPass3b(0);
    }

    @ParameterizedTest
    @ValueSource(shorts = { Const.AASTORE, Const.CHECKCAST, Const.INSTANCEOF })
    void testInitializedOperand(final short opcode) throws ClassNotFoundException {
        assertEquals(VerificationResult.VR_OK, doPass3b(opcode, true));
    }

    @ParameterizedTest
    @ValueSource(shorts = { Const.AASTORE, Const.CHECKCAST, Const.INSTANCEOF })
    void testUninitializedOperand(final short opcode) throws ClassNotFoundException {
        final VerificationResult result = doPass3b(opcode, false);
        assertEquals(VerificationResult.VERIFIED_REJECTED, result.getStatus());
        assertTrue(result.getMessage().contains("Working on an uninitialized object"), result::getMessage);
    }
}
