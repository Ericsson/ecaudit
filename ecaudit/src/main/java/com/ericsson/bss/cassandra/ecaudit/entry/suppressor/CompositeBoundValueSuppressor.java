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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.apache.cassandra.cql3.ColumnSpecification;

/**
 * Applies several bound value suppressors in configuration order.
 *
 * The first suppressor that returns a replacement wins. If none of the suppressors returns a replacement, the
 * value is rendered as usual.
 */
public class CompositeBoundValueSuppressor implements BoundValueSuppressor
{
    private final List<BoundValueSuppressor> suppressors;

    public CompositeBoundValueSuppressor(List<BoundValueSuppressor> suppressors)
    {
        if (suppressors == null || suppressors.isEmpty())
        {
            throw new IllegalArgumentException("At least one bound value suppressor must be configured");
        }
        this.suppressors = Collections.unmodifiableList(new ArrayList<>(suppressors));
    }

    @Override
    public Optional<String> suppress(ColumnSpecification column, ByteBuffer value)
    {
        for (BoundValueSuppressor suppressor : suppressors)
        {
            Optional<String> suppressed = suppressor.suppress(column, value);
            if (suppressed.isPresent())
            {
                return suppressed;
            }
        }
        return Optional.empty();
    }

    public List<BoundValueSuppressor> getSuppressors()
    {
        return suppressors;
    }
}
