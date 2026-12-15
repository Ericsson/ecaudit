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
package com.ericsson.bss.cassandra.ecaudit.integration.standard;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.DefaultConsistencyLevel;
import com.datastax.oss.driver.api.core.cql.SimpleStatement;
import com.datastax.oss.driver.api.core.servererrors.UnauthorizedException;
import junitparams.JUnitParamsRunner;
import junitparams.Parameters;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

@RunWith(JUnitParamsRunner.class)
public class ITDataAudit
{
    private static CassandraClusterFacade ccf = new CassandraClusterFacade();
    private static final String GRANTEE = "data_grantee";

    private static String testUsername;
    private static CqlSession testSession;

    private static String basicUsername;
    private static CqlSession basicSession;

    @BeforeClass
    public static void beforeClass()
    {
        ccf.setup();
        testUsername = ccf.givenUniqueSuperuserWithMinimalWhitelist();
        testSession = ccf.createSession(testUsername);

        basicUsername = ccf.givenUniqueBasicUserWithMinimalWhitelist();
        basicSession = ccf.createSession(basicUsername);

        ccf.givenBasicUser(GRANTEE);
    }

    @Before
    public void before()
    {
        ccf.before();
    }

    @After
    public void after()
    {
        ccf.after();
        ccf.resetTestUserWithMinimalWhitelist(testUsername);
        ccf.resetTestUserWithMinimalWhitelist(basicUsername);
    }

    @AfterClass
    public static void afterClass()
    {
        basicSession.close();
        testSession.close();
        ccf.tearDown();
    }

    @SuppressWarnings("unused")
    private Object[] parametersForSimpleStatements()
    {
        return new Object[]{
            new Object[]{ "CREATE KEYSPACE IF NOT EXISTS dataks WITH REPLICATION = {'class' : 'SimpleStrategy', 'replication_factor' : 1} AND DURABLE_WRITES = false", "create", "data/dataks" },
            new Object[]{ "CREATE TABLE IF NOT EXISTS dataks.tbl (key int PRIMARY KEY, value text)", "create", "data/dataks" },
            new Object[]{ "CREATE INDEX IF NOT EXISTS idx ON dataks.tbl (value)", "alter", "data/dataks/tbl" },
            new Object[]{ "CREATE MATERIALIZED VIEW IF NOT EXISTS dataks.viw AS SELECT key, value FROM dataks.tbl WHERE value IS NOT NULL AND key IS NOT NULL PRIMARY KEY (value, key)", "alter", "data/dataks/tbl" },
            new Object[]{ "CREATE TYPE IF NOT EXISTS dataks.tp (data1 int, data2 int)", "create", "data/dataks" },
            new Object[]{ "SELECT * FROM dataks.tbl WHERE key = 12", "select", "data/dataks/tbl" },
            new Object[]{ "INSERT INTO dataks.tbl (key, value) VALUES (45, 'hepp')", "modify", "data/dataks/tbl" },
            new Object[]{ "UPDATE dataks.tbl SET value = 'hepp' WHERE key = 99", "modify", "data/dataks/tbl" },
            new Object[]{ "GRANT SELECT ON TABLE dataks.tbl TO " + GRANTEE, "authorize", "data/dataks/tbl" },
            new Object[]{ "DELETE value FROM dataks.tbl WHERE key = 5654", "modify", "data/dataks/tbl" },
            new Object[]{ "ALTER TYPE dataks.tp ADD data3 int", "alter", "data/dataks" },
            new Object[]{ "ALTER MATERIALIZED VIEW dataks.viw WITH gc_grace_seconds = 10000", "alter", "data/dataks/tbl" },
            new Object[]{ "ALTER TABLE dataks.tbl WITH gc_grace_seconds = 10000", "alter", "data/dataks/tbl" },
            new Object[]{ "ALTER KEYSPACE dataks WITH DURABLE_WRITES = false", "alter", "data/dataks" },
            new Object[]{ "COMMENT ON KEYSPACE dataks IS 'a comment'", "alter", "data/dataks" },
            new Object[]{ "COMMENT ON TABLE dataks.tbl IS 'a comment'", "alter", "data/dataks/tbl" },
            new Object[]{ "COMMENT ON COLUMN dataks.tbl.value IS 'a comment'", "alter", "data/dataks/tbl" },
            new Object[]{ "COMMENT ON TYPE dataks.tp IS 'a comment'", "alter", "data/dataks" },
            new Object[]{ "COMMENT ON FIELD dataks.tp.data1 IS 'a comment'", "alter", "data/dataks" },
            new Object[]{ "SECURITY LABEL ON KEYSPACE dataks IS 'a label'", "alter", "data/dataks" },
            new Object[]{ "SECURITY LABEL ON TABLE dataks.tbl IS 'a label'", "alter", "data/dataks/tbl" },
            new Object[]{ "SECURITY LABEL ON COLUMN dataks.tbl.value IS 'a label'", "alter", "data/dataks/tbl" },
            new Object[]{ "SECURITY LABEL ON TYPE dataks.tp IS 'a label'", "alter", "data/dataks" },
            new Object[]{ "SECURITY LABEL ON FIELD dataks.tp.data1 IS 'a label'", "alter", "data/dataks" },
            new Object[]{ "DROP TYPE IF EXISTS dataks.tp", "drop", "data/dataks" },
            new Object[]{ "DROP MATERIALIZED VIEW dataks.viw", "alter", "data/dataks/tbl" },
            new Object[]{ "DROP INDEX IF EXISTS dataks.idx", "alter", "data/dataks/tbl" },
            new Object[]{ "DROP TABLE IF EXISTS dataks.tbl", "drop", "data/dataks/tbl" },
            new Object[]{ "DROP KEYSPACE IF EXISTS dataks", "drop", "data/dataks" },
        };
    }

