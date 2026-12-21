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
package com.ericsson.bss.cassandra.ecaudit;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import com.ericsson.bss.cassandra.ecaudit.common.annotation.VisibleForTesting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.ericsson.bss.cassandra.ecaudit.config.AuditConfig;
import com.ericsson.bss.cassandra.ecaudit.entry.factory.AuditEntryBuilderFactory;
import com.ericsson.bss.cassandra.ecaudit.entry.suppressor.BoundValueSuppressor;
import com.ericsson.bss.cassandra.ecaudit.entry.suppressor.CompositeBoundValueSuppressor;
import com.ericsson.bss.cassandra.ecaudit.entry.suppressor.SuppressLargeValues;
import com.ericsson.bss.cassandra.ecaudit.facade.Auditor;
import com.ericsson.bss.cassandra.ecaudit.facade.DefaultAuditor;
import com.ericsson.bss.cassandra.ecaudit.filter.AuditFilter;
import com.ericsson.bss.cassandra.ecaudit.filter.DefaultAuditFilter;
import com.ericsson.bss.cassandra.ecaudit.filter.role.RoleAuditFilter;
import com.ericsson.bss.cassandra.ecaudit.filter.yaml.YamlAuditFilter;
import com.ericsson.bss.cassandra.ecaudit.filter.yamlandrole.YamlAndRoleAuditFilter;
import com.ericsson.bss.cassandra.ecaudit.logger.AuditLogger;
import com.ericsson.bss.cassandra.ecaudit.obfuscator.PasswordObfuscator;
import org.apache.cassandra.config.ParameterizedClass;
import org.apache.cassandra.exceptions.ConfigurationException;
import org.apache.cassandra.utils.FBUtilities;

/**
 * Factory class for creating configured instances of AuditAdapter.
 */
final class AuditAdapterFactory
{
    private static final Logger LOG = LoggerFactory.getLogger(AuditAdapterFactory.class);

    static final String FILTER_TYPE_PROPERTY_NAME = "ecaudit.filter_type";
    static final String FILTER_TYPE_YAML = "YAML";
    static final String FILTER_TYPE_ROLE = "ROLE";
    static final String FILTER_TYPE_YAML_AND_ROLE = "YAML_AND_ROLE";
    static final String FILTER_TYPE_NONE = "NONE";

    private AuditAdapterFactory(){
        // Utility class
    }

    /**
     * Create a new AuditAdapter instance.
     *
     * The instance will be configured based on different system properties and the audit.yaml file.
     *
     * @return a new configured instance of AuditAdapter.
     */
    static AuditAdapter createAuditAdapter()
    {
        return createAuditAdapter(AuditConfig.getInstance());
    }

    @VisibleForTesting
    static AuditAdapter createAuditAdapter(AuditConfig auditConfig)
    {
        AuditLogger logger = createLogger(auditConfig);
        AuditFilter filter = createFilter(auditConfig);
        PasswordObfuscator obfuscator = new PasswordObfuscator();
        LogTimingStrategy logStrategy = getLogTimingStrategy(auditConfig);

        Auditor auditor = new DefaultAuditor(logger, filter, obfuscator, logStrategy);
        AuditEntryBuilderFactory entryBuilderFactory = new AuditEntryBuilderFactory();

        BoundValueSuppressor boundValueSuppressor = createBoundValueSuppressor(auditConfig);

        return new AuditAdapter(auditor, entryBuilderFactory, boundValueSuppressor);
    }

    /**
     * Construct a audit logger backend based on yaml config.
     *
     * @param auditConfig the audit configuration
     * @return a new audit logger backend
     */
    private static AuditLogger createLogger(AuditConfig auditConfig)
    {
        ParameterizedClass auditLoggerParameters = auditConfig.getLoggerBackendParameters();

        try
        {
            Class<?> loggerBackendClass = Class.forName(auditLoggerParameters.class_name);
            Map<String, String> parameters = auditLoggerParameters.parameters == null ? Collections.emptyMap() : auditLoggerParameters.parameters;
            return (AuditLogger) loggerBackendClass.getConstructor(Map.class).newInstance(parameters);
        }
        catch (InvocationTargetException e)
        {
            throw new ConfigurationException("Audit logger backend failed at initialization: " + e.getTargetException().getMessage(), e);
        }
        catch (Exception e)
        {
            throw new ConfigurationException("Failed to initialize audit logger backend: " + auditLoggerParameters, e);
        }
    }

