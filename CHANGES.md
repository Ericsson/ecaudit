# Changes

## Unreleased

* Audit `COMMENT ON` and `SECURITY LABEL ON` statements as `ALTER` on the affected keyspace or table (only flavor ecaudit_c6.0) - #483
* Audit `CREATE TABLE ... LIKE` as `CREATE` and `SELECT` on the target table; both permissions must be whitelisted to exclude the statement (only flavor ecaudit_c6.0) - #484
* Audit `LIST SUPERUSERS` as `DESCRIBE` on all roles (only flavor ecaudit_c6.0) - #485
* Audit Accord transactions (`BEGIN TRANSACTION`) as `SELECT` and `MODIFY` on the root data resource (only flavor ecaudit_c6.0) - #486
* Audit Accord transactions as one entry which requires `SELECT` on each table read and `MODIFY` on each table written to be whitelisted, instead of on the root data resource (only flavor ecaudit_c6.0) - #487

## Version 3.1.6

* The `eclog` artifact is no longer a shaded (fat) jar, its dependencies must be provided on the classpath - see [UPGRADING.md](UPGRADING.md)
* Fix last character of a prepared statement without bound values being replaced by `]` in the audit log - #477
* Fix Chronicle audit logger blocking all audited requests after a failed write - #521
* Write the queued Chronicle audit records when Cassandra is drained or shut down - #523
* Add a `close()` method to the `AuditLogger` interface, called when Cassandra is drained or shut down - #523
* Make the `SUBJECT` field available in the `eclog` log format - #525
* Fix `eclog` reading one record beyond the configured `--limit` - #525
* Skip audit records that cannot be read in `eclog` instead of stopping, with a new `--stop-on-error` option to stop instead - #527
* Use a locale-independent case conversion when parsing whitelist options and `eclog` fields, which fixes them under a Turkish default locale - #531
* Render missing bound values as `null` in the audit log instead of failing when there are fewer bound values than columns - #535
* Fix an `IllegalArgumentException` when authorizing a role resource for which the role holds no permissions - #533
* Declare `slf4j-api` explicitly in `eclog` and scope the `slf4j-simple` binding to runtime - #537
* Preserve the original exception's stack trace as a suppressed exception when unwrapping a `CassandraException` - #541

## Version 3.1.5 (only flavor ecaudit_c5.0)

## Version 3.1.4

* Fix build error with Cassandra 5.0.6 (only flavor ecaudit_c5.0) - #401

## Version 3.1.3

* Add support for IAuthenticator.newSaslNegotiator(InetAddress clientAddress, Certificate[] certificates) - #360

## Version 3.1.2

* Prepare migration task for upgrading to Cassandra 6.0

## Version 3.1.1

* Fix build error with Cassandra 5.0.2 (only flavor ecaudit_c5.0) - #274

## Version 3.1.0

* Cassandra 5.0.0 support (only flavor ecaudit_c5.0) - #271
* Cassandra 4.1.6 support (only flavor ecaudit_c4.1) - #269
* Step commons-io to version 2.15.1 -#265
* Step commons-cli to version 1.6.0 - #263
* Add Audit Prepare statements - #226
* Build with Cassandra 5.0-alpha1 (only flavor ecaudit_c5.0)

## Version 3.0.0
* Build with Cassandra 4.1.2 (only flavor ecaudit_c4.1)
* Test with java11 (only flavor ecaudit_c4.0) - #214

## Version 2.11.0

* Use SnakeYaml's SafeConstructor to avoid CVE-2022-1471
* Support escaping characters in log messages - #207

## Version 2.10.0
* Build with Cassandra 4.0.7 (only flavor ecaudit_c4.0)
* Build with Cassandra 3.11.14 (only flavor ecaudit_c3.11)
* Build with Cassandra 3.0.28 (only flavor ecaudit_c3.0)
* Bumps snakeyaml from 1.29 to 1.33
* Handle values that has not been assigned a value with prepared statements - #202
* Support server side DESCRIBE command (only flavor ecaudit_c4.0)
* Fix unrecognized CQLStatement for unprepared schema altering statements (only flavor ecaudit_c4.0)

## Version 2.9.0
* Use the correct id for system_auth.role_audit_whitelists_v2 with Cassandra 4.0.1 (only flavor ecaudit_c4.0)
* Build with Cassandra 4.0.3 (only flavor ecaudit_c4.0)
* Build with Cassandra 3.11.12 (only flavor ecaudit_c3.11)
* Build with Cassandra 3.0.26 (only flavor ecaudit_c3.0)

## Version 2.8.0
* Build with Cassandra 3.11.11 (only flavor ecaudit_c3.11)
* Build with Cassandra 3.0.25 (only flavor ecaudit_c3.0)
* Bump to SnakeYAML 1.29 in eclog to close CVE-2017-18640

