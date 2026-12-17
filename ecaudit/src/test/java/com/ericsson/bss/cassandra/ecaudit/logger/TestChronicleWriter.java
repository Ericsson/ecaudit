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
package com.ericsson.bss.cassandra.ecaudit.logger;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.ericsson.bss.cassandra.ecaudit.test.mode.ClientInitializer;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

import net.openhft.chronicle.queue.ChronicleQueue;
import net.openhft.chronicle.queue.ExcerptAppender;
import net.openhft.chronicle.wire.WriteMarshallable;
import org.apache.cassandra.exceptions.UnrecoverableIllegalStateException;
import org.apache.cassandra.utils.JVMStabilityInspector;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@RunWith(MockitoJUnitRunner.StrictStubs.class)
public class TestChronicleWriter
{
    // Upper limit when waiting for the writer thread. The tests wait for observable events rather than for a fixed
    // time, so this is only reached if something is wrong, and it is large to not fail on a slow or loaded machine.
    private static final long WAIT_LIMIT_MILLIS = 10_000;

    // How long close() lets the writer thread write the queued records before interrupting it
    private static final long CLOSE_TIMEOUT_MILLIS = 2_000;

    @Mock
    private ChronicleQueue mockChronicleQueue;

    @Mock
    private ExcerptAppender mockAppender;

    @Mock
    private WriteMarshallable marshallable;

    private ChronicleWriter writer;

    @BeforeClass
    public static void beforeClass()
    {
        // The failure policies applied by JVMStabilityInspector are read from the Cassandra configuration
        ClientInitializer.beforeClass();
    }

    @AfterClass
    public static void afterClass()
    {
        ClientInitializer.afterClass();
    }

    @Before
    public void before()
    {
        when(mockChronicleQueue.acquireAppender()).thenReturn(mockAppender);
        writer = new ChronicleWriter(mockChronicleQueue, CLOSE_TIMEOUT_MILLIS);
    }

    @After
    public void after()
    {
        verifyNoMoreInteractions(mockChronicleQueue);
        verifyNoMoreInteractions(mockAppender);
    }

    @Test
    public void putOneAndClose() throws Exception
    {
        writer.put(marshallable);

        // Wait until the writer thread has written the document, close() would otherwise interrupt it
        verify(mockAppender, timeout(WAIT_LIMIT_MILLIS)).writeDocument(eq(marshallable));
        writer.close();

        verify(mockChronicleQueue).close();
    }

    @Test
    public void closeAndPutOne() throws Exception
    {
        Thread closer = new Thread(writer::close);
        closer.start();
        closer.join(WAIT_LIMIT_MILLIS);
        assertThat(closer.isAlive()).isFalse();

        assertThatIllegalStateException()
        .isThrownBy(() -> writer.put(marshallable));

        verify(mockChronicleQueue).close();
    }

    @Test
    public void putOneAndInterruptOnClose() throws Exception
    {
        Thread testThread = Thread.currentThread();
        CountDownLatch writeStarted = new CountDownLatch(1);
        CountDownLatch testThreadInterrupted = new CountDownLatch(1);
        doAnswer(invocation -> {
            writeStarted.countDown();
            try
            {
                // Block until close() interrupts the writer thread
                Thread.sleep(WAIT_LIMIT_MILLIS);
            }
            catch (InterruptedException ignored)
            {
                testThread.interrupt();
                testThreadInterrupted.countDown();
                Thread.sleep(100);
                Thread.currentThread().interrupt();
            }
            return null;
        }).when(mockAppender).writeDocument(any(WriteMarshallable.class));

        writer.put(marshallable);
        // Make sure the writer thread is busy writing when the writer is closed
        assertThat(writeStarted.await(WAIT_LIMIT_MILLIS, TimeUnit.MILLISECONDS)).isTrue();

        // The write does not finish, so close() interrupts the writer thread after the close timeout
        writer.close();

        // On a loaded machine the writer thread may deliver the interrupt after close() has stopped waiting for it.
        // Wait until it has been delivered (this keeps the interrupt flag set), then read and clear the flag so it
        // cannot leak into the verifications below or into other tests.
        assertThat(awaitUninterruptibly(testThreadInterrupted, WAIT_LIMIT_MILLIS, TimeUnit.MILLISECONDS)).isTrue();
        boolean interrupted = Thread.interrupted();

        verify(mockAppender).writeDocument(eq(marshallable));
        verify(mockChronicleQueue).close();
        assertThat(interrupted).isTrue();
    }