    /**
     * Construct an audit filter based on a system property.
     *
     * A role based filter will be created by default.
     *
     * @param auditConfig the audit configuration
     * @return a new audit filter
     */
    private static AuditFilter createFilter(AuditConfig auditConfig)
    {
        String filterType = System.getProperty(FILTER_TYPE_PROPERTY_NAME, FILTER_TYPE_ROLE);

        switch (filterType)
        {
        case FILTER_TYPE_YAML:
            LOG.info("Audit whitelist from YAML file");
            return new YamlAuditFilter(auditConfig);
        case FILTER_TYPE_ROLE:
            LOG.info("Audit whitelist from ROLE options");
            return new RoleAuditFilter();
        case FILTER_TYPE_YAML_AND_ROLE:
            LOG.info("Audit whitelist from YAML file and ROLE options");
            return new YamlAndRoleAuditFilter(auditConfig);
        case FILTER_TYPE_NONE:
            LOG.info("No audit whitelist");
            return new DefaultAuditFilter();
        default:
            LOG.error("Unrecognized audit filter type: {}", filterType);
            throw new ConfigurationException(String.format("Unrecognized audit filter type: %s", filterType));
        }
    }

    private static LogTimingStrategy getLogTimingStrategy(AuditConfig auditConfig)
    {
        return auditConfig.isPostLogging()
               ? LogTimingStrategy.POST_LOGGING_STRATEGY
               : LogTimingStrategy.PRE_LOGGING_STRATEGY;
    }

    private static BoundValueSuppressor createBoundValueSuppressor(AuditConfig auditConfig)
    {
        List<String> configuredSuppressors;
        try
        {
            configuredSuppressors = auditConfig.getBoundValueSuppressors();
        }
        catch (IllegalArgumentException e)
        {
            throw new ConfigurationException(e.getMessage(), e);
        }

        List<BoundValueSuppressor> suppressors = new ArrayList<>(configuredSuppressors.size());
        boolean suppressLargeValuesConfigured = false;
        for (String configuredSuppressor : configuredSuppressors)
        {
            String suppressorClassName = qualifySuppressorClassName(configuredSuppressor);
            if (SuppressLargeValues.class.getName().equals(suppressorClassName))
            {
                suppressLargeValuesConfigured = true;
                suppressors.add(createSuppressLargeValues(auditConfig));
            }
            else
            {
                suppressors.add(FBUtilities.construct(suppressorClassName, "BoundValueSuppressor"));
            }
        }

        if (!suppressLargeValuesConfigured && auditConfig.getBoundValueSizeLimit() != null && LOG.isWarnEnabled())
        {
            LOG.warn("bound_value_size_limit is configured but is ignored because SuppressLargeValues is not among "
                     + "the configured bound_value_suppressor values {}",
                     configuredSuppressors);
        }

        return suppressors.size() == 1 ? suppressors.get(0) : new CompositeBoundValueSuppressor(suppressors);
    }

    private static String qualifySuppressorClassName(String suppressorClassName)
    {
        if (!suppressorClassName.contains("."))
        {
            String packageName = BoundValueSuppressor.class.getPackage().getName();
            return packageName + "." + suppressorClassName;
        }
        return suppressorClassName;
    }

    private static BoundValueSuppressor createSuppressLargeValues(AuditConfig auditConfig)
    {
        Integer sizeLimit = auditConfig.getBoundValueSizeLimit();
        if (sizeLimit == null)
        {
            throw new ConfigurationException("bound_value_size_limit must be configured when SuppressLargeValues is configured in bound_value_suppressor");
        }
        if (sizeLimit < 0)
        {
            throw new ConfigurationException("bound_value_size_limit must not be negative, was " + sizeLimit);
        }
        return new SuppressLargeValues(sizeLimit);
    }
}
