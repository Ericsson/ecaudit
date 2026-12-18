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

import org.apache.cassandra.cql3.ColumnSpecification;

/**
 * Suppresses bound values whose serialized size exceeds a configured limit.
 *
 * The size is taken from the raw {@link ByteBuffer}, so it is checked before the value is extracted and escaped.
 * A suppressed value is represented as {@code <N bytes>}, where N is the actual size of the value. Values at or below
 * the limit, and null values, are not suppressed.
 */
public class SuppressLargeValues implements BoundValueSuppressor
{
    private final int sizeLimit;

    public SuppressLargeValues(int sizeLimit)
    {
        if (sizeLimit < 0)
        {
            throw new IllegalArgumentException("Bound value size limit must not be negative, was " + sizeLimit);
        }
        this.sizeLimit = sizeLimit;
    }

    @Override
    public Optional<String> suppress(ColumnSpecification column, ByteBuffer value)
    {
        if (value == null || value.remaining() <= sizeLimit)
        {
            return Optional.empty();
        }

        return Optional.of("<" + value.remaining() + " bytes>");
    }
}
