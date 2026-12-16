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

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import com.google.common.annotations.VisibleForTesting;

import net.openhft.chronicle.queue.ChronicleQueue;
import net.openhft.chronicle.queue.ExcerptAppender;
import net.openhft.chronicle.queue.impl.single.SingleChronicleQueueBuilder;
import net.openhft.chronicle.wire.WriteMarshallable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.apache.cassandra.concurrent.NamedThreadFactory;
import org.apache.cassandra.utils.JVMStabilityInspector;
import org.apache.cassandra.utils.NoSpamLogger;

class ChronicleWriter implements AutoCloseable
{
    private static final Logger LOG = LoggerFactory.getLogger(ChronicleWriter.class);
    // A persistent failure, such as a full disk, fails every record. Log it at most once per minute.
    private static final NoSpamLogger NO_SPAM_LOG = NoSpamLogger.getLogger(LOG, 1, TimeUnit.MINUTES);

    private static final int BUFFER_SIZE = 256;

    private final Thread writerThread = new NamedThreadFactory("Chronicle Writer").newThread(this::writerLoop);
    private final BlockingQueue<WriteMarshallable> queue;
    private final ChronicleQueue chronicle;
    private final ExcerptAppender appender;

    private final AtomicLong droppedRecords = new AtomicLong();

    private volatile boolean active = true;

    ChronicleWriter(ChronicleAuditLoggerConfig config)
    {
        chronicle = SingleChronicleQueueBuilder.single(config.getLogPath().toFile())
                             .rollCycle(config.getRollCycle())
                             .storeFileListener(new SizeRotatingStoreFileListener(config.getLogPath(), config.getMaxLogSize()))
                             .build();

        appender = chronicle.acquireAppender();
        queue = new ArrayBlockingQueue<>(BUFFER_SIZE);
        writerThread.start();
    }

    @VisibleForTesting
    ChronicleWriter(ChronicleQueue chronicle)
    {
        this.chronicle = chronicle;
        appender = chronicle.acquireAppender();
        queue = new ArrayBlockingQueue<>(BUFFER_SIZE);
        writerThread.start();
    }

    void put(WriteMarshallable marshallable) throws InterruptedException
    {
        if (!active)
        {
            throw new IllegalStateException("Chronicle audit writer has been deactivated");
        }

        queue.put(marshallable);
    }

    private void writerLoop()
    {
        while (active)
        {
            WriteMarshallable marshallable;
            try
            {
                marshallable = queue.take();
            }
            catch (InterruptedException e)
            {
                Thread.currentThread().interrupt();
                return;
            }

            write(marshallable);
        }
    }

    /**
     * Write a record, and drop it if the write fails. The writer thread must keep running, otherwise the queue fills
     * up and every thread that produces an audit record blocks. Like Cassandra's own binary log, the failure is
     * logged and the thread continues.
     */
    private void write(WriteMarshallable marshallable)
    {
        try
        {
            appender.writeDocument(marshallable);
        }
        catch (Throwable t) // NOPMD
        {
            // Let Cassandra apply the configured policies, such as disk_failure_policy, to fatal errors like an
            // OutOfMemoryError or an FSError. This may stop the JVM, or rethrow the error, which then terminates the
            // writer thread. It also rethrows an interrupt, which only happens when the writer is being closed.
            JVMStabilityInspector.inspectThrowable(t);
            long dropped = droppedRecords.incrementAndGet();
            NO_SPAM_LOG.error("Failed to write audit record to Chronicle queue, the record is dropped. Dropped records so far: {}", dropped, t);
        }
    }

    @Override
    public synchronized void close()
    {
        if (!active)
        {
            return;
        }

        active = false;
        try
        {
            writerThread.interrupt();
            writerThread.join(500);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }

        chronicle.close();
    }
}