    @Test
    @Parameters(method = "parametersForSimpleStatements")
    @SuppressWarnings("unused")
    public void simpleStatementIsLogged(String statement, String operation, String resource)
    {
        testSession.execute(statement);
        ccf.thenAuditLogContainEntryForUser(statement, testUsername);
    }

    @Test
    @Parameters(method = "parametersForSimpleStatements")
    public void simpleStatementIsWhitelisted(String statement, String operation, String resource)
    {
        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, operation, resource);
        testSession.execute(statement);
        ccf.thenAuditLogContainNothingForUser();
    }

    @Test
    @Parameters(method = "parametersForSimpleStatements")
    public void simpleStatementIsGrantWhitelisted(String statement, String operation, String resource)
    {
        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, operation, "grants/" + resource);
        testSession.execute(statement);
        ccf.thenAuditLogContainNothingForUser();
    }

    @Test
    @Parameters(method = "parametersForSimpleStatements")
    @SuppressWarnings("unused")
    public void simpleStatementIsGrantWhitelistedUsingTopLevelGrant(String statement, String operation, String resource)
    {
        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, operation, "grants");
        testSession.execute(statement);
        ccf.thenAuditLogContainNothingForUser();
    }

    @Test
    @Parameters(method = "parametersForSimpleStatements")
    public void simpleStatementIsLoggedWhenGrantWhitelistUnauthorized(String statement, String operation, String resource)
    {
        // Add the below resources to make sure the test(s) fails due to Authorization failure
        ccf.givenKeyspace("dataks");
        ccf.givenTable("dataks.tbl");
        givenIndex("dataks.tbl", "idx");
        givenType("dataks.tp");
        givenMaterializedView("dataks.viw");

        ccf.givenRoleIsWhitelistedForOperationOnResource(basicUsername, operation, "grants/" + resource);
        assertThatExceptionOfType(UnauthorizedException.class)
            .isThrownBy(() -> basicSession.execute(statement));
        ccf.thenAuditLogContainsFailedEntriesForUser(statement, basicUsername);
    }

    private static final String CREATE_TABLE_LIKE = "CREATE TABLE IF NOT EXISTS dataks.tbl_copy LIKE dataks.tbl";

    @Test
    public void createTableLikeIsLogged()
    {
        ccf.givenKeyspace("dataks");
        ccf.givenTable("dataks.tbl");

        testSession.execute(CREATE_TABLE_LIKE);
        ccf.thenAuditLogContainEntryForUser(CREATE_TABLE_LIKE, testUsername);
    }

    @Test
    public void createTableLikeIsWhitelistedWhenCreateAndSelectAreWhitelisted()
    {
        ccf.givenKeyspace("dataks");
        ccf.givenTable("dataks.tbl");

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "create", "data/dataks");
        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks");
        testSession.execute(CREATE_TABLE_LIKE);
        ccf.thenAuditLogContainNothingForUser();
    }

    @Test
    public void createTableLikeIsLoggedWhenOnlyCreateIsWhitelisted()
    {
        ccf.givenKeyspace("dataks");
        ccf.givenTable("dataks.tbl");

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "create", "data/dataks");
        testSession.execute(CREATE_TABLE_LIKE);
        ccf.thenAuditLogContainEntryForUser(CREATE_TABLE_LIKE, testUsername);
    }

    @Test
    public void createTableLikeIsLoggedWhenOnlySelectIsWhitelisted()
    {
        ccf.givenKeyspace("dataks");
        ccf.givenTable("dataks.tbl");

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks");
        testSession.execute(CREATE_TABLE_LIKE);
        ccf.thenAuditLogContainEntryForUser(CREATE_TABLE_LIKE, testUsername);
    }

    @Test
    public void createTableLikeIsLoggedWhenUnauthorized()
    {
        ccf.givenKeyspace("dataks");
        ccf.givenTable("dataks.tbl");

        assertThatExceptionOfType(UnauthorizedException.class)
            .isThrownBy(() -> basicSession.execute(CREATE_TABLE_LIKE));
        ccf.thenAuditLogContainsFailedEntriesForUser(CREATE_TABLE_LIKE, basicUsername);
    }

    private static final String TRANSACTION = "BEGIN TRANSACTION SELECT * FROM dataks.accordtbl WHERE key = 1; COMMIT TRANSACTION";

    @Test
    public void transactionIsLogged()
    {
        givenAccordTables();

        testSession.execute(TRANSACTION);
        ccf.thenAuditLogContainEntryForUser(TRANSACTION, testUsername);
    }

    @Test
    public void readOnlyTransactionIsWhitelistedWhenSelectIsWhitelisted()
    {
        givenAccordTables();

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data");
        testSession.execute(TRANSACTION);
        ccf.thenAuditLogContainNothingForUser();
    }

    @Test
    public void readOnlyTransactionIsWhitelistedWhenSelectIsWhitelistedOnTheTable()
    {
        givenAccordTables();

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks/accordtbl");
        testSession.execute(TRANSACTION);
        ccf.thenAuditLogContainNothingForUser();
    }

    @Test
    public void readOnlyTransactionIsLoggedWhenSelectIsWhitelistedOnAnotherTable()
    {
        givenAccordTables();

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks/accordtbl2");
        testSession.execute(TRANSACTION);
        ccf.thenAuditLogContainEntryForUser(TRANSACTION, testUsername);
    }

    @Test
    public void readOnlyTransactionIsLoggedWhenOnlyModifyIsWhitelisted()
    {
        givenAccordTables();

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "modify", "data");
        testSession.execute(TRANSACTION);
        ccf.thenAuditLogContainEntryForUser(TRANSACTION, testUsername);
    }

    @Test
    public void writingTransactionOnSeveralTablesIsLoggedAsOneEntry()
    {
        givenAccordTables();

        executeWritingTransaction();
        ccf.thenAuditLogContainEntryForUser(WRITING_TRANSACTION, testUsername);
    }

    @Test
    public void writingTransactionIsWhitelistedWhenAllAccessedTablesAreWhitelisted()
    {
        givenAccordTables();

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks/accordtbl");
        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "modify", "data/dataks/accordtbl2");
        executeWritingTransaction();
        ccf.thenAuditLogContainNothingForUser();
    }

    @Test
    public void writingTransactionIsWhitelistedWhenSelectAndModifyAreWhitelistedOnTheKeyspace()
    {
        givenAccordTables();

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks");
        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "modify", "data/dataks");
        executeWritingTransaction();
        ccf.thenAuditLogContainNothingForUser();
    }

    @Test
    public void writingTransactionIsLoggedWhenOnlyTheReadTableIsWhitelisted()
    {
        givenAccordTables();

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks/accordtbl");
        executeWritingTransaction();
        ccf.thenAuditLogContainEntryForUser(WRITING_TRANSACTION, testUsername);
    }

    @Test
    public void writingTransactionIsLoggedWhenModifyIsWhitelistedOnTheWrongTable()
    {
        givenAccordTables();

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks/accordtbl");
        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "modify", "data/dataks/accordtbl");
        executeWritingTransaction();
        ccf.thenAuditLogContainEntryForUser(WRITING_TRANSACTION, testUsername);
    }

    private static final String REPEATED_READS_TRANSACTION = "BEGIN TRANSACTION"
                                                             + " LET a = (SELECT value FROM dataks.accordtbl WHERE key = 1);"
                                                             + " LET b = (SELECT value FROM dataks.accordtbl WHERE key = 2);"
                                                             + " SELECT a.value, b.value;"
                                                             + " COMMIT TRANSACTION";

    private static final String LET_AND_SELECT_TRANSACTION = "BEGIN TRANSACTION"
                                                             + " LET a = (SELECT value FROM dataks.accordtbl WHERE key = 1);"
                                                             + " SELECT value FROM dataks.accordtbl2 WHERE key = 2;"
                                                             + " COMMIT TRANSACTION";

    private static final String CONDITIONAL_TRANSACTION = "BEGIN TRANSACTION"
                                                          + " LET existing = (SELECT value FROM dataks.accordtbl WHERE key = 1);"
                                                          + " IF existing IS NULL THEN"
                                                          + " INSERT INTO dataks.accordtbl2 (key, value) VALUES (1, 'x');"
                                                          + " END IF"
                                                          + " COMMIT TRANSACTION";

    @Test
    public void transactionWithRepeatedReadsOfOneTableIsLoggedAsOneEntry()
    {
        givenAccordTables();

        testSession.execute(REPEATED_READS_TRANSACTION);
        ccf.thenAuditLogContainEntryForUser(REPEATED_READS_TRANSACTION, testUsername);
    }

    @Test
    public void transactionWithRepeatedReadsOfOneTableIsWhitelistedWhenSelectIsWhitelistedOnTheTable()
    {
        givenAccordTables();

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks/accordtbl");
        testSession.execute(REPEATED_READS_TRANSACTION);
        ccf.thenAuditLogContainNothingForUser();
    }

    @Test
    public void transactionReadingWithLetAndSelectIsWhitelistedWhenBothTablesAreWhitelisted()
    {
        givenAccordTables();

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks/accordtbl");
        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks/accordtbl2");
        testSession.execute(LET_AND_SELECT_TRANSACTION);
        ccf.thenAuditLogContainNothingForUser();
    }

    @Test
    public void transactionReadingWithLetAndSelectIsLoggedWhenOnlyTheLetTableIsWhitelisted()
    {
        givenAccordTables();

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks/accordtbl");
        testSession.execute(LET_AND_SELECT_TRANSACTION);
        ccf.thenAuditLogContainEntryForUser(LET_AND_SELECT_TRANSACTION, testUsername);
    }

    @Test
    public void transactionReadingWithLetAndSelectIsLoggedWhenOnlyTheSelectTableIsWhitelisted()
    {
        givenAccordTables();

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks/accordtbl2");
        testSession.execute(LET_AND_SELECT_TRANSACTION);
        ccf.thenAuditLogContainEntryForUser(LET_AND_SELECT_TRANSACTION, testUsername);
    }

    @Test
    public void conditionalTransactionIsWhitelistedWhenReadAndWrittenTablesAreWhitelisted()
    {
        givenAccordTables();

        // The condition does not add any access, only the table read by LET and the table modified in the IF block
        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks/accordtbl");
        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "modify", "data/dataks/accordtbl2");
        executeTransaction(CONDITIONAL_TRANSACTION);
        ccf.thenAuditLogContainNothingForUser();
    }

    @Test
    public void conditionalTransactionIsLoggedWhenTheTableModifiedInTheConditionalBlockIsNotWhitelisted()
    {
        givenAccordTables();

        ccf.givenRoleIsWhitelistedForOperationOnResource(testUsername, "select", "data/dataks/accordtbl");
        executeTransaction(CONDITIONAL_TRANSACTION);
        ccf.thenAuditLogContainEntryForUser(CONDITIONAL_TRANSACTION, testUsername);
    }

    private static final String WRITING_TRANSACTION = "BEGIN TRANSACTION"
                                                      + " LET existing = (SELECT value FROM dataks.accordtbl WHERE key = 1);"
                                                      + " UPDATE dataks.accordtbl2 SET value = 'x' WHERE key = 2;"
                                                      + " COMMIT TRANSACTION";

    private void givenAccordTables()
    {
        ccf.givenKeyspace("dataks");
        ccf.givenAccordTable("dataks.accordtbl");
        ccf.givenAccordTable("dataks.accordtbl2");
    }

    private void executeWritingTransaction()
    {
        executeTransaction(WRITING_TRANSACTION);
    }

    private void executeTransaction(String transaction)
    {
        // Accord does not support the driver default LOCAL_ONE when committing writes
        testSession.execute(SimpleStatement.builder(transaction)
                                           .setConsistencyLevel(DefaultConsistencyLevel.QUORUM)
                                           .build());
    }

    @Test
    public void transactionIsLoggedWhenUnauthorized()
    {
        ccf.givenKeyspace("dataks");
        ccf.givenAccordTable("dataks.accordtbl");

        assertThatExceptionOfType(UnauthorizedException.class)
            .isThrownBy(() -> basicSession.execute(TRANSACTION));
        ccf.thenAuditLogContainsFailedEntriesForUser(TRANSACTION, basicUsername);
    }

    private void givenIndex(String table, String index)
    {
        ccf.givenStatementExecutedAsSuperuserWithoutAudit("CREATE INDEX IF NOT EXISTS " + index + " ON " + table + " (value)");
    }

    private void givenType(String type)
    {
        ccf.givenStatementExecutedAsSuperuserWithoutAudit("CREATE TYPE IF NOT EXISTS " + type + "(data1 int, data2 int)");
    }

    private void givenMaterializedView(String view)
    {
        ccf.givenStatementExecutedAsSuperuserWithoutAudit("CREATE MATERIALIZED VIEW IF NOT EXISTS " + view + " AS SELECT key, value FROM dataks.tbl WHERE value IS NOT NULL AND key IS NOT NULL PRIMARY KEY (value, key)");
    }
}
