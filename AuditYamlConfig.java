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
package com.ericsson.bss.cassandra.ecaudit.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.ericsson.bss.cassandra.ecaudit.auth.DecoratedPasswordAuthenticator;
import com.ericsson.bss.cassandra.ecaudit.entry.suppressor.SuppressNothing;
import com.ericsson.bss.cassandra.ecaudit.logger.Slf4jAuditLogger;
import org.apache.cassandra.auth.CassandraAuthorizer;
import org.apache.cassandra.config.DatabaseDescriptor;
import org.apache.cassandra.config.ParameterizedClass;

/**
 * Data class for configuration
 */
@SuppressWarnings("PMD.FieldNamingConventions")
public final class AuditYamlConfig
{
    private static final List<String> DEFAULT_WHITELIST = Collections.emptyList();
    private static final ParameterizedClass DEFAULT_LOGGER_BACKEND = new ParameterizedClass(Slf4jAuditLogger.class.getCanonicalName(), Collections.emptyMap());
    private static final String DEFAULT_WRAPPED_AUTHORIZER = CassandraAuthorizer.class.getName();
    private static final String DEFAULT_WRAPPED_AUTHENTICATOR = DecoratedPasswordAuthenticator.class.getName();
    private static final String DEFAULT_BOUND_VALUE_SUPPRESSOR = SuppressNothing.class.getName();

    private boolean fromFile = true;

    // Configuration parameters
    // Has to be public for SnakeYaml to inject values
    public List<String> whitelist;
    public ParameterizedClass logger_backend;
    public LoggerTiming log_timing_strategy;
    public String wrapped_authorizer;
    public String wrapped_authenticator;
    public Object bound_value_suppressor;
    public Integer bound_value_size_limit;
    public Integer whitelist_cache_validity_in_ms;
    public Integer whitelist_cache_update_interval_in_ms;
    public Integer whitelist_cache_max_entries;
    public Boolean whitelist_cache_active_update;
    public Boolean suppress_prepare_statements;

    static AuditYamlConfig createWithoutFile()
    {
        AuditYamlConfig auditYamlConfig = new AuditYamlConfig();
        auditYamlConfig.fromFile = false;
        return auditYamlConfig;
    }

    boolean isFromFile()
    {
        return fromFile;
    }

    /**
     * Get the user whitelist in this configuration
     *
     * @return the list of whitelisted users
     */
    List<String> getWhitelist()
    {
        return whitelist == null ? DEFAULT_WHITELIST : Collections.unmodifiableList(whitelist);
    }

    ParameterizedClass getLoggerBackendParameters()
    {
        // We hand out a deep copy since:
        // - ParameterizedClass is mutable
        // - The original map of options may contain a mix of Integers and Strings
        //   Converting it all to Strings makes life easier for plug-ins when parsing options
        return logger_backend == null ? deepToStringCopy(DEFAULT_LOGGER_BACKEND) : deepToStringCopy(logger_backend);
    }

    private ParameterizedClass deepToStringCopy(ParameterizedClass original)
    {
        Map<String, String> parameters;
        if (original.parameters == null)
        {
            parameters = Collections.emptyMap();
        }
        else
        {
            parameters = original.parameters
                         .entrySet()
                         .stream()
                         .collect(Collectors.toMap(Map.Entry::getKey, e -> String.valueOf(e.getValue())));
        }

        return new ParameterizedClass(original.class_name, parameters);
    }

    boolean isPostLogging()
    {
        return log_timing_strategy == LoggerTiming.post_logging;
    }

    String getWrappedAuthorizer()
    {
        return wrapped_authorizer == null ? DEFAULT_WRAPPED_AUTHORIZER : wrapped_authorizer;
    }

    String getWrappedAuthenticator()
    {
        return wrapped_authenticator == null ? DEFAULT_WRAPPED_AUTHENTICATOR : wrapped_authenticator;
    }

    String getBoundValueSuppressor()
    {
        return getBoundValueSuppressors().get(0);
    }

    List<String> getBoundValueSuppressors()
    {
        if (bound_value_suppressor == null)
        {
            return Collections.singletonList(DEFAULT_BOUND_VALUE_SUPPRESSOR);
        }
        if (bound_value_suppressor instanceof String)
        {
            return Collections.singletonList(requireSuppressorName((String) bound_value_suppressor));
        }
        if (bound_value_suppressor instanceof List)
        {
            List<?> configured = (List<?>) bound_value_suppressor;
            if (configured.isEmpty())
            {
                throw new IllegalArgumentException("bound_value_suppressor must not be empty");
            }
            List<String> suppressors = new ArrayList<>(configured.size());
            for (Object entry : configured)
            {
                if (!(entry instanceof String))
                {
                    throw new IllegalArgumentException("bound_value_suppressor entries must be strings, was: " + entry);
                }
                suppressors.add(requireSuppressorName((String) entry));
            }
            return Collections.unmodifiableList(suppressors);
        }
        throw new IllegalArgumentException("bound_value_suppressor must be a string or a list of strings, was: "
                                           + bound_value_suppressor);
    }

    private static String requireSuppressorName(String name)
    {
        if (name == null || name.trim().isEmpty())
        {
            throw new IllegalArgumentException("bound_value_suppressor entries must not be blank");
        }
        return name.trim();
    }

    Integer getBoundValueSizeLimit()
    {
        return bound_value_size_limit;
    }

    public Integer getWhitelistCacheValidity()
    {
        return whitelist_cache_validity_in_ms == null
               ? DatabaseDescriptor.getRolesValidity()
               : whitelist_cache_validity_in_ms;
    }

    public void setWhitelistCacheValidity(Integer whitelistCacheValidityInMs)
    {
        this.whitelist_cache_validity_in_ms = whitelistCacheValidityInMs;
    }

    public Integer getWhitelistCacheUpdateInterval()
    {
        return whitelist_cache_update_interval_in_ms == null
               ? DatabaseDescriptor.getRolesUpdateInterval()
               : whitelist_cache_update_interval_in_ms;
    }

    public void setWhitelistCacheUpdateInterval(Integer whitelistCacheUpdateIntervalInMs)
    {
        this.whitelist_cache_update_interval_in_ms = whitelistCacheUpdateIntervalInMs;
    }

    public Integer getWhitelistCacheMaxEntries()
    {
        return whitelist_cache_max_entries == null
               ? DatabaseDescriptor.getRolesCacheMaxEntries() * 10
               : whitelist_cache_max_entries;
    }

    public void setWhitelistCacheMaxEntries(Integer whitelistCacheMaxEntries)
    {
        this.whitelist_cache_max_entries = whitelistCacheMaxEntries;
    }

    public Boolean isWhitelistCacheActiveUpdate()
    {
        return whitelist_cache_active_update == null
               ? DatabaseDescriptor.getRolesCacheActiveUpdate()
               : whitelist_cache_active_update;
    }

    public void setWhitelistCacheActiveUpdate(Boolean whitelistCacheActiveUpdate)
    {
        this.whitelist_cache_active_update = whitelistCacheActiveUpdate;
    }

    public Boolean isSuppressPrepareStatements()
    {
        return suppress_prepare_statements == null
               ? Boolean.TRUE
               : suppress_prepare_statements;
    }
}
