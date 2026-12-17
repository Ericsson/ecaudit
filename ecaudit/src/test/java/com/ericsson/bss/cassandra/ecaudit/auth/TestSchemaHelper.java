/*
 * Copyright 2019 Telefonaktiebolaget LM Ericsson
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
package com.ericsson.bss.cassandra.ecaudit.auth;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import com.google.common.collect.ImmutableSet;

import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import com.ericsson.bss.cassandra.ecaudit.test.mode.ClientInitializer;

import org.apache.cassandra.gms.ApplicationState;
import org.apache.cassandra.gms.EndpointState;
import org.apache.cassandra.gms.Gossiper;
import org.apache.cassandra.gms.VersionedValue;
import org.apache.cassandra.locator.InetAddressAndPort;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.StrictStubs.class)
public class TestSchemaHelper
{
    private static final long RETRY_INTERVAL_MILLIS = 200;

    // Only a guard against hanging. The behavior is verified by the number of lookups and the minimum time waited,
    // which do not depend on how fast the machine running the test is.
    private static final long HANG_GUARD_MILLIS = 30_000;

    @Mock
    private Gossiper mockGossiper;

    private SchemaHelper schemaHelper;

    private InetAddressAndPort remoteEndpoint;

    private EndpointState currentEndpointState;
    private EndpointState previousEndpointState;

    @BeforeClass
    public static void beforeClass()
    {
        ClientInitializer.beforeClass();
    }

    @Before
    public void before() throws Exception
    {
        currentEndpointState = createEndpointStateWithSchema();
        previousEndpointState = createEndpointStateWithSchema();

        InetAddressAndPort localEndpoint = InetAddressAndPort.getByAddress(InetAddress.getLoopbackAddress());
        remoteEndpoint = InetAddressAndPort.getByAddress(InetAddress.getByName("127.0.0.2"));
        when(mockGossiper.getLiveMembers()).thenReturn(ImmutableSet.of(localEndpoint, remoteEndpoint));

        schemaHelper = new SchemaHelper(localEndpoint, mockGossiper, RETRY_INTERVAL_MILLIS);
    }

    @AfterClass
    public static void afterClass()
    {
        ClientInitializer.afterClass();
    }

    @Test(timeout = HANG_GUARD_MILLIS)
    public void testSyncedFromStart() throws UnknownHostException
    {
        givenLocalStateOrder(currentEndpointState);
        givenRemoteStateOrder(currentEndpointState);

        assertThat(schemaHelper.areSchemasAligned(10 * RETRY_INTERVAL_MILLIS)).isTrue();

        thenRemoteSchemaWasCheckedTimes(1);
    }

    @Test(timeout = HANG_GUARD_MILLIS)
    public void testRemoveSyncedAfterTwoTries() throws UnknownHostException
    {
        givenLocalStateOrder(currentEndpointState);
        givenRemoteStateOrder(null, previousEndpointState, currentEndpointState);

        long startNanos = System.nanoTime();

        assertThat(schemaHelper.areSchemasAligned(10 * RETRY_INTERVAL_MILLIS)).isTrue();

        assertWaitTimeAtLeastMillis(startNanos, 2 * RETRY_INTERVAL_MILLIS);
        thenRemoteSchemaWasCheckedTimes(3);
    }

    @Test(timeout = HANG_GUARD_MILLIS)
    public void testSyncTimeout() throws UnknownHostException
    {
        givenLocalStateOrder(currentEndpointState);
        givenRemoteStateOrder(previousEndpointState);

        long startNanos = System.nanoTime();

        assertThat(schemaHelper.areSchemasAligned(RETRY_INTERVAL_MILLIS)).isFalse();

        assertWaitTimeAtLeastMillis(startNanos, RETRY_INTERVAL_MILLIS);
        thenRemoteSchemaWasCheckedTimes(2);
    }

    @Test(timeout = HANG_GUARD_MILLIS)
    public void testNoLocalSchemaInFirstTry() throws UnknownHostException
    {
        givenLocalStateOrder(null, currentEndpointState);
        givenRemoteStateOrder(currentEndpointState);

        long startNanos = System.nanoTime();

        assertThat(schemaHelper.areSchemasAligned(10 * RETRY_INTERVAL_MILLIS)).isTrue();

        assertWaitTimeAtLeastMillis(startNanos, RETRY_INTERVAL_MILLIS);
        thenRemoteSchemaWasCheckedTimes(1);
    }

    private void givenLocalStateOrder(EndpointState endpointState, EndpointState... endpointStates)
    {
        InetAddressAndPort localEndpoint = InetAddressAndPort.getByAddress(InetAddress.getLoopbackAddress());
        when(mockGossiper.getEndpointStateForEndpoint(eq(localEndpoint)))
        .thenReturn(endpointState, endpointStates);
    }

    private void givenRemoteStateOrder(EndpointState endpointState, EndpointState... endpointStates) throws UnknownHostException
    {
        when(mockGossiper.getEndpointStateForEndpoint(eq(remoteEndpoint)))
        .thenReturn(endpointState, endpointStates);
    }

    private EndpointState createEndpointStateWithSchema()
    {
        VersionedValue versionedValue = new VersionedValue.VersionedValueFactory(null).schema(UUID.randomUUID());

        EndpointState endpointState = mock(EndpointState.class);
        when(endpointState.getApplicationState(eq(ApplicationState.SCHEMA))).thenReturn(versionedValue);

        return endpointState;
    }

    private void assertWaitTimeAtLeastMillis(long startNanos, long minMillis)
    {
        // Thread.sleep() waits at least the requested time as measured by the monotonic clock used by nanoTime().
        // The wall clock (currentTimeMillis) has no such guarantee, and is only accurate to a millisecond.
        long elapsedNanos = System.nanoTime() - startNanos;
        assertThat(elapsedNanos).isGreaterThanOrEqualTo(TimeUnit.MILLISECONDS.toNanos(minMillis));
    }

    private void thenRemoteSchemaWasCheckedTimes(int times)
    {
        verify(mockGossiper, times(times)).getEndpointStateForEndpoint(eq(remoteEndpoint));
    }
}
