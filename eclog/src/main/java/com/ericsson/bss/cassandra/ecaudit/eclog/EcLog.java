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

import java.util.function.Consumer;

import org.apache.commons.cli.ParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.openhft.chronicle.core.Jvm;
import net.openhft.chronicle.core.onoes.ExceptionHandler;
import net.openhft.chronicle.core.onoes.ThreadLocalisedExceptionHandler;

public final class EcLog
{
    private static final Logger LOG = LoggerFactory.getLogger(EcLog.class);
    private static final int STOP_ON_ERROR_EXIT_CODE = 3;

    private EcLog()
    {
        // Main class
    }

    public static void main(String[] argv)
    {
        ToolOptions toolOptions = getToolOptions(argv);

        muteChronicleProfilingWarnings();

        QueueReader queueReader = new QueueReader(toolOptions);

        // Report the skipped records on exit, including on Ctrl-C in follow mode, which never returns on its own
        Runtime.getRuntime().addShutdownHook(new Thread(() -> reportSkippedRecords(queueReader)));

        LogPrinter logPrinter = new LogPrinter(toolOptions);
        try
        {
            logPrinter.print(queueReader);
        }
        catch (UndecodableRecordException e)
        {
            if (LOG.isErrorEnabled())
            {
                LOG.error("Audit record could not be read: {}", e.getCause().getMessage());
            }
            System.exit(STOP_ON_ERROR_EXIT_CODE);
        }
    }

    private static void reportSkippedRecords(QueueReader queueReader)
    {
        long skipped = queueReader.skippedRecords();
        if (skipped > 0 && LOG.isWarnEnabled())
        {
            LOG.warn("Skipped {} audit record(s) that could not be read", skipped);
        }
    }

    private static ToolOptions getToolOptions(String... argv)
    {
        return getToolOptions(argv, new OptionParser(), System::exit);
    }

    static ToolOptions getToolOptions(String[] argv, OptionParser optionParser, Consumer<Integer> exiter)
    {
        ToolOptions toolOptions;
        try
        {
            toolOptions = optionParser.parse(argv);
        }
        catch (ParseException e)
        {
            System.err.println(e.getMessage()); // NOPMD
            optionParser.printUsage();
            exiter.accept(1);
            return null;
        }

        if (toolOptions.help())
        {
            optionParser.printUsage();
            exiter.accept(0);
            return null;
        }

        return toolOptions;
    }

    private static void muteChronicleProfilingWarnings()
    {
        ExceptionHandler eh = Jvm.warn();
        if (eh instanceof ThreadLocalisedExceptionHandler)
        {
            ((ThreadLocalisedExceptionHandler) eh).defaultHandler(null);
        }
    }
}
