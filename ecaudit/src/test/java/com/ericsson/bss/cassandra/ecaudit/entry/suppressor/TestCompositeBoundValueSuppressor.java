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
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;

import org.junit.Test;

import org.apache.cassandra.cql3.ColumnSpecification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.mock;

public class TestCompositeBoundValueSuppressor
{
    private static final ColumnSpecification ANY_COLUMN = mock(ColumnSpecification.class);

    @Test
    public void testFirstSuppressorThatMatchesWins()
    {
        CompositeBoundValueSuppressor suppressor = new CompositeBoundValueSuppressor(Arrays.asList(
                (column, value) -> Optional.of("<first>"),
                (column, value) -> Optional.of("<second>")));

        assertThat(suppressor.suppress(ANY_COLUMN, ByteBuffer.allocate(1))).contains("<first>");
    }

    @Test
    public void testValueSuppressedBySecondSuppressorOnly()
    {
        CompositeBoundValueSuppressor suppressor = new CompositeBoundValueSuppressor(Arrays.asList(
                new SuppressNothing(),
                new SuppressLargeValues(4)));

        assertThat(suppressor.suppress(ANY_COLUMN, ByteBuffer.allocate(10))).contains("<10 bytes>");
        assertThat(suppressor.suppress(ANY_COLUMN, ByteBuffer.allocate(4))).isEmpty();
    }

    @Test
    public void testNullValueIsNotSuppressedBySizeSuppressor()
    {
        CompositeBoundValueSuppressor suppressor = new CompositeBoundValueSuppressor(Arrays.asList(
                new SuppressNothing(),
                new SuppressLargeValues(0)));

        assertThat(suppressor.suppress(ANY_COLUMN, null)).isEmpty();
    }

    @Test
    public void testEmptySuppressorListIsRejected()
    {
        assertThatIllegalArgumentException()
        .isThrownBy(() -> new CompositeBoundValueSuppressor(Collections.emptyList()));
    }
}