    @Test(timeout = 3 * WAIT_LIMIT_MILLIS)
    public void writerContinuesAfterFailedWrites() throws Exception
    {
        WriteMarshallable failing = mock(WriteMarshallable.class);
        doAnswer(invocation -> {
            if (invocation.getArgument(0) == failing)
            {
                throw new IllegalStateException("Simulated write failure");
            }
            return null;
        }).when(mockAppender).writeDocument(any(WriteMarshallable.class));

        // More failing records than fit in the queue. If the writer thread stopped at the first failure,
        // the queue would fill up and put() would block forever.
        int failingRecords = 300;
        for (int i = 0; i < failingRecords; i++)
        {
            writer.put(failing);
        }
        writer.put(marshallable);

        // The failed records are dropped, and the records that follow are still written
        verify(mockAppender, timeout(WAIT_LIMIT_MILLIS)).writeDocument(eq(marshallable));
        verify(mockAppender, times(failingRecords)).writeDocument(eq(failing));

        writer.close();
        verify(mockChronicleQueue).close();
    }

    @Test(timeout = 3 * WAIT_LIMIT_MILLIS)
    public void fatalFailureIsPassedToStabilityInspector() throws Exception
    {
        UnrecoverableIllegalStateException fatal = new UnrecoverableIllegalStateException("Simulated fatal failure");
        WriteMarshallable failing = mock(WriteMarshallable.class);
        doAnswer(invocation -> {
            if (invocation.getArgument(0) == failing)
            {
                throw fatal;
            }
            return null;
        }).when(mockAppender).writeDocument(any(WriteMarshallable.class));

        // Record the request to stop the JVM instead of stopping it
        AtomicReference<Throwable> killedBy = new AtomicReference<>();
        JVMStabilityInspector.Killer originalKiller = JVMStabilityInspector.replaceKiller(new JVMStabilityInspector.Killer()
        {
            @Override
            protected void killCurrentJVM(Throwable t, boolean quiet)
            {
                killedBy.compareAndSet(null, t);
            }
        });
        try
        {
            writer.put(failing);
            writer.put(marshallable);

            verify(mockAppender, timeout(WAIT_LIMIT_MILLIS)).writeDocument(eq(marshallable));
            verify(mockAppender).writeDocument(eq(failing));
            assertThat(killedBy.get()).isSameAs(fatal);
        }
        finally
        {
            JVMStabilityInspector.replaceKiller(originalKiller);
        }

        writer.close();
        verify(mockChronicleQueue).close();
    }

    @Test(timeout = 3 * WAIT_LIMIT_MILLIS)
    public void closeWritesQueuedRecords() throws Exception
    {
        // Slow writes, so that the records are still queued when close() is called
        doAnswer(invocation -> {
            Thread.sleep(20);
            return null;
        }).when(mockAppender).writeDocument(any(WriteMarshallable.class));

        int queuedRecords = 5;
        for (int i = 0; i < queuedRecords; i++)
        {
            writer.put(marshallable);
        }
        writer.close();

        // All queued records are written before the Chronicle queue is closed
        InOrder inOrder = inOrder(mockAppender, mockChronicleQueue);
        inOrder.verify(mockAppender, times(queuedRecords)).writeDocument(eq(marshallable));
        inOrder.verify(mockChronicleQueue).close();
    }

    @Test
    public void closeQueueOnceOnly()
    {
        writer.close();
        writer.close();

        verify(mockChronicleQueue, times(1)).close();
    }

    /**
     * Waits for the latch without being aborted by an interrupt. The interrupt status of the thread is preserved,
     * i.e. it is set again before returning if the thread was interrupted while waiting (or was already interrupted).
     */
    private static boolean awaitUninterruptibly(CountDownLatch latch, long timeout, TimeUnit unit)
    {
        boolean interrupted = false;
        try
        {
            long remainingNanos = unit.toNanos(timeout);
            long end = System.nanoTime() + remainingNanos;
            while (true)
            {
                try
                {
                    return latch.await(remainingNanos, TimeUnit.NANOSECONDS);
                }
                catch (InterruptedException e)
                {
                    interrupted = true;
                    remainingNanos = end - System.nanoTime();
                }
            }
        }
        finally
        {
            if (interrupted)
            {
                Thread.currentThread().interrupt();
            }
        }
    }
}
