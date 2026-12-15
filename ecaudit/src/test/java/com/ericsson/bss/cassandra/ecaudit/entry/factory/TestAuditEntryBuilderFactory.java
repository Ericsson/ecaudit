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

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

import org.junit.Test;

import com.ericsson.bss.cassandra.ecaudit.entry.AuditEntry;
import com.ericsson.bss.cassandra.ecaudit.entry.ResourceAccess;
import org.apache.cassandra.auth.DataResource;
import org.apache.cassandra.auth.Permission;
import org.apache.cassandra.cql3.CQLStatement;
import org.apache.cassandra.cql3.statements.ModificationStatement;
import org.apache.cassandra.cql3.statements.SelectStatement;
import org.apache.cassandra.cql3.statements.TransactionStatement;
import org.apache.cassandra.cql3.statements.TruncateStatement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests the {@link AuditEntryBuilderFactory} class.
 */
public class TestAuditEntryBuilderFactory
{
    private final AuditEntryBuilderFactory factory = new AuditEntryBuilderFactory();

    @Test
    public void parsedTransactionIsAuditedAsReadAndWriteOnRootDataResource()
    {
        CQLStatement.Raw statement = mock(TransactionStatement.Parsed.class);

        AuditEntry entry = factory.createEntryBuilder(statement).build();

        assertThat(entry.getPermissions()).containsExactlyInAnyOrder(Permission.SELECT, Permission.MODIFY);
        assertThat(entry.getResource()).isEqualTo(DataResource.root());
        assertThat(entry.getAccesses()).containsExactly(new ResourceAccess(DataResource.root(), entry.getPermissions()));
        assertThat(entry.hasKnownOperation()).isTrue();
    }

    @Test
    public void transactionWithoutStatementsIsAuditedLikeABatch()
    {
        AuditEntry batchEntry = factory.createBatchEntryBuilder().build();

        AuditEntry transactionEntry = factory.createEntryBuilder(givenTransaction()).build();

        assertThat(transactionEntry.getPermissions()).isEqualTo(batchEntry.getPermissions());
        assertThat(transactionEntry.getResource()).isEqualTo(batchEntry.getResource());
        assertThat(transactionEntry.getAccesses()).hasSize(1);
        assertThat(transactionEntry.hasKnownOperation()).isTrue();
    }

    @Test
    public void readOnlyTransactionRequiresSelectOnEachTable()
    {
        TransactionStatement transaction = givenTransaction(givenSelect("ks", "tbl1"), givenSelect("ks", "tbl2"));

        AuditEntry entry = factory.createEntryBuilder(transaction).build();

        assertThat(entry.getAccesses()).containsExactly(access("ks", "tbl1", Permission.SELECT),
                                                        access("ks", "tbl2", Permission.SELECT));
    }

    @Test
    public void writingTransactionRequiresSelectAndModifyOnRespectiveTables()
    {
        TransactionStatement transaction = givenTransaction(givenSelect("ks", "tbl1"), givenModification("ks2", "tbl2"));

        AuditEntry entry = factory.createEntryBuilder(transaction).build();

        assertThat(entry.getAccesses()).containsExactly(access("ks", "tbl1", Permission.SELECT),
                                                        access("ks2", "tbl2", Permission.MODIFY));
    }

    @Test
    public void tableBothReadAndWrittenIsOneAccessWithBothPermissions()
    {
        TransactionStatement transaction = givenTransaction(givenSelect("ks", "tbl"),
                                                            givenModification("ks", "tbl"),
                                                            givenModification("ks", "tbl"));

        AuditEntry entry = factory.createEntryBuilder(transaction).build();

        assertThat(entry.getAccesses()).containsExactly(access("ks", "tbl", Permission.SELECT, Permission.MODIFY));
    }

    @Test
    public void repeatedReadsOfOneTableAreOneSelectAccess()
    {
        TransactionStatement transaction = givenTransaction(givenSelect("ks", "tbl"), givenSelect("ks", "tbl"), givenSelect("ks", "tbl"));

        AuditEntry entry = factory.createEntryBuilder(transaction).build();

        assertThat(entry.getAccesses()).containsExactly(access("ks", "tbl", Permission.SELECT));
    }

    @Test
    public void accessesAreMergedPerTableAndKeepTheOrderOfFirstUse()
    {
        // LET selects, followed by the returning select and the updates, as returned by TransactionStatement.getStatements()
        TransactionStatement transaction = givenTransaction(givenSelect("ks", "tbl1"),
                                                            givenSelect("ks", "tbl2"),
                                                            givenSelect("ks", "tbl1"),
                                                            givenSelect("ks", "tbl3"),
                                                            givenModification("ks", "tbl3"),
                                                            givenModification("ks", "tbl4"));

        AuditEntry entry = factory.createEntryBuilder(transaction).build();

        assertThat(entry.getAccesses()).containsExactly(access("ks", "tbl1", Permission.SELECT),
                                                        access("ks", "tbl2", Permission.SELECT),
                                                        access("ks", "tbl3", Permission.SELECT, Permission.MODIFY),
                                                        access("ks", "tbl4", Permission.MODIFY));
    }

    @Test
    public void sameTableNameInDifferentKeyspacesAreSeparateAccesses()
    {
        TransactionStatement transaction = givenTransaction(givenSelect("ks1", "tbl"), givenSelect("ks2", "tbl"));

        AuditEntry entry = factory.createEntryBuilder(transaction).build();

        assertThat(entry.getAccesses()).containsExactly(access("ks1", "tbl", Permission.SELECT),
                                                        access("ks2", "tbl", Permission.SELECT));
    }

    @Test
    public void transactionStillHasSummaryOfPermissionsAndResource()
    {
        TransactionStatement transaction = givenTransaction(givenSelect("ks", "tbl"));

        AuditEntry entry = factory.createEntryBuilder(transaction).build();

        assertThat(entry.getPermissions()).containsExactlyInAnyOrder(Permission.SELECT, Permission.MODIFY);
        assertThat(entry.getResource()).isEqualTo(DataResource.root());
        assertThat(entry.hasKnownOperation()).isTrue();
    }

    @Test
    public void transactionWithUnrecognizedStatementIsAuditedAsAWhole()
    {
        TransactionStatement transaction = givenTransaction(givenSelect("ks", "tbl"), mock(TruncateStatement.class));

        AuditEntry entry = factory.createEntryBuilder(transaction).build();

        assertThat(entry.getAccesses()).containsExactly(new ResourceAccess(DataResource.root(), entry.getPermissions()));
        assertThat(entry.getPermissions()).containsExactlyInAnyOrder(Permission.SELECT, Permission.MODIFY);
    }

    private static TransactionStatement givenTransaction(CQLStatement... statements)
    {
        TransactionStatement transaction = mock(TransactionStatement.class);
        when(transaction.getStatements()).thenReturn(statements.length == 0 ? Collections.emptyList() : Arrays.asList(statements));
        return transaction;
    }

    private static SelectStatement givenSelect(String keyspace, String table)
    {
        SelectStatement select = mock(SelectStatement.class);
        when(select.keyspace()).thenReturn(keyspace);
        when(select.table()).thenReturn(table);
        return select;
    }

    private static ModificationStatement givenModification(String keyspace, String table)
    {
        ModificationStatement modification = mock(ModificationStatement.class);
        when(modification.keyspace()).thenReturn(keyspace);
        when(modification.table()).thenReturn(table);
        return modification;
    }

    private static ResourceAccess access(String keyspace, String table, Permission... permissions)
    {
        return new ResourceAccess(DataResource.table(keyspace, table), new HashSet<>(Arrays.asList(permissions)));
    }
}
