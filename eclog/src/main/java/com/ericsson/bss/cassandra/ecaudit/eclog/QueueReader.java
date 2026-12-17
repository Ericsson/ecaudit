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
package com.ericsson.bss.cassandra.ecaudit.eclog;

import com.ericsson.bss.cassandra.ecaudit.common.chronicle.AuditRecordReadMarshallable;
import com.ericsson.bss.cassandra.ecaudit.common.record.StoredAuditRecord;
import net.openhft.chronicle.queue.ChronicleQueue;
import net.openhft.chronicle.queue.ExcerptTailer;
import net.openhft.chronicle.queue.impl.single.SingleChronicleQueueBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Read AuditRecord entries from a Chronicle queue.
 *
 * The Chronicle queue is opened and scanned as defined by the supplied ToolOptions.
 */
public class QueueReader
{
    private static final Logger LOG = LoggerFactory.getLogger(QueueReader.class);

    private final ExcerptTailer tailer;
    private final boolean stopOnError;

    private StoredAuditRecord nextRecord;
    private boolean firstErrorReported;
    private long skippedRecords;

    public QueueReader(ToolOptions toolOptions)
    {
        this(toolOptions, getChronicleQueue(toolOptions));
    }

    // Visible for testing
    QueueReader(ToolOptions toolOptions, ChronicleQueue chronicleQueue)
    {
        tailer = getExcerptTailer(toolOptions, chronicleQueue);
        stopOnError = toolOptions.stopOnError();
    }

    private static ChronicleQueue getChronicleQueue(ToolOptions toolOptions)
    {
        SingleChronicleQueueBuilder chronicleBuilder = SingleChronicleQueueBuilder.single(toolOptions.path().toFile())
                                                                            .readOnly(true);
        toolOptions.rollCycle().ifPresent(chronicleBuilder::rollCycle);

        try
        {
            return chronicleBuilder.build();
        }
        catch (IllegalArgumentException e)
        {
            System.err.println(e.getMessage()); // NOPMD
            System.exit(2); // NOPMD
            return null;
        }
    }

    private static ExcerptTailer getExcerptTailer(ToolOptions toolOptions, ChronicleQueue chronicle)
    {
        ExcerptTailer tempTailer = chronicle.createTailer();

        if (toolOptions.tail().isPresent())
        {
            long startIndex = tempTailer.index();

            tempTailer = tempTailer.toEnd();

            long newIndex = tempTailer.index() - toolOptions.tail().get();
            newIndex = Math.max(newIndex, startIndex);

            tempTailer.moveToIndex(newIndex);
        }

        return tempTailer;
    }

    public boolean hasRecordAvailable()
    {
        maybeReadNext();
        return nextRecord != null;
    }

    private void maybeReadNext()
    {
        if (nextRecord == null)
        {
            readNext();
        }
    }

    private void readNext()
    {
        // The tailer advances past a record even when decoding its content fails, so on a failure we can keep
        // reading the following records. Loop until a record is decoded or the end of the queue is reached.
        while (nextRecord == null)
        {
            AuditRecordReadMarshallable recordMarshallable = new AuditRecordReadMarshallable();
            try
            {
                if (!tailer.readDocument(recordMarshallable))
                {
                    return;
                }
                nextRecord = recordMarshallable.getAuditRecord();
            }
            catch (RuntimeException e)
            {
                handleUndecodableRecord(e);
            }
        }
    }

    private void handleUndecodableRecord(RuntimeException e)
    {
        if (stopOnError)
        {
            throw new UndecodableRecordException(e);
        }

        skippedRecords++;
        if (!firstErrorReported && LOG.isWarnEnabled())
        {
            firstErrorReported = true;
            LOG.warn("Skipping audit record that could not be read, further such records are skipped silently: {}", e.getMessage());
        }
    }

    /**
     * @return the number of records that could not be read and were skipped
     */
    public long skippedRecords()
    {
        return skippedRecords;
    }

    public StoredAuditRecord nextRecord()
    {
        maybeReadNext();
        StoredAuditRecord entry = nextRecord;
        nextRecord = null; // NOPMD
        return entry;
    }
}
