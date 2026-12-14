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
package com.ericsson.bss.cassandra.ecaudit.entry.factory;

import org.junit.Test;

import com.ericsson.bss.cassandra.ecaudit.entry.AuditEntry;
import org.apache.cassandra.auth.DataResource;
import org.apache.cassandra.auth.Permission;
import org.apache.cassandra.cql3.CQLStatement;
import org.apache.cassandra.cql3.statements.TransactionStatement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Tests the {@link AuditEntryBuilderFactory} class.
 */
public class TestAuditEntryBuilderFactory
{
    private final AuditEntryBuilderFactory factory = new AuditEntryBuilderFactory();

    @Test
    public void preparedTransactionIsAuditedAsReadAndWriteOnRootDataResource()
    {
        CQLStatement statement = mock(TransactionStatement.class);

        AuditEntry entry = factory.createEntryBuilder(statement).build();

        assertThat(entry.getPermissions()).containsExactlyInAnyOrder(Permission.SELECT, Permission.MODIFY);
        assertThat(entry.getResource()).isEqualTo(DataResource.root());
        assertThat(entry.hasKnownOperation()).isTrue();
    }

    @Test
    public void parsedTransactionIsAuditedAsReadAndWriteOnRootDataResource()
    {
        CQLStatement.Raw statement = mock(TransactionStatement.Parsed.class);

        AuditEntry entry = factory.createEntryBuilder(statement).build();

        assertThat(entry.getPermissions()).containsExactlyInAnyOrder(Permission.SELECT, Permission.MODIFY);
        assertThat(entry.getResource()).isEqualTo(DataResource.root());
        assertThat(entry.hasKnownOperation()).isTrue();
    }

    @Test
    public void transactionIsAuditedLikeABatch()
    {
        AuditEntry batchEntry = factory.createBatchEntryBuilder().build();

        AuditEntry transactionEntry = factory.createEntryBuilder(mock(TransactionStatement.class)).build();

        assertThat(transactionEntry.getPermissions()).isEqualTo(batchEntry.getPermissions());
        assertThat(transactionEntry.getResource()).isEqualTo(batchEntry.getResource());
    }
}
