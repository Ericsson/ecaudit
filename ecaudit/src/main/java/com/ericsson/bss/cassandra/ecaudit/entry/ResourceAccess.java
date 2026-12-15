/*
 * Copyright 2026 Telefonaktiebolaget LM Ericsson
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
package com.ericsson.bss.cassandra.ecaudit.entry;

import java.util.Objects;
import java.util.Set;

import org.apache.cassandra.auth.IResource;
import org.apache.cassandra.auth.Permission;

/**
 * A set of permissions that an operation requires on one resource.
 * <p>
 * An {@link AuditEntry} is exempt from audit logging only when all the {@link ResourceAccess}es it requires are whitelisted.
 */
public final class ResourceAccess
{
    private final IResource resource;
    private final Set<Permission> permissions;

    public ResourceAccess(IResource resource, Set<Permission> permissions)
    {
        this.resource = Objects.requireNonNull(resource, "resource");
        this.permissions = Objects.requireNonNull(permissions, "permissions");
    }

    public IResource getResource()
    {
        return resource;
    }

    public Set<Permission> getPermissions()
    {
        return permissions;
    }

    @Override
    public boolean equals(Object o)
    {
        if (this == o)
        {
            return true;
        }
        if (o == null || getClass() != o.getClass())
        {
            return false;
        }
        ResourceAccess that = (ResourceAccess) o;
        return resource.equals(that.resource) && permissions.equals(that.permissions);
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(resource, permissions);
    }

    @Override
    public String toString()
    {
        return permissions + " on " + resource;
    }
}
