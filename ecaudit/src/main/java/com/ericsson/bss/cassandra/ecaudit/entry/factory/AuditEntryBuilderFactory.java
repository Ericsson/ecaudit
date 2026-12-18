/*
 * Copyright 2018 Telefonaktiebolaget LM Ericsson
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.reflect.FieldUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.ericsson.bss.cassandra.ecaudit.auth.ConnectionResource;
import com.ericsson.bss.cassandra.ecaudit.entry.AuditEntry;
import com.ericsson.bss.cassandra.ecaudit.entry.AuditEntry.Builder;
import com.ericsson.bss.cassandra.ecaudit.entry.ResourceAccess;
import com.ericsson.bss.cassandra.ecaudit.facade.CassandraAuditException;

import org.apache.cassandra.auth.DataResource;
import org.apache.cassandra.auth.IResource;
import org.apache.cassandra.auth.Permission;
import org.apache.cassandra.auth.RoleResource;
import org.apache.cassandra.cql3.CQLStatement;
import org.apache.cassandra.cql3.CQLStatement.Raw;
import org.apache.cassandra.cql3.QualifiedName;
import org.apache.cassandra.cql3.QueryProcessor;
import org.apache.cassandra.cql3.UTName;
import org.apache.cassandra.cql3.statements.AlterRoleStatement;
import org.apache.cassandra.cql3.statements.AuthenticationStatement;
import org.apache.cassandra.cql3.statements.AuthorizationStatement;
import org.apache.cassandra.cql3.statements.BatchStatement;
import org.apache.cassandra.cql3.statements.CreateRoleStatement;
import org.apache.cassandra.cql3.statements.DescribeStatement;
import org.apache.cassandra.cql3.statements.DropRoleStatement;
import org.apache.cassandra.cql3.statements.ListPermissionsStatement;
import org.apache.cassandra.cql3.statements.ListRolesStatement;
import org.apache.cassandra.cql3.statements.ListSuperUsersStatement;
import org.apache.cassandra.cql3.statements.ModificationStatement;
import org.apache.cassandra.cql3.statements.PermissionsManagementStatement;
import org.apache.cassandra.cql3.statements.QualifiedStatement;
import org.apache.cassandra.cql3.statements.RoleManagementStatement;
import org.apache.cassandra.cql3.statements.SelectStatement;
import org.apache.cassandra.cql3.statements.TransactionStatement;
import org.apache.cassandra.cql3.statements.TruncateStatement;
import org.apache.cassandra.cql3.statements.UseStatement;
import org.apache.cassandra.cql3.statements.schema.AlterKeyspaceStatement;
import org.apache.cassandra.cql3.statements.schema.AlterTableStatement;
import org.apache.cassandra.cql3.statements.schema.AlterTypeStatement;
import org.apache.cassandra.cql3.statements.schema.AlterViewStatement;
import org.apache.cassandra.cql3.statements.schema.CommentOnColumnStatement;
import org.apache.cassandra.cql3.statements.schema.CommentOnKeyspaceStatement;
import org.apache.cassandra.cql3.statements.schema.CommentOnTableStatement;
import org.apache.cassandra.cql3.statements.schema.CommentOnUserTypeFieldStatement;
import org.apache.cassandra.cql3.statements.schema.CommentOnUserTypeStatement;
import org.apache.cassandra.cql3.statements.schema.CopyTableStatement;
import org.apache.cassandra.cql3.statements.schema.CreateAggregateStatement;
import org.apache.cassandra.cql3.statements.schema.CreateFunctionStatement;
import org.apache.cassandra.cql3.statements.schema.CreateIndexStatement;
import org.apache.cassandra.cql3.statements.schema.CreateKeyspaceStatement;
import org.apache.cassandra.cql3.statements.schema.CreateTableStatement;
import org.apache.cassandra.cql3.statements.schema.CreateTriggerStatement;
import org.apache.cassandra.cql3.statements.schema.CreateTypeStatement;
import org.apache.cassandra.cql3.statements.schema.CreateViewStatement;
import org.apache.cassandra.cql3.statements.schema.DropAggregateStatement;
import org.apache.cassandra.cql3.statements.schema.DropFunctionStatement;
import org.apache.cassandra.cql3.statements.schema.DropIndexStatement;
import org.apache.cassandra.cql3.statements.schema.DropKeyspaceStatement;
import org.apache.cassandra.cql3.statements.schema.DropTableStatement;
import org.apache.cassandra.cql3.statements.schema.DropTriggerStatement;
import org.apache.cassandra.cql3.statements.schema.DropTypeStatement;
import org.apache.cassandra.cql3.statements.schema.DropViewStatement;
import org.apache.cassandra.cql3.statements.schema.SchemaDescriptionStatement;
import org.apache.cassandra.cql3.statements.schema.SecurityLabelOnColumnStatement;
import org.apache.cassandra.cql3.statements.schema.SecurityLabelOnKeyspaceStatement;
import org.apache.cassandra.cql3.statements.schema.SecurityLabelOnTableStatement;
import org.apache.cassandra.cql3.statements.schema.SecurityLabelOnUserTypeFieldStatement;
import org.apache.cassandra.cql3.statements.schema.SecurityLabelOnUserTypeStatement;
import org.apache.cassandra.exceptions.InvalidRequestException;
import org.apache.cassandra.service.ClientState;

@SuppressWarnings("PMD")
public class AuditEntryBuilderFactory
{
    private static final String KEYSPACE_NAME = "keyspaceName";
    private static final String NAME = "name";
    private static final String TABLE_NAME = "tableName";
    private static final String TYPE_NAME = "typeName";
    private static final String NEW_NAME = "newName";

    private static final Logger LOG = LoggerFactory.getLogger(AuditEntryBuilderFactory.class);

    // This list of predefined and immutable permission sets are injected to the audit entries
    // created in this factory. They should stay immutable since the {@link AuditEntry} type and its builder
    // doesn't make copies of the sets.
    private static final Set<Permission> ALL_PERMISSIONS = Permission.ALL;
    private static final Set<Permission> USE_PERMISSIONS = immutableEnumSet(Permission.CREATE,
                                                                            Permission.ALTER,
                                                                            Permission.DROP,
                                                                            Permission.SELECT,
                                                                            Permission.MODIFY,
                                                                            Permission.AUTHORIZE);
    private static final Set<Permission> SELECT_PERMISSIONS = immutableEnumSet(Permission.SELECT);
    private static final Set<Permission> MODIFY_PERMISSIONS = immutableEnumSet(Permission.MODIFY);
    private static final Set<Permission> CAS_PERMISSIONS = immutableEnumSet(Permission.SELECT,
                                                                            Permission.MODIFY);
    private static final Set<Permission> EXECUTE_PERMISSIONS = immutableEnumSet(Permission.EXECUTE);
    private static final Set<Permission> CREATE_PERMISSIONS = immutableEnumSet(Permission.CREATE);
    private static final Set<Permission> COPY_TABLE_PERMISSIONS = immutableEnumSet(Permission.CREATE,
                                                                                   Permission.SELECT);
    private static final Set<Permission> ALTER_PERMISSIONS = immutableEnumSet(Permission.ALTER);
    private static final Set<Permission> DROP_PERMISSIONS = immutableEnumSet(Permission.DROP);
    private static final Set<Permission> DESCRIBE_PERMISSIONS = immutableEnumSet(Permission.DESCRIBE);
    private static final Set<Permission> AUTHORIZE_PERMISSIONS = immutableEnumSet(Permission.AUTHORIZE);

    private final StatementResourceAdapter statementResourceAdapter = new StatementResourceAdapter();

    public Builder createAuthenticationEntryBuilder()
    {
        return AuditEntry.newBuilder()
                         .permissions(EXECUTE_PERMISSIONS)
                         .resource(ConnectionResource.root());
    }

    public Builder createEntryBuilder(String operation, ClientState state)
    {
        try
        {
            return createEntryBuilderForUnpreparedStatement(operation, state);
        }
        catch (RuntimeException e)
        {
            LOG.debug("Failed to parse or prepare statement - assuming default permissions and resources", e);
            return createDefaultEntryBuilder().knownOperation(false);
        }
    }

    private Builder createEntryBuilderForUnpreparedStatement(String operation, ClientState state)
    {
        try
        {
            CQLStatement statement = QueryProcessor.getStatement(operation, state);
            return createEntryBuilder(statement);
        }
        catch (InvalidRequestException e)
        {
            LOG.trace("Failed to prepare statement - trying direct parsing", e);
            Raw parsedStatement = getParsedStatement(operation, state);
            return createEntryBuilder(parsedStatement);
        }
    }

    private Raw getParsedStatement(String operation, ClientState state)
    {
        Raw parsedStatement = QueryProcessor.parseStatement(operation);

        // Set keyspace for statement that require login
        if (parsedStatement instanceof QualifiedStatement)
        {
            ((QualifiedStatement) parsedStatement).setKeyspace(state);
        }
        return parsedStatement;
    }

    /**
     * Delegate builder creation for {@link ParsedStatement}s and {@link CFStatement}s.
     *
     * @param parsedStatement the {@link ParsedStatement} or {@link CFStatement}
     * @return the initialized builder with operation and resource assigned
     */
    @SuppressWarnings("PMD")
    Builder createEntryBuilder(Raw parsedStatement) // Package-private for testing
    {
        if (parsedStatement instanceof SelectStatement.RawStatement)
        {
            return createSelectEntryBuilder((SelectStatement.RawStatement) parsedStatement);
        }
        if (parsedStatement instanceof ModificationStatement.Parsed)
        {
            return createModificationEntryBuilder((ModificationStatement.Parsed) parsedStatement);
        }
        if (parsedStatement instanceof TruncateStatement)
        {
            return createTruncateEntryBuilder((TruncateStatement) parsedStatement);
        }
        if (parsedStatement instanceof UseStatement)
        {
            return createUseEntryBuilder((UseStatement) parsedStatement);
        }
        if (isAlterSchemaStatement(parsedStatement))
        {
            return createSchemaAlteringEntryBuilder(parsedStatement);
        }
        if (parsedStatement instanceof AuthenticationStatement)
        {
            return createAuthenticationEntryBuilder((AuthenticationStatement) parsedStatement);
        }
        if (parsedStatement instanceof AuthorizationStatement)
        {
            return createAuthorizationEntryBuilder((AuthorizationStatement) parsedStatement);
        }
        if (parsedStatement instanceof BatchStatement.Parsed)
        {
            return createBatchEntryBuilder();
        }
        if (parsedStatement instanceof TransactionStatement.Parsed)
        {
            return createTransactionEntryBuilder();
        }
        if (parsedStatement instanceof DescribeStatement)
        {
            return createDescribeEntryBuilder((DescribeStatement) parsedStatement);
        }

        LOG.warn("Detected unrecognized CQLStatement in audit mapping");
        return createDefaultEntryBuilder().knownOperation(false);
    }

    @SuppressWarnings("PMD")
    public Builder createEntryBuilder(CQLStatement statement)
    {
        if (statement instanceof SelectStatement)
        {
            return createSelectEntryBuilder((SelectStatement) statement);
        }
        if (statement instanceof ModificationStatement)
        {
            return createModificationEntryBuilder((ModificationStatement) statement);
        }
        if (statement instanceof TruncateStatement)
        {
            return createTruncateEntryBuilder((TruncateStatement) statement);
        }
        if (statement instanceof UseStatement)
        {
            return createUseEntryBuilder((UseStatement) statement);
        }
        if (isAlterSchemaStatement(statement))
        {
            return createSchemaAlteringEntryBuilder(statement);
        }
        if (statement instanceof AuthenticationStatement)
        {
            return createAuthenticationEntryBuilder((AuthenticationStatement) statement);
        }
        if (statement instanceof AuthorizationStatement)
        {
            return createAuthorizationEntryBuilder((AuthorizationStatement) statement);
        }
        if (statement instanceof BatchStatement)
        {
            return createBatchEntryBuilder();
        }
        if (statement instanceof TransactionStatement)
        {
            return createTransactionEntryBuilder((TransactionStatement) statement);
        }
        if (statement instanceof DescribeStatement)
        {
            return createDescribeEntryBuilder((DescribeStatement) statement);
        }

        LOG.warn("Detected unrecognized CQLStatement in audit mapping");
        return createDefaultEntryBuilder().knownOperation(false);
    }

    public Builder createBatchEntryBuilder()
    {
        return AuditEntry.newBuilder()
                         .permissions(CAS_PERMISSIONS)
                         .resource(DataResource.root());
    }

    /**
     * Covers the Cassandra 6 statement {@code BEGIN TRANSACTION ... COMMIT TRANSACTION} (Accord).
     * <p>
     * This is used for a transaction which has not been prepared, so the statements inside of it are unknown.
     * The transaction is then audited as a whole on the root data resource. Like a batch, it can both read and write,
     * so both SELECT and MODIFY must be whitelisted on the data resource to exclude it from the audit log.
     */
    private Builder createTransactionEntryBuilder()
    {
        // Same permissions and resource as a batch. Kept as a separate method to make the intent clear at the call sites.
        return createBatchEntryBuilder();
    }

    /**
     * Covers a prepared {@code BEGIN TRANSACTION ... COMMIT TRANSACTION} (Accord).
     * <p>
     * The transaction is still audited as one single entry, but the entry requires access to each table that is read
     * (SELECT) or written (MODIFY) by the statements inside of the transaction. The entry is exempt from the audit log
     * only if all those accesses are whitelisted. This makes it possible to whitelist a transaction on specific
     * keyspaces or tables, and a read-only transaction does not require MODIFY to be whitelisted.
     * <p>
     * If the transaction contains anything unexpected it is audited as a whole on the root data resource.
     */
    private Builder createTransactionEntryBuilder(TransactionStatement statement)
    {
        Map<IResource, Set<Permission>> permissionsPerResource = new LinkedHashMap<>();
        for (CQLStatement innerStatement : statement.getStatements())
        {
            if (innerStatement instanceof SelectStatement)
            {
                SelectStatement select = (SelectStatement) innerStatement;
                addAccess(permissionsPerResource, DataResource.table(select.keyspace(), select.table()), Permission.SELECT);
            }
            else if (innerStatement instanceof ModificationStatement)
            {
                ModificationStatement modification = (ModificationStatement) innerStatement;
                addAccess(permissionsPerResource, DataResource.table(modification.keyspace(), modification.table()), Permission.MODIFY);
            }
            else
            {
                LOG.warn("Detected unrecognized statement in transaction, auditing the transaction as a whole");
                return createTransactionEntryBuilder();
            }
        }

        if (permissionsPerResource.isEmpty())
        {
            return createTransactionEntryBuilder();
        }

        List<ResourceAccess> accesses = new ArrayList<>(permissionsPerResource.size());
        permissionsPerResource.forEach((resource, permissions) -> accesses.add(new ResourceAccess(resource, immutableCopy(permissions))));

        // Permissions and resource are summarized for code that expects a single resource, they are not used for whitelisting
        return createTransactionEntryBuilder().accesses(accesses);
    }

    private static void addAccess(Map<IResource, Set<Permission>> permissionsPerResource, IResource resource, Permission permission)
    {
        permissionsPerResource.computeIfAbsent(resource, r -> EnumSet.noneOf(Permission.class)).add(permission);
    }

    public Builder updateBatchEntryBuilder(Builder builder, String operation, ClientState state)
    {
        CQLStatement statement;
        try
        {
            statement = QueryProcessor.getStatement(operation, state);
        }
        catch (RuntimeException e)
        {
            // A query towards a non-existing resource in a batch statement could reach here, but in
            // practice batch statements fail pre-processing before this point. This is kept as a failsafe:
            // should Cassandra ever change so we do reach here, we fail in a controlled way rather than
            // letting an unexpected exception escape.
            LOG.error("Failed to parse and prepare BatchStatement when mapping single query for audit", e);
            throw new CassandraAuditException("Failed to parse and prepare BatchStatement when mapping single query for audit", e);
        }

        return updateBatchEntryBuilder(builder, (ModificationStatement) statement);
    }

    public Builder updateBatchEntryBuilder(Builder builder, ModificationStatement statement)
    {
        return builder
               .permissions(statement.hasConditions() ? CAS_PERMISSIONS : MODIFY_PERMISSIONS)
               .resource(DataResource.table(statement.keyspace(), statement.table()));
    }

    private Builder createSelectEntryBuilder(SelectStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(SELECT_PERMISSIONS)
                         .resource(DataResource.table(statement.keyspace(), statement.table()));
    }

    private Builder createSelectEntryBuilder(SelectStatement.RawStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(SELECT_PERMISSIONS)
                         .resource(DataResource.table(statement.keyspace(), statement.name()));
    }

    private Builder createModificationEntryBuilder(ModificationStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(statement.hasConditions() ? CAS_PERMISSIONS : MODIFY_PERMISSIONS)
                         .resource(DataResource.table(statement.keyspace(), statement.table()));
    }

    private Builder createModificationEntryBuilder(ModificationStatement.Parsed statement)
    {
        Set<Permission> permissions;
        try
        {
            boolean hasCondition = !((List<?>) FieldUtils.readField(statement, "conditions", true)).isEmpty();
            permissions = hasCondition ? CAS_PERMISSIONS : MODIFY_PERMISSIONS;
        }
        catch (IllegalAccessException e)
        {
            throw new CassandraAuditException("Failed to resolve resource", e);
        }

        return AuditEntry.newBuilder()
                         .permissions(permissions)
                         .resource(DataResource.table(statement.keyspace(), statement.name()));
    }

    private Builder createTruncateEntryBuilder(TruncateStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(MODIFY_PERMISSIONS)
                         .resource(DataResource.table(statement.keyspace(), statement.name()));
    }

    private Builder createDescribeEntryBuilder(DescribeStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(DESCRIBE_PERMISSIONS)
                         .resource(DataResource.table(statement.getAuditLogContext().keyspace, statement.getAuditLogContext().scope));
    }

    private Builder createUseEntryBuilder(UseStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(USE_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveKeyspaceResource(statement));
    }

    private Builder createAuthenticationEntryBuilder(AuthenticationStatement statement)
    {
        if (statement instanceof CreateRoleStatement)
        {
            return createCreateRoleEntryBuilder((CreateRoleStatement) statement);
        }
        if (statement instanceof AlterRoleStatement)
        {
            return createAlterRoleEntryBuilder((AlterRoleStatement) statement);
        }
        if (statement instanceof DropRoleStatement)
        {
            return createDropRoleEntryBuilder((DropRoleStatement) statement);
        }
        if (statement instanceof RoleManagementStatement)
        {
            return createRoleManagementEntryBuilder((RoleManagementStatement) statement);
        }

        LOG.warn("Detected unrecognized AuthenticationStatement in audit mapping");
        return createDefaultEntryBuilder();
    }

    private Builder createCreateRoleEntryBuilder(CreateRoleStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(CREATE_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveRoleResource(statement));
    }

    private Builder createAlterRoleEntryBuilder(AlterRoleStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveRoleResource(statement));
    }

    private Builder createDropRoleEntryBuilder(DropRoleStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(DROP_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveRoleResource(statement));
    }

    private Builder createRoleManagementEntryBuilder(RoleManagementStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(AUTHORIZE_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveRoleResource(statement));
    }

    private Builder createAuthorizationEntryBuilder(AuthorizationStatement statement)
    {
        if (statement instanceof ListRolesStatement)
        {
            return createListRolesEntryBuilder((ListRolesStatement) statement);
        }
        if (statement instanceof ListSuperUsersStatement)
        {
            return createListSuperUsersEntryBuilder();
        }
        if (statement instanceof ListPermissionsStatement)
        {
            return createListPermissionsEntryBuilder((ListPermissionsStatement) statement);
        }
        if (statement instanceof PermissionsManagementStatement)
        {
            return createPermissionsManagementEntryBuilder((PermissionsManagementStatement) statement);
        }

        LOG.warn("Detected unrecognized AuthorizationStatement in audit mapping");
        return createDefaultEntryBuilder();
    }

    private Builder createListRolesEntryBuilder(ListRolesStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(DESCRIBE_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveGranteeResource(statement));
    }

    /**
     * Covers the Cassandra 6 statement {@code LIST SUPERUSERS}, which requires DESCRIBE on all roles.
     */
    private Builder createListSuperUsersEntryBuilder()
    {
        return AuditEntry.newBuilder()
                         .permissions(DESCRIBE_PERMISSIONS)
                         .resource(RoleResource.root());
    }

    private Builder createListPermissionsEntryBuilder(ListPermissionsStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(AUTHORIZE_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveGranteeResource(statement));
    }

    private Builder createPermissionsManagementEntryBuilder(PermissionsManagementStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(AUTHORIZE_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveManagedResource(statement));
    }

    private boolean isAlterSchemaStatement(CQLStatement statement)
    {
        return statement instanceof CreateKeyspaceStatement
                || statement instanceof AlterKeyspaceStatement
                || statement instanceof DropKeyspaceStatement
                || statement instanceof CreateTableStatement
                || statement instanceof AlterTableStatement
                || statement instanceof DropTableStatement
                || statement instanceof CreateViewStatement
                || statement instanceof AlterViewStatement
                || statement instanceof DropViewStatement
                || statement instanceof CreateTypeStatement
                || statement instanceof AlterTypeStatement
                || statement instanceof DropTypeStatement
                || statement instanceof CreateFunctionStatement
                || statement instanceof DropFunctionStatement
                || statement instanceof CreateAggregateStatement
                || statement instanceof DropAggregateStatement
                || statement instanceof CreateIndexStatement
                || statement instanceof DropIndexStatement
                || statement instanceof CreateTriggerStatement
                || statement instanceof DropTriggerStatement
                || statement instanceof CopyTableStatement
                || statement instanceof SchemaDescriptionStatement;
    }

    private boolean isAlterSchemaStatement(Raw parsedStatement)
    {
        return parsedStatement instanceof CreateKeyspaceStatement.Raw
                || parsedStatement instanceof AlterKeyspaceStatement.Raw
                || parsedStatement instanceof DropKeyspaceStatement.Raw
                || parsedStatement instanceof CreateTableStatement.Raw
                || parsedStatement instanceof AlterTableStatement.Raw
                || parsedStatement instanceof DropTableStatement.Raw
                || parsedStatement instanceof CreateViewStatement.Raw
                || parsedStatement instanceof AlterViewStatement.Raw
                || parsedStatement instanceof DropViewStatement.Raw
                || parsedStatement instanceof CreateTypeStatement.Raw
                || parsedStatement instanceof AlterTypeStatement.Raw
                || parsedStatement instanceof DropTypeStatement.Raw
                || parsedStatement instanceof CreateFunctionStatement.Raw
                || parsedStatement instanceof DropFunctionStatement.Raw
                || parsedStatement instanceof CreateAggregateStatement.Raw
                || parsedStatement instanceof DropAggregateStatement.Raw
                || parsedStatement instanceof CreateIndexStatement.Raw
                || parsedStatement instanceof DropIndexStatement.Raw
                || parsedStatement instanceof CreateTriggerStatement.Raw
                || parsedStatement instanceof DropTriggerStatement.Raw
                || parsedStatement instanceof CopyTableStatement.Raw
                || isSchemaDescriptionStatement(parsedStatement);
    }

    @SuppressWarnings("PMD")
    private Builder createSchemaAlteringEntryBuilder(CQLStatement statement)
    {
        if (statement instanceof CreateKeyspaceStatement)
        {
            return createCreateKeyspaceEntryBuilder((CreateKeyspaceStatement) statement);
        }
        if (statement instanceof AlterKeyspaceStatement)
        {
            return createAlterKeyspaceEntryBuilder((AlterKeyspaceStatement) statement);
        }
        if (statement instanceof DropKeyspaceStatement)
        {
            return createDropKeyspaceEntryBuilder((DropKeyspaceStatement) statement);
        }

        if (statement instanceof CreateTableStatement)
        {
            return createCreateTableEntryBuilder((CreateTableStatement) statement);
        }
        if (statement instanceof AlterTableStatement)
        {
            return createAlterTableEntryBuilder((AlterTableStatement) statement);
        }
        if (statement instanceof DropTableStatement)
        {
            return createDropTableEntryBuilder((DropTableStatement) statement);
        }

        if (statement instanceof CreateViewStatement)
        {
            return createCreateViewEntryBuilder((CreateViewStatement) statement);
        }
        if (statement instanceof AlterViewStatement)
        {
            return createAlterViewEntryBuilder((AlterViewStatement) statement);
        }
        if (statement instanceof DropViewStatement)
        {
            return createDropViewEntryBuilder((DropViewStatement) statement);
        }

        if (statement instanceof CreateTypeStatement)
        {
            return createCreateTypeEntryBuilder((CreateTypeStatement) statement);
        }
        if (statement instanceof AlterTypeStatement)
        {
            return createAlterTypeEntryBuilder((AlterTypeStatement) statement);
        }
        if (statement instanceof DropTypeStatement)
        {
            return createDropTypeEntryBuilder((DropTypeStatement) statement);
        }

        if (statement instanceof CreateFunctionStatement)
        {
            return createCreateFunctionEntryBuilder((CreateFunctionStatement) statement);
        }
        if (statement instanceof DropFunctionStatement)
        {
            return createDropFunctionEntryBuilder((DropFunctionStatement) statement);
        }

        if (statement instanceof CreateAggregateStatement)
        {
            return createCreateAggregateEntryBuilder((CreateAggregateStatement) statement);
        }
        if (statement instanceof DropAggregateStatement)
        {
            return createDropAggregateEntryBuilder((DropAggregateStatement) statement);
        }

        if (statement instanceof CreateIndexStatement)
        {
            return createCreateIndexEntryBuilder((CreateIndexStatement) statement);
        }
        if (statement instanceof DropIndexStatement)
        {
            return createDropIndexEntryBuilder((DropIndexStatement) statement);
        }

        if (statement instanceof CreateTriggerStatement)
        {
            return createCreateTriggerEntryBuilder((CreateTriggerStatement) statement);
        }
        if (statement instanceof DropTriggerStatement)
        {
            return createDropTriggerEntryBuilder((DropTriggerStatement) statement);
        }

        if (statement instanceof CopyTableStatement)
        {
            return createCopyTableEntryBuilder((CopyTableStatement) statement);
        }

        if (statement instanceof SchemaDescriptionStatement)
        {
            return createSchemaDescriptionEntryBuilder((SchemaDescriptionStatement) statement);
        }

        LOG.warn("Detected unrecognized SchemaAlteringStatement in audit mapping");
        return createDefaultEntryBuilder();
    }

    @SuppressWarnings("PMD")
    private Builder createSchemaAlteringEntryBuilder(Raw parsedStatement)
    {
        if (parsedStatement instanceof CreateKeyspaceStatement.Raw)
        {
            return createCreateKeyspaceEntryBuilder((CreateKeyspaceStatement.Raw) parsedStatement);
        }
        if (parsedStatement instanceof AlterKeyspaceStatement.Raw)
        {
            return createAlterKeyspaceEntryBuilder((AlterKeyspaceStatement.Raw) parsedStatement);
        }
        if (parsedStatement instanceof DropKeyspaceStatement.Raw)
        {
            return createDropKeyspaceEntryBuilder((DropKeyspaceStatement.Raw) parsedStatement);
        }

        if (parsedStatement instanceof CreateTableStatement.Raw)
        {
            return createCreateTableEntryBuilder((CreateTableStatement.Raw) parsedStatement);
        }
        if (parsedStatement instanceof AlterTableStatement.Raw)
        {
            return createAlterTableEntryBuilder((AlterTableStatement.Raw) parsedStatement);
        }
        if (parsedStatement instanceof DropTableStatement.Raw)
        {
            return createDropTableEntryBuilder((DropTableStatement.Raw) parsedStatement);
        }

        if (parsedStatement instanceof CreateViewStatement.Raw)
        {
            return createCreateViewEntryBuilder((CreateViewStatement.Raw) parsedStatement);
        }
        if (parsedStatement instanceof AlterViewStatement.Raw)
        {
            return createAlterViewEntryBuilder((AlterViewStatement.Raw) parsedStatement);
        }
        if (parsedStatement instanceof DropViewStatement.Raw)
        {
            return createDropViewEntryBuilder((DropViewStatement.Raw) parsedStatement);
        }

        if (parsedStatement instanceof CreateTypeStatement.Raw)
        {
            return createCreateTypeEntryBuilder((CreateTypeStatement.Raw) parsedStatement);
        }
        if (parsedStatement instanceof AlterTypeStatement.Raw)
        {
            return createAlterTypeEntryBuilder((AlterTypeStatement.Raw) parsedStatement);
        }
        if (parsedStatement instanceof DropTypeStatement.Raw)
        {
            return createDropTypeEntryBuilder((DropTypeStatement.Raw) parsedStatement);
        }

        if (parsedStatement instanceof CreateFunctionStatement.Raw)
        {
            return createCreateFunctionEntryBuilder((CreateFunctionStatement.Raw) parsedStatement);
        }
        if (parsedStatement instanceof DropFunctionStatement.Raw)
        {
            return createDropFunctionEntryBuilder((DropFunctionStatement.Raw) parsedStatement);
        }

        if (parsedStatement instanceof CreateAggregateStatement.Raw)
        {
            return createCreateAggregateEntryBuilder((CreateAggregateStatement.Raw) parsedStatement);
        }
        if (parsedStatement instanceof DropAggregateStatement.Raw)
        {
            return createDropAggregateEntryBuilder((DropAggregateStatement.Raw) parsedStatement);
        }

        if (parsedStatement instanceof CreateIndexStatement.Raw)
        {
            return createCreateIndexEntryBuilder((CreateIndexStatement.Raw) parsedStatement);
        }
        if (parsedStatement instanceof DropIndexStatement.Raw)
        {
            return createDropIndexEntryBuilder((DropIndexStatement.Raw) parsedStatement);
        }

        if (parsedStatement instanceof CreateTriggerStatement.Raw)
        {
            return createCreateTriggerEntryBuilder((CreateTriggerStatement.Raw) parsedStatement);
        }
        if (parsedStatement instanceof DropTriggerStatement.Raw)
        {
            return createDropTriggerEntryBuilder((DropTriggerStatement.Raw) parsedStatement);
        }

        if (parsedStatement instanceof CopyTableStatement.Raw)
        {
            return createCopyTableEntryBuilder((CopyTableStatement.Raw) parsedStatement);
        }

        if (isSchemaDescriptionStatement(parsedStatement))
        {
            return createSchemaDescriptionEntryBuilder(parsedStatement);
        }

        LOG.warn("Detected unrecognized SchemaAlteringStatement in audit mapping");
        return createDefaultEntryBuilder();
    }

    private Builder createCreateKeyspaceEntryBuilder(CreateKeyspaceStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(CREATE_PERMISSIONS)
                         .resource(DataResource.keyspace(statement.getAuditLogContext().keyspace));
    }

    private Builder createCreateKeyspaceEntryBuilder(CreateKeyspaceStatement.Raw statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(CREATE_PERMISSIONS)
                         .resource(DataResource.keyspace(statement.keyspaceName));
    }

    private Builder createAlterKeyspaceEntryBuilder(AlterKeyspaceStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(DataResource.keyspace(statement.getAuditLogContext().keyspace));
    }

    private Builder createAlterKeyspaceEntryBuilder(AlterKeyspaceStatement.Raw statement)
    {
        String keyspaceName;
        try
        {
            keyspaceName = (String) FieldUtils.readField(statement, KEYSPACE_NAME, true);
        }
        catch (IllegalAccessException e)
        {
            throw new CassandraAuditException("Failed to resolve resource", e);
        }
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(DataResource.keyspace(keyspaceName));
    }

    private Builder createDropKeyspaceEntryBuilder(DropKeyspaceStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(DROP_PERMISSIONS)
                         .resource(DataResource.keyspace(statement.getAuditLogContext().keyspace));
    }

    private Builder createDropKeyspaceEntryBuilder(DropKeyspaceStatement.Raw statement)
    {
        String keyspaceName;
        try
        {
            keyspaceName = (String) FieldUtils.readField(statement, KEYSPACE_NAME, true);
        }
        catch (IllegalAccessException e)
        {
            throw new CassandraAuditException("Failed to resolve resource", e);
        }
        return AuditEntry.newBuilder()
                         .permissions(DROP_PERMISSIONS)
                         .resource(DataResource.keyspace(keyspaceName));
    }

    private Builder createCreateTableEntryBuilder(CreateTableStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(CREATE_PERMISSIONS)
                         .resource(DataResource.table(statement.getAuditLogContext().keyspace, statement.getAuditLogContext().scope));
    }

    private Builder createCreateTableEntryBuilder(CreateTableStatement.Raw statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(CREATE_PERMISSIONS)
                         .resource(DataResource.table(statement.keyspace(), statement.table()));
    }

    private Builder createAlterTableEntryBuilder(AlterTableStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(DataResource.table(statement.getAuditLogContext().keyspace, statement.getAuditLogContext().scope));
    }

    private Builder createAlterTableEntryBuilder(AlterTableStatement.Raw statement)
    {
        QualifiedName name;
        try
        {
            name = (QualifiedName) FieldUtils.readField(statement, NAME, true);
        }
        catch (IllegalAccessException e)
        {
            throw new CassandraAuditException("Failed to resolve resource", e);
        }
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(DataResource.table(name.getKeyspace(), name.getName()));
    }

    private Builder createDropTableEntryBuilder(DropTableStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(DROP_PERMISSIONS)
                         .resource(DataResource.table(statement.getAuditLogContext().keyspace, statement.getAuditLogContext().scope));
    }

    private Builder createDropTableEntryBuilder(DropTableStatement.Raw statement)
    {
        QualifiedName name;
        try
        {
            name = (QualifiedName) FieldUtils.readField(statement, NAME, true);
        }
        catch (IllegalAccessException e)
        {
            throw new CassandraAuditException("Failed to resolve resource", e);
        }
        return AuditEntry.newBuilder()
                         .permissions(DROP_PERMISSIONS)
                         .resource(DataResource.table(name.getKeyspace(), name.getName()));
    }

    private Builder createCreateViewEntryBuilder(CreateViewStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveBaseTableResource(statement));
    }

    private Builder createCreateViewEntryBuilder(CreateViewStatement.Raw statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveBaseTableResource(statement));
    }

    private Builder createAlterViewEntryBuilder(AlterViewStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveBaseTableResource(statement));
    }

    private Builder createAlterViewEntryBuilder(AlterViewStatement.Raw statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveBaseTableResource(statement));
    }

    private Builder createDropViewEntryBuilder(DropViewStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveBaseTableResource(statement));
    }

    private Builder createDropViewEntryBuilder(DropViewStatement.Raw statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveBaseTableResource(statement));
    }

    private Builder createCreateTypeEntryBuilder(CreateTypeStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(CREATE_PERMISSIONS)
                         .resource(DataResource.keyspace(statement.getAuditLogContext().keyspace));
    }

    private Builder createCreateTypeEntryBuilder(CreateTypeStatement.Raw statement)
    {
        UTName name;
        try
        {
            name = (UTName) FieldUtils.readField(statement, NAME, true);
        }
        catch (IllegalAccessException e)
        {
            throw new CassandraAuditException("Failed to resolve resource", e);
        }
        return AuditEntry.newBuilder()
                         .permissions(CREATE_PERMISSIONS)
                         .resource(DataResource.keyspace(name.getKeyspace()));
    }

    private Builder createAlterTypeEntryBuilder(AlterTypeStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(DataResource.keyspace(statement.getAuditLogContext().keyspace));
    }

    private Builder createAlterTypeEntryBuilder(AlterTypeStatement.Raw statement)
    {
        UTName name;
        try
        {
            name = (UTName) FieldUtils.readField(statement, NAME, true);
        }
        catch (IllegalAccessException e)
        {
            throw new CassandraAuditException("Failed to resolve resource", e);
        }
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(DataResource.keyspace(name.getKeyspace()));
    }

    private Builder createDropTypeEntryBuilder(DropTypeStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(DROP_PERMISSIONS)
                         .resource(DataResource.keyspace(statement.getAuditLogContext().keyspace));
    }

    private Builder createDropTypeEntryBuilder(DropTypeStatement.Raw statement)
    {
        UTName name;
        try
        {
            name = (UTName) FieldUtils.readField(statement, NAME, true);
        }
        catch (IllegalAccessException e)
        {
            throw new CassandraAuditException("Failed to resolve resource", e);
        }
        return AuditEntry.newBuilder()
                         .permissions(DROP_PERMISSIONS)
                         .resource(DataResource.keyspace(name.getKeyspace()));
    }

    private Builder createCreateFunctionEntryBuilder(CreateFunctionStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(CREATE_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveFunctionKeyspaceResource(statement));
    }

    private Builder createCreateFunctionEntryBuilder(CreateFunctionStatement.Raw statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(CREATE_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveFunctionKeyspaceResource(statement));
    }

    private Builder createDropFunctionEntryBuilder(DropFunctionStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(DROP_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveFunctionResource(statement));
    }

    private Builder createDropFunctionEntryBuilder(DropFunctionStatement.Raw statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(DROP_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveFunctionResource(statement));
    }

    private Builder createCreateAggregateEntryBuilder(CreateAggregateStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(CREATE_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveAggregateKeyspaceResource(statement));
    }

    private Builder createCreateAggregateEntryBuilder(CreateAggregateStatement.Raw statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(CREATE_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveAggregateKeyspaceResource(statement));
    }

    private Builder createDropAggregateEntryBuilder(DropAggregateStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(DROP_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveAggregateResource(statement));
    }

    private Builder createDropAggregateEntryBuilder(DropAggregateStatement.Raw statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(DROP_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveAggregateResource(statement));
    }

    private Builder createCreateIndexEntryBuilder(CreateIndexStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveBaseTableResource(statement));
    }

    private Builder createCreateIndexEntryBuilder(CreateIndexStatement.Raw statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveBaseTableResource(statement));
    }

    private Builder createDropIndexEntryBuilder(DropIndexStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveBaseTableResource(statement));
    }

    private Builder createDropIndexEntryBuilder(DropIndexStatement.Raw statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(statementResourceAdapter.resolveBaseTableResource(statement));
    }

    private Builder createCreateTriggerEntryBuilder(CreateTriggerStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(USE_PERMISSIONS)
                         .resource(DataResource.table(statement.getAuditLogContext().keyspace, statement.getAuditLogContext().scope));
    }

    private Builder createCreateTriggerEntryBuilder(CreateTriggerStatement.Raw statement)
    {
        QualifiedName name;
        try
        {
            name = (QualifiedName) FieldUtils.readField(statement, TABLE_NAME, true);
        }
        catch (IllegalAccessException e)
        {
            throw new CassandraAuditException("Failed to resolve resource", e);
        }

        return AuditEntry.newBuilder()
                         .permissions(USE_PERMISSIONS)
                         .resource(DataResource.table(name.getKeyspace(), name.getName()));
    }

    private Builder createDropTriggerEntryBuilder(DropTriggerStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(USE_PERMISSIONS)
                         .resource(DataResource.table(statement.getAuditLogContext().keyspace, statement.getAuditLogContext().scope));
    }

    private Builder createDropTriggerEntryBuilder(DropTriggerStatement.Raw statement)
    {
        QualifiedName name;
        try
        {
            name = (QualifiedName) FieldUtils.readField(statement, TABLE_NAME, true);
        }
        catch (IllegalAccessException e)
        {
            throw new CassandraAuditException("Failed to resolve resource", e);
        }

        return AuditEntry.newBuilder()
                         .permissions(USE_PERMISSIONS)
                         .resource(DataResource.table(name.getKeyspace(), name.getName()));
    }

    /**
     * Covers the Cassandra 6 statement {@code CREATE TABLE <target> LIKE <source>}.
     * <p>
     * Cassandra requires CREATE on all tables in the target keyspace and SELECT on the source table.
     * An audit entry has a single resource, so it is the target table, with both permissions assigned.
     * A role must therefore have both CREATE and SELECT whitelisted on the target to have the statement excluded
     * from the audit log.
     */
    private Builder createCopyTableEntryBuilder(CopyTableStatement statement)
    {
        return AuditEntry.newBuilder()
                         .permissions(COPY_TABLE_PERMISSIONS)
                         .resource(DataResource.table(statement.getAuditLogContext().keyspace, statement.getAuditLogContext().scope));
    }

    private Builder createCopyTableEntryBuilder(CopyTableStatement.Raw statement)
    {
        QualifiedName targetName = readRawField(statement, NEW_NAME, QualifiedName.class);
        return AuditEntry.newBuilder()
                         .permissions(COPY_TABLE_PERMISSIONS)
                         .resource(DataResource.table(targetName.getKeyspace(), targetName.getName()));
    }

    /**
     * Covers the Cassandra 6 statements {@code COMMENT ON ...} and {@code SECURITY LABEL ON ...}.
     * Cassandra requires ALTER on the keyspace (keyspace statements), on the table (table and column statements)
     * or on all tables in the keyspace (user defined type and type field statements).
     */
    private Builder createSchemaDescriptionEntryBuilder(SchemaDescriptionStatement statement)
    {
        String keyspace = statement.getAuditLogContext().keyspace;
        boolean tableScoped = statement instanceof CommentOnTableStatement
                              || statement instanceof CommentOnColumnStatement
                              || statement instanceof SecurityLabelOnTableStatement
                              || statement instanceof SecurityLabelOnColumnStatement;

        DataResource resource = tableScoped
                                ? DataResource.table(keyspace, statement.getAuditLogContext().scope)
                                : DataResource.keyspace(keyspace);

        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(resource);
    }

    private Builder createSchemaDescriptionEntryBuilder(Raw parsedStatement)
    {
        DataResource resource;
        if (parsedStatement instanceof CommentOnKeyspaceStatement.Raw
            || parsedStatement instanceof SecurityLabelOnKeyspaceStatement.Raw)
        {
            resource = DataResource.keyspace(readRawField(parsedStatement, KEYSPACE_NAME, String.class));
        }
        else if (parsedStatement instanceof CommentOnTableStatement.Raw
                 || parsedStatement instanceof CommentOnColumnStatement.Raw
                 || parsedStatement instanceof SecurityLabelOnTableStatement.Raw
                 || parsedStatement instanceof SecurityLabelOnColumnStatement.Raw)
        {
            QualifiedName name = readRawField(parsedStatement, TABLE_NAME, QualifiedName.class);
            resource = DataResource.table(name.getKeyspace(), name.getName());
        }
        else
        {
            UTName name = readRawField(parsedStatement, TYPE_NAME, UTName.class);
            resource = DataResource.keyspace(name.getKeyspace());
        }

        return AuditEntry.newBuilder()
                         .permissions(ALTER_PERMISSIONS)
                         .resource(resource);
    }

    private boolean isSchemaDescriptionStatement(Raw parsedStatement)
    {
        return parsedStatement instanceof CommentOnKeyspaceStatement.Raw
               || parsedStatement instanceof CommentOnTableStatement.Raw
               || parsedStatement instanceof CommentOnColumnStatement.Raw
               || parsedStatement instanceof CommentOnUserTypeStatement.Raw
               || parsedStatement instanceof CommentOnUserTypeFieldStatement.Raw
               || parsedStatement instanceof SecurityLabelOnKeyspaceStatement.Raw
               || parsedStatement instanceof SecurityLabelOnTableStatement.Raw
               || parsedStatement instanceof SecurityLabelOnColumnStatement.Raw
               || parsedStatement instanceof SecurityLabelOnUserTypeStatement.Raw
               || parsedStatement instanceof SecurityLabelOnUserTypeFieldStatement.Raw;
    }

    private static <T> T readRawField(Object statement, String fieldName, Class<T> type)
    {
        try
        {
            return type.cast(FieldUtils.readField(statement, fieldName, true));
        }
        catch (IllegalAccessException e)
        {
            throw new CassandraAuditException("Failed to resolve resource", e);
        }
    }

    private Builder createDefaultEntryBuilder()
    {
        return AuditEntry.newBuilder()
                         .permissions(ALL_PERMISSIONS)
                         .resource(DataResource.root());
    }

    private static Set<Permission> immutableEnumSet(Permission first, Permission... rest)
    {
        return Collections.unmodifiableSet(EnumSet.of(first, rest));
    }

    private static Set<Permission> immutableCopy(Set<Permission> permissions)
    {
        Set<Permission> copy = EnumSet.noneOf(Permission.class);
        copy.addAll(permissions);
        return Collections.unmodifiableSet(copy);
    }
}
