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

package org.apache.bcel.generic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collection;
import java.util.List;

import org.apache.bcel.verifier.structurals.UninitializedObjectType;
import org.junit.jupiter.api.Test;

/**
 * Tests reference type checks when a class is unavailable to the repository.
 */
class ReferenceTypeTest {

    private static final ObjectType UNRESOLVED = ObjectType.getInstance(ReferenceTypeTest.class.getName() + "$Missing");

    /**
     * Tests assigning an array to {@link Object} and to {@code Object[]} without resolving its component class.
     *
     * @throws ClassNotFoundException if the check attempts to load the component class.
     */
    @Test
    void testArrayAssignmentToObject() throws ClassNotFoundException {
        final ArrayType array = new ArrayType(UNRESOLVED, 1);
        assertTrue(array.isAssignmentCompatibleWith(Type.OBJECT));
        assertTrue(array.isAssignmentCompatibleWith(new ArrayType(Type.OBJECT, 1)));
    }

    /**
     * Tests merging two-dimensional reference arrays without resolving the missing basic type or losing a dimension.
     *
     * @throws ClassNotFoundException if the merge attempts to load the missing class.
     */
    @Test
    void testArrayMergeWithObjectArray() throws ClassNotFoundException {
        final ArrayType objects = new ArrayType(Type.OBJECT, 2);
        assertEquals(objects, new ArrayType(UNRESOLVED, 2).getFirstCommonSuperclass(objects));
    }

    /**
     * Tests that assignment to {@link Object} excludes uninitialized references and does not imply assignment in the reverse direction.
     *
     * @throws ClassNotFoundException if a required class cannot be found.
     */
    @Test
    void testAssignmentRestrictions() throws ClassNotFoundException {
        assertFalse(new UninitializedObjectType(Type.STRING).isAssignmentCompatibleWith(Type.OBJECT));
        assertFalse(Type.OBJECT.isAssignmentCompatibleWith(Type.STRING));
    }

    /**
     * Tests assigning {@code null} and a reference of an unresolved type to a separately constructed {@link Object} type.
     *
     * @throws ClassNotFoundException if the check attempts to load the source class.
     */
    @Test
    void testAssignmentToObject() throws ClassNotFoundException {
        final ObjectType object = ObjectType.getInstance(Object.class.getName());
        assertTrue(Type.NULL.isAssignmentCompatibleWith(object));
        assertTrue(UNRESOLVED.isAssignmentCompatibleWith(object));
    }

    /**
     * Tests the castability check used for returning a value of an unresolved type as {@link Object}.
     *
     * @throws ClassNotFoundException if the check attempts to load the source class.
     */
    @Test
    void testCastToObject() throws ClassNotFoundException {
        assertTrue(UNRESOLVED.isCastableTo(Type.OBJECT));
    }

    /**
     * Tests assigning an interface to {@link Object}, a superinterface, and an unrelated class.
     *
     * @throws ClassNotFoundException if a required class or interface cannot be found.
     */
    @Test
    void testInterfaceAssignment() throws ClassNotFoundException {
        final ObjectType list = ObjectType.getInstance(List.class.getName());
        assertTrue(list.isAssignmentCompatibleWith(Type.OBJECT));
        assertTrue(list.isAssignmentCompatibleWith(ObjectType.getInstance(Collection.class.getName())));
        assertFalse(list.isAssignmentCompatibleWith(Type.STRING));
    }

    /**
     * Tests that merging an unresolved type with a separately constructed {@link Object} type yields {@link Object} in both operand orders.
     *
     * @throws ClassNotFoundException if the merge attempts to load the missing class.
     */
    @Test
    void testMergeWithObject() throws ClassNotFoundException {
        final ObjectType object = ObjectType.getInstance(Object.class.getName());
        assertEquals(Type.OBJECT, UNRESOLVED.getFirstCommonSuperclass(object));
        assertEquals(Type.OBJECT, object.getFirstCommonSuperclass(UNRESOLVED));
    }

    /**
     * Tests that assignment to and merging with {@link String} still require the missing class.
     */
    @Test
    void testSpecificTypeRequiresResolution() {
        assertThrows(ClassNotFoundException.class, () -> UNRESOLVED.isAssignmentCompatibleWith(Type.STRING));
        assertThrows(ClassNotFoundException.class, () -> UNRESOLVED.getFirstCommonSuperclass(Type.STRING));
    }
}
