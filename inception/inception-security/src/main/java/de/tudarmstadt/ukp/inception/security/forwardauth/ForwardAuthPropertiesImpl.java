/*
 * Licensed to the Technische Universität Darmstadt under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The Technische Universität Darmstadt
 * licenses this file to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package de.tudarmstadt.ukp.inception.security.forwardauth;

import static java.util.Collections.emptyList;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("security.forward-auth")
public class ForwardAuthPropertiesImpl
    implements ForwardAuthProperties
{
    /** Allow a reverse proxy to check whether a request comes from a logged-in user. */
    private boolean enabled = false;

    /**
     * Paths on the same host to which users may be sent back after logging in. Each path includes
     * everything below it.
     */
    private List<String> returnPaths = emptyList();

    @Override
    public boolean isEnabled()
    {
        return enabled;
    }

    public void setEnabled(boolean aEnabled)
    {
        enabled = aEnabled;
    }

    @Override
    public List<String> getReturnPaths()
    {
        return returnPaths;
    }

    public void setReturnPaths(List<String> aReturnPaths)
    {
        returnPaths = aReturnPaths != null ? aReturnPaths : emptyList();
    }
}