## Version 2.7.1
* Obfuscate passwords properly - #170
* Extend grant based audit to system tables - #172
* Always write audit entry on whitelist exception - #168

## Version 2.7.0
* Build with Cassandra 3.11.10 (only flavor ecaudit_c3.11)
* Build with Cassandra 3.0.24 (only flavor ecaudit_c3.0)
* Build with Cassandra 2.2.19 (only flavor ecaudit_c2.2)

## Version 2.6.0
* Support prepared batch statements - #164
* Support pure query logger deployment without authentication/authorization - #77

## Version 2.5.0
* Add support for custom authenticator and the Subject audit record field - #146

## Version 2.4.0
* Optimizing cache performance for role audit filter
* Make sure authorized user can whitelist himself - #145
* Introduce grants-based role white-listing

## Version 2.3.0
* Fix announcement of internal table (only flavor ecaudit_c3.0 and ecaudit_c3.11) - #137
* Build with Cassandra 3.11.6 (only flavor ecaudit_c3.11)
* Build with Cassandra 3.0.20 (only flavor ecaudit_c3.0)
* Build with Cassandra 2.2.16 (only flavor ecaudit_c2.2)
* Log only keys - #125
* Avoid logging BLOB values - #126
* Configurable format of printed records with eclog tool - #102

## Version 2.2.2
* Backport ecAudit to Cassandra 2.2.x - #111
* Configurable fields in Chronicle backend - #101
* Improve batch-id (UUID) performance - #108

## Version 2.2.1
Incomplete release - Don't use.

## Version 2.2.0
Incomplete release - Don't use.

## Version 2.1.0
* Make configuration updateable from tests - #98
* Make wrapped authorizer backend configurable - #104
* Optionally skip values when logging prepared statements - #92
* Add support for client port in log messages - #90
* Add support for post-logging - #24
* Add support for host address in log message - #28
* Add support for Chronicle-Queue backend - #62
* Add metrics for filtering and logging - #72
* Add support for system timestamp in log message - #27
* Fix typo of java property for custom audit.yaml path - #59
* Build with Cassandra 3.11.4 (only flavor ecaudit_c3.11)
* Build with Cassandra 3.0.18 (only flavor ecaudit_c3.0)
* Introduce configurable log message format - #55
* Make the audit whitelist table a protected resource in Cassandra

## Version 2.0.0
* __NOTE__: This version is breaking backwards compatibility - consult detailed instructions in the [upgrade guide](UPGRADING.md)
* Add support for whitelists based on specific operations
* Make whitelist operations case insensitive
* Remove support for whitelist management in CREATE ROLE statement
* Limit whitelist management to one operation per statement
* Backport ecAudit to Cassandra 3.0.11 (only flavor ecaudit_c3.0.11)

## Version 1.0.0
* __NOTE__: This version is breaking backwards compatibility - consult detailed instructions in the [upgrade guide](UPGRADING.md)
* Fix ability to grant whitelist to all other roles as long as granter has AUTHORIZE permission on the resource (Ericsson/ecaudit#31)
* Improve logger performance with micro benchmarks

## Version 0.22.0
* Build with Cassandra 3.11.3 (only flavor ecaudit_c3.11)
* Build with Cassandra 3.0.17 (only flavor ecaudit_c3.0)
* Fix role based whitelist for non-existing ks/table (Ericsson/ecaudit#10)

## Version 0.21.0
* Public release on Maven Central

## Version 0.11.0
* Build with Cassandra 3.0.16 (only flavor ecaudit_c3.0)

## Version 0.10.0
* Add support for combined YAML file and Role Based whitelists
* Improve documentation and setup guide
* Reduced memory footprint further for prepared statements (only flavor ecaudit_c3.11)

## Version 0.9.0
* Explicitly ignoring RPC (Thrift) requests
* Reduced memory footprint of prepared statement cache mapping

## Version 0.8.0
* Replace String.replaceFirst with comma separated list at the end of prepared statment log
* Authentication operation with YAML whitelist is always audit logged
* Replace string format with string builder for better performance
* Use one single adapter instance to minimize memory footprint
* Align name of connections resource with other resources in Cassandra
* Use role based whitelist filter by default

## Version 0.7.0
* Convert whitelist cache to IResource types for improved performance
* Only obfuscate password on role management statements for improved performance
* Add support for whitelisting roles and non-root resources

## Version 0.6.0
* Fix NPE if getPrepared(statementId) returns null
* Lazy bind of values to prepared statement for improved performance of whitelisted operations
* Fix value binding to same prepared statement in a batch
* Announce whitelist filter type in system log at start-up
* Fix quote of string literals in prepared statement logs

## Version 0.5.0
* Add support for role based whitelist management

## Version 0.2.0
* First development release

