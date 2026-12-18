/*
 * Copyright 2026 Telefonaktiebolaget LM Ericsson
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.ericsson.bss.cassandra.ecaudit.entry.suppressor;

import java.nio.ByteBuffer;
import java.util.Optional;

import org.junit.Test;

import org.apache.cassandra.cql3.ColumnSpecification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.mock;

/**
 * Tests the {@link SuppressLargeValues} class.
 */
public class TestSuppressLargeValues
{
    private static final ColumnSpecification ANY_COLUMN = mock(ColumnSpecification.class);

    @Test
    public void testValueLargerThanLimitIsSuppressedWithItsSize()
    {
        SuppressLargeValues suppressor = new SuppressLargeValues(4);

        Optional<String> result = suppressor.suppress(ANY_COLUMN, bufferOfSize(10));

        assertThat(result).contains("<10 bytes>");
    }

    @Test
    public void testValueAtLimitIsNotSuppressed()
    {
        SuppressLargeValues suppressor = new SuppressLargeValues(4);

        Optional<String> result = suppressor.suppress(ANY_COLUMN, bufferOfSize(4));

        assertThat(result).isEmpty();
    }

    @Test
    public void testValueBelowLimitIsNotSuppressed()
    {
        SuppressLargeValues suppressor = new SuppressLargeValues(4);

        Optional<String> result = suppressor.suppress(ANY_COLUMN, bufferOfSize(3));

        assertThat(result).isEmpty();
    }

    @Test
    public void testNullValueIsNotSuppressed()
    {
        SuppressLargeValues suppressor = new SuppressLargeValues(4);

        Optional<String> result = suppressor.suppress(ANY_COLUMN, null);

        assertThat(result).isEmpty();
    }

    @Test
    public void testZeroLimitSuppressesAnyNonEmptyValue()
    {
        SuppressLargeValues suppressor = new SuppressLargeValues(0);

        assertThat(suppressor.suppress(ANY_COLUMN, bufferOfSize(1))).contains("<1 bytes>");
        assertThat(suppressor.suppress(ANY_COLUMN, bufferOfSize(0))).isEmpty();
    }

    @Test
    public void testNegativeLimitIsRejected()
    {
        assertThatIllegalArgumentException().isThrownBy(() -> new SuppressLargeValues(-1));
    }

    private static ByteBuffer bufferOfSize(int size)
    {
        return ByteBuffer.wrap(new byte[size]);
    }
}
